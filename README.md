# wg-quic Android

English | [简体中文](README_CN.md)

Native Android client for [`wg-quic`](https://github.com/RC-CHN/wg-quic), built on Android `VpnService` (rootless) and a thin Go CGO/JNI bridge that directly embeds upstream `wg-quic`'s userspace data plane (WireGuard + QUIC DATAGRAM + adaptive FEC + Salamander obfuscation).

## Features

- **Full `wg-quic` protocol support**: Supports all `# wg-quic:` transport directives (`congestion`, `fec`, `fec-data-shards`, `fec-interleave`, `obfs`, per-peer `peer.fec-latency`).
- **Modern Material 3 UI**:
  - Jetpack Compose + Material 3 with edge-to-edge layout.
  - **Adaptive Light / Dark theme** (Follow System / Light / Dark) + Android 12+ **Dynamic Color (Material You)**.
  - **Built-in i18n**: English & Simplified Chinese (`en` / `zh-CN`) with instant in-app language switching and Android 13+ system per-app locale support.
- **Complete Profile Management**:
  - Multi-tunnel management with Form & Raw `.conf` dual-mode editing.
  - Import from `.conf` file, clipboard, or **offline QR scanner (CameraX + ZXing)**, plus QR export.
  - WireGuard key generation & automatic public key derivation.
  - Encrypted-at-rest storage using **Android Keystore AES-256-GCM** (`allowBackup="false"`).
- **Mobile-first Networking**:
  - **Split Tunneling**: All apps, exclude selected apps, or include only selected apps (self is always bypassed to prevent routing loops).
  - **DDNS & Network Roaming**: Resolves hostname endpoints over the underlying physical network, refreshes periodically, and redials QUIC on Wi-Fi / Cellular switch.
  - **System Integration**: Live throughput foreground notification, Quick Settings Tile, Always-on VPN, optional boot auto-restore.
- **Live Telemetry & Diagnostics**:
  - Real-time RX/TX bytes & rate, QUIC Smoothed/Min RTT, FEC recovered packets, loss estimate, congestion window, and peer handshakes.
  - Built-in filterable & exportable runtime log viewer.

## Building Locally

### Prerequisites

1. **Go 1.25+**: `winget install GoLang.Go` (or from https://go.dev/dl/)
2. **Android Studio** (includes JDK 21 JBR, Android SDK 35, and **NDK Side by Side**)

### 1. Build Native Engine (`libwgquic.so`)

Windows (PowerShell):
```powershell
git submodule update --init --recursive
.\scripts\build-native.ps1
```

Linux / macOS:
```bash
git submodule update --init --recursive
./scripts/build-native.sh
```

### 2. Run / Debug in Android Studio or Build APK

- Open `D:\Code\wg-quic-android` in Android Studio, wait for Gradle Sync, and click **Run** or **Debug**.
- Or run `.\scripts\build-apk.ps1` from PowerShell.
- A GitHub Actions workflow (`.github/workflows/android-build.yml`) is also included for automated cloud APK builds.
