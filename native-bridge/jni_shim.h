#ifndef WG_QUIC_ANDROID_JNI_SHIM_H
#define WG_QUIC_ANDROID_JNI_SHIM_H

#ifdef __cplusplus
extern "C" {
#endif

// C helper invoked by Go to forward log lines to Android Logcat.
void wgq_android_log(int level, const char *message);

#ifdef __cplusplus
}
#endif

#endif // WG_QUIC_ANDROID_JNI_SHIM_H
