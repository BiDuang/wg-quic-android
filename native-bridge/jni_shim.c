#include "jni_shim.h"

#include <stdint.h>
#include <stdlib.h>

// Functions exported from Go (native-bridge/android_bridge.go).
// Go's *C.char maps to non-const char* in CGO exports.
extern char *wgq_version(void);
extern char *wgq_generate_private_key(void);
extern char *wgq_derive_public_key(char *privateKey);
extern char *wgq_validate_config(char *configText);
extern int32_t wgq_turn_on(
    char *interfaceName,
    int32_t tunFd,
    char *configText,
    char *controlDir,
    int32_t debug
);
extern void wgq_turn_off(int32_t handle);
extern char *wgq_get_status_json(int32_t handle);
extern char *wgq_update_peer_endpoint(
    int32_t handle,
    char *publicKey,
    char *numericEndpoint,
    uint64_t generation
);
extern char *wgq_redial_peer(int32_t handle, char *publicKey);
extern char *wgq_last_error(void);
extern char *wgq_drain_logs(void);
extern void wgq_set_disable_tun_offload(int32_t disabled);

#ifdef __ANDROID__
#include <android/log.h>
#include <jni.h>

void wgq_android_log(int level, const char *message) {
    if (message == NULL) {
        return;
    }
    int prio = ANDROID_LOG_INFO;
    switch (level) {
        case 0: prio = ANDROID_LOG_DEBUG; break;
        case 1: prio = ANDROID_LOG_INFO; break;
        case 2: prio = ANDROID_LOG_WARN; break;
        case 3: prio = ANDROID_LOG_ERROR; break;
        default: prio = ANDROID_LOG_INFO; break;
    }
    __android_log_write(prio, "wg-quic-go", message);
}

static jstring consume_c_string(JNIEnv *env, char *value) {
    if (value == NULL) {
        return (*env)->NewStringUTF(env, "");
    }
    jstring result = (*env)->NewStringUTF(env, value);
    free(value);
    return result;
}

JNIEXPORT jstring JNICALL
Java_io_github_wgquic_android_nativebridge_WgQuicNative_nativeVersion(
    JNIEnv *env,
    jobject thiz
) {
    (void)thiz;
    return consume_c_string(env, wgq_version());
}

JNIEXPORT jstring JNICALL
Java_io_github_wgquic_android_nativebridge_WgQuicNative_nativeGeneratePrivateKey(
    JNIEnv *env,
    jobject thiz
) {
    (void)thiz;
    return consume_c_string(env, wgq_generate_private_key());
}

JNIEXPORT jstring JNICALL
Java_io_github_wgquic_android_nativebridge_WgQuicNative_nativeDerivePublicKey(
    JNIEnv *env,
    jobject thiz,
    jstring jPrivateKey
) {
    (void)thiz;
    if (jPrivateKey == NULL) {
        return (*env)->NewStringUTF(env, "");
    }
    const char *privateKey = (*env)->GetStringUTFChars(env, jPrivateKey, NULL);
    char *pub = wgq_derive_public_key((char *)privateKey);
    (*env)->ReleaseStringUTFChars(env, jPrivateKey, privateKey);
    return consume_c_string(env, pub);
}

JNIEXPORT jstring JNICALL
Java_io_github_wgquic_android_nativebridge_WgQuicNative_nativeValidateConfig(
    JNIEnv *env,
    jobject thiz,
    jstring jConfigText
) {
    (void)thiz;
    if (jConfigText == NULL) {
        return (*env)->NewStringUTF(env, "configuration is empty");
    }
    const char *configText = (*env)->GetStringUTFChars(env, jConfigText, NULL);
    char *err = wgq_validate_config((char *)configText);
    (*env)->ReleaseStringUTFChars(env, jConfigText, configText);
    return consume_c_string(env, err);
}

