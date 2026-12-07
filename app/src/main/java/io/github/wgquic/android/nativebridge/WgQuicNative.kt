package io.github.wgquic.android.nativebridge

import io.github.wgquic.android.data.LogStore
import io.github.wgquic.android.model.CoreStatus
import kotlinx.serialization.json.Json
import java.security.SecureRandom
import java.util.Base64

object WgQuicNative {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Volatile
    var isLoaded: Boolean = false
        private set

    @Volatile
    var loadError: String? = null
        private set

    init {
        try {
            System.loadLibrary("wgquic")
            isLoaded = true
            loadError = null
        } catch (t: UnsatisfiedLinkError) {
            isLoaded = false
            loadError = t.message
            LogStore.w("WgQuicNative", "libwgquic.so not loaded: ${t.message}")
        }
    }

    private external fun nativeVersion(): String
    private external fun nativeGeneratePrivateKey(): String
    private external fun nativeDerivePublicKey(privateKey: String): String
    private external fun nativeValidateConfig(configText: String): String
    private external fun nativeTurnOn(
        interfaceName: String,
        tunFd: Int,
        configText: String,
        controlDir: String,
        debug: Boolean,
    ): Int
    private external fun nativeTurnOff(handle: Int)
    private external fun nativeGetStatusJson(handle: Int): String
    private external fun nativeUpdatePeerEndpoint(
        handle: Int,
        publicKey: String,
        numericEndpoint: String,
        generation: Long,
    ): String
    private external fun nativeRedialPeer(handle: Int, publicKey: String): String
    private external fun nativeLastError(): String
    private external fun nativeDrainLogs(): String
    private external fun nativeSetDisableTunOffload(disabled: Boolean)

    fun version(): String = if (isLoaded) nativeVersion() else "not-bundled"

    fun generatePrivateKey(): String {
        if (isLoaded) {
            val nativeKey = nativeGeneratePrivateKey()
            if (nativeKey.isNotBlank()) return nativeKey
        }
        // Fallback Curve25519 clamped private key so editor works before native .so is bundled.
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        bytes[0] = (bytes[0].toInt() and 248).toByte()
        bytes[31] = ((bytes[31].toInt() and 127) or 64).toByte()
        return Base64.getEncoder().encodeToString(bytes)
    }

    fun generatePresharedKey(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return Base64.getEncoder().encodeToString(bytes)
    }

    fun derivePublicKey(privateKey: String): String {
        if (!isLoaded || privateKey.isBlank()) return ""
        return nativeDerivePublicKey(privateKey.trim())
    }

    fun validateConfig(configText: String): String? {
        if (!isLoaded) return null
        val err = nativeValidateConfig(configText)
        return err.takeIf { it.isNotBlank() }
    }

    fun setDisableTunOffload(disabled: Boolean) {
        if (isLoaded) {
            nativeSetDisableTunOffload(disabled)
        }
    }

    fun turnOn(
        interfaceName: String,
        tunFd: Int,
        configText: String,
        controlDir: String,
        debug: Boolean,
    ): Int {
        if (!isLoaded) return -100
        return nativeTurnOn(interfaceName, tunFd, configText, controlDir, debug)
    }

    fun turnOff(handle: Int) {
        if (isLoaded && handle > 0) {
            nativeTurnOff(handle)
        }
    }

    fun getStatus(handle: Int): CoreStatus? {
        if (!isLoaded || handle <= 0) return null
        val raw = nativeGetStatusJson(handle)
        if (raw.isBlank()) return null
        return runCatching { json.decodeFromString<CoreStatus>(raw) }.getOrNull()
    }

    fun updatePeerEndpoint(
        handle: Int,
        publicKey: String,
        numericEndpoint: String,
        generation: Long,
    ): String? {
        if (!isLoaded || handle <= 0) return "native engine unavailable"
        val err = nativeUpdatePeerEndpoint(handle, publicKey, numericEndpoint, generation)
        return err.takeIf { it.isNotBlank() }
    }

    fun redialPeer(handle: Int, publicKey: String): String? {
        if (!isLoaded || handle <= 0) return "native engine unavailable"
        val err = nativeRedialPeer(handle, publicKey)
        return err.takeIf { it.isNotBlank() }
    }

    fun lastError(): String = if (isLoaded) nativeLastError() else (loadError ?: "libwgquic.so missing")

    fun drainLogs(): String = if (isLoaded) nativeDrainLogs() else ""
}
