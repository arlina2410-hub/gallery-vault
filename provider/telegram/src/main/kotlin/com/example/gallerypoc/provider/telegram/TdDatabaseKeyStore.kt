package com.example.gallerypoc.provider.telegram

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Wraps TDLib's 32-byte database key with a non-exportable Android Keystore AES-GCM key
 * (PRD §8.1, §9.2). `androidx.security:security-crypto` is deliberately not used (G30).
 *
 * The raw key only exists in memory and is never logged. A Keystore unwrap failure is surfaced
 * as an exception instead of silently deleting the wrapped key, so the existing session is not
 * destroyed without the user's knowledge.
 */
internal class TdDatabaseKeyStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Returns the same 32-byte key across cold starts, creating and wrapping it once. */
    fun loadOrCreate(): ByteArray {
        prefs.getString(KEY_WRAPPED, null)?.let { encoded ->
            return unwrap(Base64.decode(encoded, Base64.NO_WRAP))
        }
        val raw = ByteArray(KEY_BYTES).also { java.security.SecureRandom().nextBytes(it) }
        val wrapped = wrap(raw)
        prefs.edit()
            .putString(KEY_WRAPPED, Base64.encodeToString(wrapped, Base64.NO_WRAP))
            .commit()
        return raw
    }

    private fun wrap(raw: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keystoreKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(raw)
        return iv + encrypted
    }

    private fun unwrap(wrapped: ByteArray): ByteArray {
        require(wrapped.size > GCM_IV_BYTES) { "Wrapped TDLib key is truncated" }
        val iv = wrapped.copyOfRange(0, GCM_IV_BYTES)
        val encrypted = wrapped.copyOfRange(GCM_IV_BYTES, wrapped.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keystoreKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        val raw = cipher.doFinal(encrypted)
        require(raw.size == KEY_BYTES) { "TDLib key has an unexpected length" }
        return raw
    }

    private fun keystoreKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(false)
                .build(),
        )
        return generator.generateKey()
    }

    internal companion object {
        internal const val KEY_ALIAS = "gv_tdlib_db_key"
        internal const val PREFS_NAME = "gv_tdlib_key"
        internal const val KEY_WRAPPED = "wrapped_database_key"

        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_BYTES = 32
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
    }
}
