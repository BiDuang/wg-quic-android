// Package main provides the CGO/JNI shared-library bridge for Android.
//
// During native builds (scripts/build-native.ps1 or scripts/build-native.sh),
// this directory is staged temporarily inside third_party/wg-quic/cmd/wg-quic-android-jni
// so it compiles directly against wg-quic's internal core, config, control, and
// vendored wireguard-go/quic-go packages without modifying upstream sources.
package main

/*
#cgo android LDFLAGS: -llog
#include <stdint.h>
#include <stdlib.h>
#include "jni_shim.h"
*/
import "C"

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"log"
	"net"
	"net/netip"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"sync/atomic"
	"syscall"
	"time"
	"unsafe"

	"github.com/RC-CHN/wg-quic/internal/app"
	"github.com/RC-CHN/wg-quic/internal/config"
	"github.com/RC-CHN/wg-quic/internal/control"
	"github.com/RC-CHN/wg-quic/internal/core"
	"github.com/RC-CHN/wg-quic/internal/peerendpoint"
	"github.com/RC-CHN/wg-quic/third_party/wireguard-go/tun"
	"golang.org/x/sys/unix"
)

// Injected at build time via -ldflags "-X main.bridgeVersion=..." from third_party/wg-quic/VERSION.
var bridgeVersion = "wg-quic-android/0.4.6-bridge"

type activeTunnel struct {
	instance    *core.Instance
	cancel      context.CancelFunc
	controlPath string
	client      control.Client
}

var (
	tunnelsMu     sync.Mutex
	tunnels       = make(map[int32]*activeTunnel)
	nextHandle    atomic.Int32
	lastErrMu     sync.Mutex
	lastErrText   string
	logBufMu      sync.Mutex
	logRing       []string
	maxLogEntries = 512
)

func init() {
	log.SetFlags(0)
	log.SetOutput(androidLogWriter{})
}

type androidLogWriter struct{}

func (androidLogWriter) Write(p []byte) (int, error) {
	line := strings.TrimSpace(string(p))
	if line == "" {
		return len(p), nil
	}
	appendBridgeLog(1, line)
	return len(p), nil
}

func appendBridgeLog(level int, message string) {
	cmsg := C.CString(message)
	C.wgq_android_log(C.int(level), cmsg)
	C.free(unsafe.Pointer(cmsg))

	entry := time.Now().UTC().Format("15:04:05.000") + " " + message
	logBufMu.Lock()
	logRing = append(logRing, entry)
	if len(logRing) > maxLogEntries {
		logRing = logRing[len(logRing)-maxLogEntries:]
	}
	logBufMu.Unlock()
}

func setLastError(err error) {
	lastErrMu.Lock()
	defer lastErrMu.Unlock()
	if err == nil {
		lastErrText = ""
		return
	}
	lastErrText = err.Error()
	appendBridgeLog(3, "error: "+lastErrText)
}

func clearLastError() {
	setLastError(nil)
}

// androidHost adapts Android VpnService's detached TUN file descriptor and
// app-private cache directory to wg-quic's devicehost.Host contract.
type androidHost struct {
	tunFd      int
	controlDir string
	tunAdopted bool
}

func (h *androidHost) ValidateInterfaceName(name string) error {
	if name == "" || len(name) > 15 {
		return fmt.Errorf("invalid interface name %q", name)
	}
	for _, r := range name {
		if (r >= 'a' && r <= 'z') || (r >= 'A' && r <= 'Z') || (r >= '0' && r <= '9') || r == '_' || r == '-' {
			continue
		}
		return fmt.Errorf("invalid interface name character in %q", name)
	}
	return nil
}

func (h *androidHost) ControlPath(_ string) string {
	// Keep the Unix socket path short to stay well under Linux's 108-byte sun_path limit.
	return filepath.Join(h.controlDir, "t.sock")
}

