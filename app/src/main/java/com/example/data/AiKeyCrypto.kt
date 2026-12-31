package com.example.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.model.AiProvider
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts and decrypts locally-entered AI API Keys using Android Keystore-managed
 * AES-256-GCM keys (zero extra dependencies, API 24+ safe).
 * Ciphertext and IV are stored separately in Jetpack DataStore per provider.
 */
object AiKeyCrypto {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val GOOGLE_KEY_ALIAS = "youxin_gemini_api_key_v1"
    private const val QINIU_KEY_ALIAS = "youxin_qiniu_api_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    private fun aliasFor(provider: AiProvider): String = when (provider) {
        AiProvider.GOOGLE -> GOOGLE_KEY_ALIAS
        AiProvider.QINIU -> QINIU_KEY_ALIAS
    }

    data class EncryptedPayload(
        val ciphertextBase64: String,
        val ivBase64: String
    )

    fun maskApiKey(rawKey: String): String {
        val clean = rawKey.trim()
        if (clean.isEmpty()) return ""
        return when {
            clean.length <= 6 -> "••••••"
            clean.length <= 10 -> "${clean.take(2)}••••${clean.takeLast(2)}"
            else -> "${clean.take(4)}••••••${clean.takeLast(4)}"
        }
    }

    fun encrypt(plainText: String, provider: AiProvider = AiProvider.GOOGLE): EncryptedPayload {
        val secretKey = getOrCreateSecretKey(aliasFor(provider))
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val encrypted = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        val iv = cipher.iv
        return EncryptedPayload(
            ciphertextBase64 = Base64.encodeToString(encrypted, Base64.NO_WRAP),
            ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        )
    }

    fun decrypt(
        ciphertextBase64: String,
        ivBase64: String,
        provider: AiProvider = AiProvider.GOOGLE
    ): String? {
        if (ciphertextBase64.isBlank() || ivBase64.isBlank()) return null
        return runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val secretKey = keyStore.getKey(aliasFor(provider), null) as? SecretKey ?: return null
            val ciphertext = Base64.decode(ciphertextBase64, Base64.NO_WRAP)
            val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    fun deleteKeyEntry(provider: AiProvider = AiProvider.GOOGLE) {
        runCatching {
            val alias = aliasFor(provider)
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(alias)) {
                keyStore.deleteEntry(alias)
            }
        }
    }

    private fun getOrCreateSecretKey(alias: String): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(alias, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }
}