JNIEXPORT jint JNICALL
Java_io_github_wgquic_android_nativebridge_WgQuicNative_nativeTurnOn(
    JNIEnv *env,
    jobject thiz,
    jstring jInterfaceName,
    jint tunFd,
    jstring jConfigText,
    jstring jControlDir,
    jboolean debug
) {
    (void)thiz;
    if (jInterfaceName == NULL || jConfigText == NULL || jControlDir == NULL) {
        return -1;
    }
    const char *iface = (*env)->GetStringUTFChars(env, jInterfaceName, NULL);
    const char *cfg = (*env)->GetStringUTFChars(env, jConfigText, NULL);
    const char *ctrlDir = (*env)->GetStringUTFChars(env, jControlDir, NULL);

    int32_t handle = wgq_turn_on(
        (char *)iface,
        (int32_t)tunFd,
        (char *)cfg,
        (char *)ctrlDir,
        debug == JNI_TRUE ? 1 : 0
    );

    (*env)->ReleaseStringUTFChars(env, jInterfaceName, iface);
    (*env)->ReleaseStringUTFChars(env, jConfigText, cfg);
    (*env)->ReleaseStringUTFChars(env, jControlDir, ctrlDir);
    return (jint)handle;
}

JNIEXPORT void JNICALL
Java_io_github_wgquic_android_nativebridge_WgQuicNative_nativeTurnOff(
    JNIEnv *env,
    jobject thiz,
    jint handle
) {
    (void)env;
    (void)thiz;
    wgq_turn_off((int32_t)handle);
}

JNIEXPORT jstring JNICALL
Java_io_github_wgquic_android_nativebridge_WgQuicNative_nativeGetStatusJson(
    JNIEnv *env,
    jobject thiz,
    jint handle
) {
    (void)thiz;
    return consume_c_string(env, wgq_get_status_json((int32_t)handle));
}

JNIEXPORT jstring JNICALL
Java_io_github_wgquic_android_nativebridge_WgQuicNative_nativeUpdatePeerEndpoint(
    JNIEnv *env,
    jobject thiz,
    jint handle,
    jstring jPublicKey,
    jstring jNumericEndpoint,
    jlong generation
) {
    (void)thiz;
    if (jPublicKey == NULL || jNumericEndpoint == NULL) {
        return (*env)->NewStringUTF(env, "publicKey and numericEndpoint are required");
    }
    const char *pubKey = (*env)->GetStringUTFChars(env, jPublicKey, NULL);
    const char *endpoint = (*env)->GetStringUTFChars(env, jNumericEndpoint, NULL);

    char *err = wgq_update_peer_endpoint(
        (int32_t)handle,
        (char *)pubKey,
        (char *)endpoint,
        (uint64_t)generation
    );

    (*env)->ReleaseStringUTFChars(env, jPublicKey, pubKey);
    (*env)->ReleaseStringUTFChars(env, jNumericEndpoint, endpoint);
    return consume_c_string(env, err);
}

JNIEXPORT jstring JNICALL
Java_io_github_wgquic_android_nativebridge_WgQuicNative_nativeRedialPeer(
    JNIEnv *env,
    jobject thiz,
    jint handle,
    jstring jPublicKey
) {
    (void)thiz;
    if (jPublicKey == NULL) {
        return (*env)->NewStringUTF(env, "publicKey is required");
    }
    const char *pubKey = (*env)->GetStringUTFChars(env, jPublicKey, NULL);
    char *err = wgq_redial_peer((int32_t)handle, (char *)pubKey);
    (*env)->ReleaseStringUTFChars(env, jPublicKey, pubKey);
    return consume_c_string(env, err);
}

JNIEXPORT jstring JNICALL
Java_io_github_wgquic_android_nativebridge_WgQuicNative_nativeLastError(
    JNIEnv *env,
    jobject thiz
) {
    (void)thiz;
    return consume_c_string(env, wgq_last_error());
}

JNIEXPORT jstring JNICALL
Java_io_github_wgquic_android_nativebridge_WgQuicNative_nativeDrainLogs(
    JNIEnv *env,
    jobject thiz
) {
    (void)thiz;
    return consume_c_string(env, wgq_drain_logs());
}

JNIEXPORT void JNICALL
Java_io_github_wgquic_android_nativebridge_WgQuicNative_nativeSetDisableTunOffload(
    JNIEnv *env,
    jobject thiz,
    jboolean disabled
) {
    (void)env;
    (void)thiz;
    wgq_set_disable_tun_offload(disabled == JNI_TRUE ? 1 : 0);
}

#else

#include <stdio.h>

void wgq_android_log(int level, const char *message) {
    (void)level;
    if (message != NULL) {
        fprintf(stderr, "[wg-quic-go] %s\n", message);
    }
}

#endif