func (h *androidHost) CreateTUN(name string, mtu int) (tun.Device, error) {
	if h.tunFd < 0 {
		return nil, fmt.Errorf("invalid Android TUN fd: %d", h.tunFd)
	}
	dev, realName, err := tun.CreateUnmonitoredTUNFromFD(h.tunFd)
	if err == nil {
		h.tunAdopted = true
		if realName != "" {
			name = realName
		}
		return &fixedMTUTUN{
			Device: dev,
			mtu:    mtu,
			name:   name,
		}, nil
	}
	appendBridgeLog(2, fmt.Sprintf("CreateUnmonitoredTUNFromFD fallback (%v); using direct FD TUN", err))
	rawDev, rawErr := newRawFDTUN(h.tunFd, name, mtu)
	if rawErr == nil {
		h.tunAdopted = true
	}
	return rawDev, rawErr
}

// fixedMTUTUN delegates packet I/O to wireguard-go's NativeTun while returning
// the VpnService-configured MTU directly without needing SIOCGIFMTU ioctl.
type fixedMTUTUN struct {
	tun.Device
	mtu  int
	name string
}

func (t *fixedMTUTUN) MTU() (int, error) {
	return t.mtu, nil
}

func (t *fixedMTUTUN) Name() (string, error) {
	return t.name, nil
}

// rawFDTUN is a minimal fallback tun.Device when SELinux blocks TUNGETIFF on
// an Android VpnService file descriptor.
type rawFDTUN struct {
	file      *os.File
	name      string
	mtu       int
	events    chan tun.Event
	closeOnce sync.Once
	closeErr  error
}

func newRawFDTUN(fd int, name string, mtu int) (tun.Device, error) {
	if err := unix.SetNonblock(fd, true); err != nil {
		return nil, fmt.Errorf("set nonblock on tun fd: %w", err)
	}
	return &rawFDTUN{
		file:   os.NewFile(uintptr(fd), "/dev/tun"),
		name:   name,
		mtu:    mtu,
		events: make(chan tun.Event, 4),
	}, nil
}

func (t *rawFDTUN) File() *os.File { return t.file }

func (t *rawFDTUN) Read(bufs [][]byte, sizes []int, offset int) (int, error) {
	if len(bufs) == 0 || len(sizes) == 0 {
		return 0, nil
	}
	n, err := t.file.Read(bufs[0][offset:])
	if errors.Is(err, syscall.EBADFD) {
		err = os.ErrClosed
	}
	if err != nil {
		return 0, err
	}
	sizes[0] = n
	return 1, nil
}

func (t *rawFDTUN) Write(bufs [][]byte, offset int) (int, error) {
	total := 0
	var errs error
	for _, buf := range bufs {
		n, err := t.file.Write(buf[offset:])
		if errors.Is(err, syscall.EBADFD) {
			return total, os.ErrClosed
		}
		if err != nil {
			errs = errors.Join(errs, err)
		} else {
			total += n
		}
	}
	return total, errs
}

func (t *rawFDTUN) MTU() (int, error)     { return t.mtu, nil }
func (t *rawFDTUN) Name() (string, error) { return t.name, nil }
func (t *rawFDTUN) Events() <-chan tun.Event {
	return t.events
}
func (t *rawFDTUN) BatchSize() int { return 1 }

func (t *rawFDTUN) Close() error {
	t.closeOnce.Do(func() {
		close(t.events)
		t.closeErr = t.file.Close()
	})
	return t.closeErr
}

