package com.personal.garminglance.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class CachedBearerToken(
    val token: String,
    val expiresAtEpochSeconds: Long,
    val apiKeyFingerprint: String,
)

/**
 * Stores the Garmin Personal API key and cached bearer token encrypted with
 * an AES-256-GCM key held inside the Android Keystore.
 *
 * Neither the API key nor the bearer token is ever logged or written in plaintext.
 */
class SecureCredentialStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    fun saveApiKey(rawKey: String) {
        val cleaned = rawKey.trim()
        require(cleaned.isNotEmpty()) { "API key cannot be empty." }
        val encrypted = encrypt(cleaned)
        prefs.edit()
            .putString(KEY_ENCRYPTED_API_KEY, encrypted)
            // Always clear any cached bearer token when a new key is saved.
            .remove(KEY_ENCRYPTED_BEARER_TOKEN)
            .remove(KEY_TOKEN_EXPIRES_AT)
            .remove(KEY_TOKEN_KEY_FINGERPRINT)
            .apply()
    }

    fun getApiKey(): String? {
        val stored = prefs.getString(KEY_ENCRYPTED_API_KEY, null) ?: return null
        return runCatching { decrypt(stored) }.getOrNull()
    }

    fun hasApiKey(): Boolean = prefs.contains(KEY_ENCRYPTED_API_KEY) && getApiKey() != null

    /**
     * Returns a short masked preview (e.g. "••••••ab12") strictly for display in the UI.
     */
    fun getMaskedKeyHint(): String? {
        val key = getApiKey() ?: return null
        return if (key.length <= 8) {
            "••••••••"
        } else {
            "••••••••" + key.takeLast(4)
        }
    }

    fun clearApiKey() {
        prefs.edit()
            .remove(KEY_ENCRYPTED_API_KEY)
            .remove(KEY_ENCRYPTED_BEARER_TOKEN)
            .remove(KEY_TOKEN_EXPIRES_AT)
            .remove(KEY_TOKEN_KEY_FINGERPRINT)
            .apply()
    }

    fun saveBearerToken(token: String, expiresAtEpochSeconds: Long, apiKey: String) {
        val encrypted = encrypt(token)
        prefs.edit()
            .putString(KEY_ENCRYPTED_BEARER_TOKEN, encrypted)
            .putLong(KEY_TOKEN_EXPIRES_AT, expiresAtEpochSeconds)
            .putString(KEY_TOKEN_KEY_FINGERPRINT, fingerprint(apiKey))
            .apply()
    }

    fun getBearerToken(forApiKey: String): CachedBearerToken? {
        val stored = prefs.getString(KEY_ENCRYPTED_BEARER_TOKEN, null) ?: return null
        val expiresAt = prefs.getLong(KEY_TOKEN_EXPIRES_AT, 0L)
        val storedFingerprint = prefs.getString(KEY_TOKEN_KEY_FINGERPRINT, null) ?: return null
        if (storedFingerprint != fingerprint(forApiKey) || expiresAt <= 0L) {
            return null
        }
        val token = runCatching { decrypt(stored) }.getOrNull() ?: return null
        return CachedBearerToken(
            token = token,
            expiresAtEpochSeconds = expiresAt,
            apiKeyFingerprint = storedFingerprint,
        )
    }

    fun clearBearerToken() {
        prefs.edit()
            .remove(KEY_ENCRYPTED_BEARER_TOKEN)
            .remove(KEY_TOKEN_EXPIRES_AT)
            .remove(KEY_TOKEN_KEY_FINGERPRINT)
            .apply()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE,
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLength = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLength)
        val ciphertext = combined.copyOfRange(1 + ivLength, combined.size)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), spec)
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    private fun fingerprint(apiKey: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(apiKey.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(digest, Base64.NO_WRAP)
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "garmin_glance_master_key_v1"
        const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_LENGTH_BITS = 128
        const val PREFS_NAME = "garmin_secure_credentials"
        const val KEY_ENCRYPTED_API_KEY = "enc_api_key"
        const val KEY_ENCRYPTED_BEARER_TOKEN = "enc_bearer_token"
        const val KEY_TOKEN_EXPIRES_AT = "bearer_expires_at"
        const val KEY_TOKEN_KEY_FINGERPRINT = "bearer_key_fp"
    }
}
