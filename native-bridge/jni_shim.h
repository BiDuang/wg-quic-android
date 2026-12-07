#ifndef WG_QUIC_ANDROID_JNI_SHIM_H
#define WG_QUIC_ANDROID_JNI_SHIM_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

// C helper invoked by Go to forward log lines to Android Logcat.
void wgq_android_log(int level, const char *message);

// Functions exported from Go (native-bridge/android_bridge.go).
extern char *wgq_version(void);
extern char *wgq_generate_private_key(void);
extern char *wgq_derive_public_key(const char *privateKey);
extern char *wgq_validate_config(const char *configText);
extern int32_t wgq_turn_on(
    const char *interfaceName,
    int32_t tunFd,
    const char *configText,
    const char *controlDir,
    int32_t debug
);
extern void wgq_turn_off(int32_t handle);
extern char *wgq_get_status_json(int32_t handle);
extern char *wgq_update_peer_endpoint(
    int32_t handle,
    const char *publicKey,
    const char *numericEndpoint,
    uint64_t generation
);
extern char *wgq_redial_peer(int32_t handle, const char *publicKey);
extern char *wgq_last_error(void);
extern char *wgq_drain_logs(void);
extern void wgq_set_disable_tun_offload(int32_t disabled);

#ifdef __cplusplus
}
#endif

#endif // WG_QUIC_ANDROID_JNI_SHIM_H