// resolveHostnameEndpoints resolves any remaining hostname peer endpoints using
// the system resolver as a fallback when Kotlin did not pre-resolve them.
func resolveHostnameEndpoints(ctx context.Context, cfg *config.Config) error {
	resolveCtx, cancel := context.WithTimeout(ctx, 8*time.Second)
	defer cancel()

	for i := range cfg.Peers {
		ep := strings.TrimSpace(cfg.Peers[i].Endpoint)
		if ep == "" {
			continue
		}
		spec, err := peerendpoint.Parse(ep)
		if err != nil {
			return fmt.Errorf("Peer %d Endpoint: %w", i+1, err)
		}
		if _, numeric := spec.AddrPort(); numeric {
			continue
		}
		addrs, err := net.DefaultResolver.LookupNetIP(resolveCtx, "ip", spec.Host)
		if err != nil || len(addrs) == 0 {
			return fmt.Errorf("resolve Peer %d endpoint %q: %w", i+1, spec.Host, err)
		}
		// Prefer IPv4 first when dual-stack is returned, falling back to first IPv6.
		chosen := addrs[0].Unmap()
		for _, candidate := range addrs {
			unmapped := candidate.Unmap()
			if unmapped.Is4() {
				chosen = unmapped
				break
			}
		}
		resolved := netip.AddrPortFrom(chosen, spec.Port).String()
		appendBridgeLog(1, fmt.Sprintf("resolved peer %d endpoint %s -> %s", i+1, ep, resolved))
		cfg.Peers[i].Endpoint = resolved
	}
	return nil
}

//export wgq_version
func wgq_version() *C.char {
	return C.CString(bridgeVersion)
}

//export wgq_generate_private_key
func wgq_generate_private_key() *C.char {
	key, err := app.GeneratePrivateKey()
	if err != nil {
		setLastError(err)
		return C.CString("")
	}
	return C.CString(key)
}

//export wgq_derive_public_key
func wgq_derive_public_key(privateKey *C.char) *C.char {
	pub, err := app.PublicKey(C.GoString(privateKey))
	if err != nil {
		setLastError(err)
		return C.CString("")
	}
	return C.CString(pub)
}

//export wgq_validate_config
func wgq_validate_config(configText *C.char) *C.char {
	_, err := config.Parse(strings.NewReader(C.GoString(configText)))
	if err != nil {
		return C.CString(err.Error())
	}
	return C.CString("")
}

//export wgq_set_disable_tun_offload
func wgq_set_disable_tun_offload(disabled C.int32_t) {
	if disabled != 0 {
		_ = os.Setenv("WG_QUIC_DISABLE_TUN_OFFLOAD", "true")
	} else {
		_ = os.Unsetenv("WG_QUIC_DISABLE_TUN_OFFLOAD")
	}
}

//export wgq_turn_on
func wgq_turn_on(
	interfaceName *C.char,
	tunFd C.int32_t,
	configText *C.char,
	controlDir *C.char,
	debug C.int32_t,
) C.int32_t {
	clearLastError()
	_ = debug

	// Close detached tunFd if we fail before handing ownership to wireguard-go.
	host := &androidHost{
		tunFd: int(tunFd),
	}
	closeUnadoptedFD := func() {
		if !host.tunAdopted && host.tunFd >= 0 {
			_ = unix.Close(host.tunFd)
			host.tunFd = -1
		}
	}

	name := strings.TrimSpace(C.GoString(interfaceName))
	if name == "" {
		name = "wg0"
	}
	ctrlDir := strings.TrimSpace(C.GoString(controlDir))
	if ctrlDir == "" {
		closeUnadoptedFD()
		setLastError(errors.New("controlDir is required"))
		return -1
	}
	host.controlDir = ctrlDir
	if err := os.MkdirAll(ctrlDir, 0o700); err != nil {
		closeUnadoptedFD()
		setLastError(fmt.Errorf("create control dir: %w", err))
		return -2
	}

	cfg, err := config.Parse(strings.NewReader(C.GoString(configText)))
	if err != nil {
		closeUnadoptedFD()
		setLastError(fmt.Errorf("parse config: %w", err))
		return -3
	}

	// Android VpnService handles routing, DNS, and lifecycle; hooks are not executed.
	cfg.Interface.PreUp = nil
	cfg.Interface.PostUp = nil
	cfg.Interface.PreDown = nil
	cfg.Interface.PostDown = nil

	ctx, cancel := context.WithCancel(context.Background())
	if err := resolveHostnameEndpoints(ctx, cfg); err != nil {
		cancel()
		closeUnadoptedFD()
		setLastError(err)
		return -4
	}

	instance, err := core.New(cfg, name, host)
	if err != nil {
		cancel()
		closeUnadoptedFD()
		setLastError(fmt.Errorf("create core instance: %w", err))
		return -5
	}

	if err := instance.Up(ctx); err != nil {
		cancel()
		_ = instance.Close()
		setLastError(fmt.Errorf("start core instance: %w", err))
		return -6
	}

	controlPath := host.ControlPath(name)
	handle := nextHandle.Add(1)
	if handle <= 0 {
		handle = 1
		nextHandle.Store(1)
	}

	tunnelsMu.Lock()
	tunnels[handle] = &activeTunnel{
		instance:    instance,
		cancel:      cancel,
		controlPath: controlPath,
		client:      control.NewClient(controlPath),
	}
	tunnelsMu.Unlock()

	appendBridgeLog(1, fmt.Sprintf(
		"tunnel %s up (handle=%d, mtu=%d, carrier=%s, fec=%s, obfs=%s, peers=%d)",
		name, handle, cfg.EffectiveMTU(), cfg.Transport.Carrier, cfg.Transport.FEC, cfg.Transport.Obfs, len(cfg.Peers),
	))
	return C.int32_t(handle)
}

