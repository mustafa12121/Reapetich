package com.example.media

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Protects offline vault license manifests, Widevine keySetIds, and the 256-bit AES key
 * used to encrypt cached offline video chunks using a hardware/KeyStore-backed AES-256-GCM key.
 */
class VaultCryptoManager(private val context: Context) {

    private val keyAlias = "coursevault_offline_master_key"
    private val licensesDir: File by lazy {
        File(context.applicationContext.filesDir, "vault_licenses").apply { mkdirs() }
    }
    private val cacheKeyFile: File by lazy {
        File(licensesDir, "media_cache_key.bin")
    }

    @Volatile
    private var cachedMediaCacheKey: ByteArray? = null

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()

        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply { init(spec) }
            .generateKey()
    }

    /**
     * Returns a 256-bit (32-byte) AES key for Media3 AesCipherDataSource/AesCipherDataSink,
     * stored on disk wrapped with the AndroidKeyStore master key.
     */
    @Synchronized
    fun getOrCreateMediaCacheKey(): ByteArray {
        cachedMediaCacheKey?.let { return it }

        if (cacheKeyFile.exists()) {
            val unwrapped = runCatching {
                val envelope = JSONObject(cacheKeyFile.readText())
                val iv = Base64.decode(envelope.getString("iv"), Base64.NO_WRAP)
                val data = Base64.decode(envelope.getString("data"), Base64.NO_WRAP)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
                cipher.doFinal(data)
            }.getOrNull()
            if (unwrapped != null && unwrapped.size == 32) {
                cachedMediaCacheKey = unwrapped
                return unwrapped
            }
        }

        val rawKey = ByteArray(32).apply { SecureRandom().nextBytes(this) }
        runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val encrypted = cipher.doFinal(rawKey)
            val envelope = JSONObject().apply {
                put("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                put("data", Base64.encodeToString(encrypted, Base64.NO_WRAP))
            }.toString()
            cacheKeyFile.writeText(envelope)
        }
        cachedMediaCacheKey = rawKey
        return rawKey
    }

    fun saveVaultLicense(
        lectureId: String,
        userId: String,
        drmScheme: String,
        keySetId: ByteArray? = null,
    ) {
        val payload = JSONObject().apply {
            put("lectureId", lectureId)
            put("userId", userId)
            put("drmScheme", drmScheme)
            put("grantedAtMs", System.currentTimeMillis())
            if (keySetId != null) {
                put("keySetId", Base64.encodeToString(keySetId, Base64.NO_WRAP))
            }
        }.toString().toByteArray(Charsets.UTF_8)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(payload)
        val iv = cipher.iv

        val envelope = JSONObject().apply {
            put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("data", Base64.encodeToString(encrypted, Base64.NO_WRAP))
        }.toString()

        File(licensesDir, "$lectureId.vault").writeText(envelope)
    }

    fun readVaultLicenseKeySetId(lectureId: String, expectedUserId: String): ByteArray? {
        val file = File(licensesDir, "$lectureId.vault")
        if (!file.exists()) return null
        return runCatching {
            val envelope = JSONObject(file.readText())
            val iv = Base64.decode(envelope.getString("iv"), Base64.NO_WRAP)
            val data = Base64.decode(envelope.getString("data"), Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            val decrypted = JSONObject(String(cipher.doFinal(data), Charsets.UTF_8))
            if (decrypted.optString("userId") != expectedUserId) return null
            val b64 = decrypted.optString("keySetId", "")
            if (b64.isNotBlank()) Base64.decode(b64, Base64.NO_WRAP) else null
        }.getOrNull()
    }

    fun hasValidVaultLicense(lectureId: String, expectedUserId: String): Boolean {
        val file = File(licensesDir, "$lectureId.vault")
        if (!file.exists()) return false
        return runCatching {
            val envelope = JSONObject(file.readText())
            val iv = Base64.decode(envelope.getString("iv"), Base64.NO_WRAP)
            val data = Base64.decode(envelope.getString("data"), Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            val decrypted = JSONObject(String(cipher.doFinal(data), Charsets.UTF_8))
            decrypted.optString("userId") == expectedUserId &&
                decrypted.optString("lectureId") == lectureId
        }.getOrDefault(false)
    }

    fun removeVaultLicense(lectureId: String) {
        val file = File(licensesDir, "$lectureId.vault")
        if (file.exists()) file.delete()
    }
}
