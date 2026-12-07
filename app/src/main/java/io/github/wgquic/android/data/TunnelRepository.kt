package io.github.wgquic.android.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import io.github.wgquic.android.config.ConfigParser
import io.github.wgquic.android.model.SavedTunnel
import io.github.wgquic.android.model.SplitTunnelConfig
import io.github.wgquic.android.model.TunnelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Persists saved wg-quic tunnels encrypted at rest using Android Keystore AES-256-GCM.
 */
class TunnelRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val mutex = Mutex()
    private val storageFile: File
        get() = File(context.filesDir, "tunnels.enc")

    private val _tunnels = MutableStateFlow<List<SavedTunnel>>(emptyList())
    val tunnels: StateFlow<List<SavedTunnel>> = _tunnels.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!storageFile.exists()) {
                _tunnels.value = emptyList()
                return@withLock
            }
            runCatching {
                val encrypted = storageFile.readBytes()
                val plaintext = decrypt(encrypted)
                json.decodeFromString<List<SavedTunnel>>(plaintext)
            }.onSuccess { list ->
                _tunnels.value = list.sortedBy { it.name.lowercase() }
            }.onFailure { err ->
                LogStore.e("TunnelRepository", "Failed to load tunnels: ${err.message}")
                _tunnels.value = emptyList()
            }
        }
    }

    fun getById(id: String): SavedTunnel? = _tunnels.value.firstOrNull { it.id == id }

    suspend fun upsert(tunnel: SavedTunnel): SavedTunnel = withContext(Dispatchers.IO) {
        mutex.withLock {
            val updated = tunnel.copy(updatedAtMillis = System.currentTimeMillis())
            val next = _tunnels.value.filterNot { it.id == updated.id } + updated
            persistLocked(next)
            updated
        }
    }

    suspend fun importFromConf(suggestedName: String, confText: String): SavedTunnel {
        val parsed: TunnelConfig = ConfigParser.parse(confText)
        val uniqueName = makeUniqueName(suggestedName.ifBlank { "wg-quic" })
        return upsert(SavedTunnel(name = uniqueName, config = parsed))
    }

    suspend fun duplicate(tunnelId: String): SavedTunnel? {
        val original = getById(tunnelId) ?: return null
        val uniqueName = makeUniqueName("${original.name} copy")
        return upsert(
            original.copy(
                id = UUID.randomUUID().toString(),
                name = uniqueName,
                createdAtMillis = System.currentTimeMillis(),
                updatedAtMillis = System.currentTimeMillis(),
            )
        )
    }

    suspend fun updateSplitTunnel(tunnelId: String, splitTunnel: SplitTunnelConfig): SavedTunnel? {
        val existing = getById(tunnelId) ?: return null
        return upsert(existing.copy(splitTunnel = splitTunnel))
    }

    suspend fun delete(tunnelId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val next = _tunnels.value.filterNot { it.id == tunnelId }
            persistLocked(next)
        }
    }

    private fun makeUniqueName(base: String): String {
        val cleaned = base.removeSuffix(".conf").trim().ifEmpty { "tunnel" }
        val existingNames = _tunnels.value.map { it.name.lowercase() }.toSet()
        if (cleaned.lowercase() !in existingNames) return cleaned
        var suffix = 2
        while ("$cleaned ($suffix)".lowercase() in existingNames) {
            suffix++
        }
        return "$cleaned ($suffix)"
    }

    private fun persistLocked(list: List<SavedTunnel>) {
        val sorted = list.sortedBy { it.name.lowercase() }
        val raw = json.encodeToString(sorted)
        val encrypted = encrypt(raw)
        val tmp = File(context.filesDir, "tunnels.enc.tmp")
        tmp.writeBytes(encrypted)
        if (!tmp.renameTo(storageFile)) {
            storageFile.writeBytes(encrypted)
            tmp.delete()
        }
        _tunnels.value = sorted
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plaintext: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return ByteArray(1 + iv.size + ciphertext.size).apply {
            this[0] = iv.size.toByte()
            System.arraycopy(iv, 0, this, 1, iv.size)
            System.arraycopy(ciphertext, 0, this, 1 + iv.size, ciphertext.size)
        }
    }

    private fun decrypt(payload: ByteArray): String {
        require(payload.size > 13) { "Corrupted encrypted tunnel store" }
        val ivLen = payload[0].toInt() and 0xFF
        val iv = payload.copyOfRange(1, 1 + ivLen)
        val ciphertext = payload.copyOfRange(1 + ivLen, payload.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "wg_quic_tunnel_store_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