//export wgq_turn_off
func wgq_turn_off(handle C.int32_t) {
	h := int32(handle)
	tunnelsMu.Lock()
	t, ok := tunnels[h]
	if ok {
		delete(tunnels, h)
	}
	tunnelsMu.Unlock()
	if !ok || t == nil {
		return
	}
	appendBridgeLog(1, fmt.Sprintf("stopping tunnel handle=%d", h))
	t.cancel()
	if err := t.instance.Close(); err != nil {
		appendBridgeLog(2, fmt.Sprintf("tunnel close warning: %v", err))
	}
}

//export wgq_get_status_json
func wgq_get_status_json(handle C.int32_t) *C.char {
	tunnelsMu.Lock()
	t, ok := tunnels[int32(handle)]
	tunnelsMu.Unlock()
	if !ok || t == nil {
		return C.CString("")
	}
	status, err := t.client.Status()
	if err != nil {
		return C.CString("")
	}
	payload, err := json.Marshal(status)
	if err != nil {
		return C.CString("")
	}
	return C.CString(string(payload))
}

//export wgq_update_peer_endpoint
func wgq_update_peer_endpoint(
	handle C.int32_t,
	publicKey *C.char,
	numericEndpoint *C.char,
	generation C.uint64_t,
) *C.char {
	tunnelsMu.Lock()
	t, ok := tunnels[int32(handle)]
	tunnelsMu.Unlock()
	if !ok || t == nil {
		return C.CString("tunnel handle not active")
	}
	err := t.client.SetPeerEndpoint(control.SetPeerEndpointRequest{
		PublicKey:  strings.TrimSpace(C.GoString(publicKey)),
		Endpoint:   strings.TrimSpace(C.GoString(numericEndpoint)),
		Generation: uint64(generation),
	})
	if err != nil {
		return C.CString(err.Error())
	}
	return C.CString("")
}

//export wgq_redial_peer
func wgq_redial_peer(handle C.int32_t, publicKey *C.char) *C.char {
	tunnelsMu.Lock()
	t, ok := tunnels[int32(handle)]
	tunnelsMu.Unlock()
	if !ok || t == nil {
		return C.CString("tunnel handle not active")
	}
	err := t.client.RedialPeer(strings.TrimSpace(C.GoString(publicKey)))
	if err != nil {
		return C.CString(err.Error())
	}
	return C.CString("")
}

//export wgq_last_error
func wgq_last_error() *C.char {
	lastErrMu.Lock()
	msg := lastErrText
	lastErrMu.Unlock()
	return C.CString(msg)
}

//export wgq_drain_logs
func wgq_drain_logs() *C.char {
	logBufMu.Lock()
	if len(logRing) == 0 {
		logBufMu.Unlock()
		return C.CString("")
	}
	joined := strings.Join(logRing, "\n")
	logRing = logRing[:0]
	logBufMu.Unlock()
	return C.CString(joined)
}

func main() {}
