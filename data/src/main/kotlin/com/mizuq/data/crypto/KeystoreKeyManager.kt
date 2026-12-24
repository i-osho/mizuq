package com.mizuq.data.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Generates, wraps, and unwraps the random 256-bit SQLCipher database key using
 * a non-exportable AES-256-GCM key held in the Android Keystore.
 *
 * The wrapping key is intentionally NOT user-authentication-bound so the SMS
 * receiver can open the database while the app is closed and the device is locked.
 * The wrapped blob lives inside [Context.getNoBackupFilesDir].
 */
class KeystoreKeyManager(
    context: Context,
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
    private val wrappedKeyFileName: String = DEFAULT_WRAPPED_FILE_NAME,
) {
    private val appContext = context.applicationContext
    private val wrappedFile: File
        get() = File(appContext.noBackupFilesDir, wrappedKeyFileName)

    /**
     * Returns the unwrapped 256-bit database key bytes (creating and wrapping one on first launch).
     * Callers should zero the returned array best-effort once passed to SQLCipher.
     */
    fun getOrCreateDatabaseKey(): ByteArray {
        val file = wrappedFile
        return if (file.isFile) {
            unwrapKey(file.readBytes())
        } else {
            val rawKey = ByteArray(DB_KEY_BYTES)
            SecureRandom().nextBytes(rawKey)
            val wrapped = wrapKey(rawKey)
            writeAtomically(file, wrapped)
            rawKey
        }
    }

    /** Deletes the wrapped DB key blob (used by "delete all data"). */
    fun clearWrappedKey() {
        val file = wrappedFile
        if (file.exists()) {
            file.delete()
        }
    }

    private fun wrapKey(rawKey: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateWrappingKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(rawKey)
        require(iv.size == GCM_IV_BYTES) { "Unexpected GCM IV length: ${iv.size}" }
        return ByteArray(1 + iv.size + ciphertext.size).apply {
            this[0] = BLOB_VERSION
            System.arraycopy(iv, 0, this, 1, iv.size)
            System.arraycopy(ciphertext, 0, this, 1 + iv.size, ciphertext.size)
        }
    }

    private fun unwrapKey(blob: ByteArray): ByteArray {
        require(blob.size > 1 + GCM_IV_BYTES + GCM_TAG_BYTES) { "Wrapped DB key blob is truncated." }
        require(blob[0] == BLOB_VERSION) { "Unsupported wrapped DB key version: ${blob[0]}" }
        val iv = blob.copyOfRange(1, 1 + GCM_IV_BYTES)
        val ciphertext = blob.copyOfRange(1 + GCM_IV_BYTES, blob.size)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        val spec = GCMParameterSpec(GCM_TAG_BITS, iv)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateWrappingKey(), spec)
        return cipher.doFinal(ciphertext)
    }

    private fun getOrCreateWrappingKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec =
            KeyGenParameterSpec
                .Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(AES_KEY_BITS)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setUserAuthenticationRequired(false)
                .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun writeAtomically(
        target: File,
        data: ByteArray,
    ) {
        val parent = target.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeBytes(data)
        if (!tmp.renameTo(target)) {
            target.writeBytes(data)
            tmp.delete()
        }
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val DEFAULT_KEY_ALIAS = "mizuq_db_wrapping_key_v1"
        private const val DEFAULT_WRAPPED_FILE_NAME = "mizuq_db_key.bin"
        private const val BLOB_VERSION: Byte = 1
        private const val AES_KEY_BITS = 256
        private const val DB_KEY_BYTES = 32
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BYTES = 16
        private const val GCM_TAG_BITS = 128
    }
}
