package com.kryptos.browser

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * EncryptionHelper — V6 security fix (F-02).
 *
 * Uses Android Keystore-backed AES-256-GCM key (hardware-backed if device supports).
 * - Key never leaves Keystore, not extractable, not in APK.
 * - Unique random 12-byte IV per encryption.
 * - Authenticated encryption (GCM) — tampering detected.
 * - Fail-closed: encryption error throws, never returns plaintext.
 *
 * Format: "v1:" + Base64( IV(12 bytes) + ciphertext + tag(16 bytes) )
 *
 * Legacy compatibility:
 *   - decrypt() on a value WITHOUT the "v1:" prefix treats it as legacy plaintext
 *     (from old broken 31-byte-key era) and returns it unchanged.
 *   - Next save re-encrypts in v1 format.
 */
object EncryptionHelper {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "kryptos_password_vault_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LENGTH_BYTES = 12
    private const val TAG_LENGTH_BITS = 128
    private const val PREFIX = "v1:"

    /**
     * Encrypts [data]. Throws on failure (fail-closed) — never returns plaintext.
     */
    fun encrypt(data: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(data.toByteArray(Charsets.UTF_8))

        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)

        return PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    /**
     * Decrypts [data]. If value has no "v1:" prefix, treats it as legacy plaintext
     * and returns it as-is (for backward compatibility with previously stored passwords).
     *
     * Returns empty string if data looks like "v1:" format but decryption fails
     * (tampering / wrong key / corrupt DB row) — fail-closed on decryption too.
     */
    fun decrypt(data: String): String {
        if (data.isEmpty()) return data
        if (!data.startsWith(PREFIX)) {
            // Legacy plaintext (pre-v1 storage) — return as-is
            return data
        }
        return try {
            val combined = Base64.decode(data.substring(PREFIX.length), Base64.NO_WRAP)
            if (combined.size <= IV_LENGTH_BYTES) return ""

            val iv = ByteArray(IV_LENGTH_BYTES)
            val ciphertext = ByteArray(combined.size - IV_LENGTH_BYTES)
            System.arraycopy(combined, 0, iv, 0, IV_LENGTH_BYTES)
            System.arraycopy(combined, IV_LENGTH_BYTES, ciphertext, 0, ciphertext.size)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_LENGTH_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (e: Exception) {
            // Tampered / corrupt / wrong key — return empty (fail-closed)
            ""
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .setUserAuthenticationRequired(false)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }
}
