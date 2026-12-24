package com.mizuq.data.backup

import com.goterl.lazysodium.LazySodiumAndroid
import com.goterl.lazysodium.SodiumAndroid
import com.goterl.lazysodium.interfaces.AEAD
import com.goterl.lazysodium.interfaces.PwHash
import com.mizuq.domain.backup.BackupCrypto
import com.mizuq.domain.backup.BackupHeader
import com.sun.jna.NativeLong
import java.nio.ByteBuffer
import java.nio.CharBuffer

/**
 * Production [BackupCrypto] backed by native libsodium 1.0.20 (16 KB page-aligned via
 * `lazysodium-android:5.2.0`): Argon2id (`crypto_pwhash`, p=1) + XChaCha20-Poly1305-IETF.
 *
 * Chosen after the Step 13a real-device spike on CPH2651:
 * - Lazysodium: 182.7 ms Argon2id, 0.22 ms AEAD (64 KiB)
 * - Bouncy Castle + Tink fallback: 1240.7 ms Argon2id, 75.12 ms AEAD
 */
class LazysodiumBackupCrypto : BackupCrypto {
    private val sodium by lazy { LazySodiumAndroid(SodiumAndroid()) }

    override fun encrypt(
        passphrase: CharArray,
        plaintext: ByteArray,
        header: BackupHeader,
        aad: ByteArray,
    ): ByteArray {
        val key = deriveKey(passphrase, header)
        return try {
            val out = ByteArray(plaintext.size + AEAD.XCHACHA20POLY1305_IETF_ABYTES)
            val cipherLen = LongArray(1)
            val ok =
                sodium.cryptoAeadXChaCha20Poly1305IetfEncrypt(
                    out,
                    cipherLen,
                    plaintext,
                    plaintext.size.toLong(),
                    aad,
                    aad.size.toLong(),
                    null,
                    header.nonce,
                    key,
                )
            check(ok) { "XChaCha20-Poly1305 encryption failed." }
            if (cipherLen[0].toInt() == out.size) out else out.copyOf(cipherLen[0].toInt())
        } finally {
            key.fill(0)
        }
    }

    override fun decryptOrNull(
        passphrase: CharArray,
        ciphertext: ByteArray,
        header: BackupHeader,
        aad: ByteArray,
    ): ByteArray? {
        if (ciphertext.size < AEAD.XCHACHA20POLY1305_IETF_ABYTES) return null
        val key = deriveKey(passphrase, header)
        return try {
            val out = ByteArray(ciphertext.size - AEAD.XCHACHA20POLY1305_IETF_ABYTES)
            val plainLen = LongArray(1)
            val ok =
                sodium.cryptoAeadXChaCha20Poly1305IetfDecrypt(
                    out,
                    plainLen,
                    null,
                    ciphertext,
                    ciphertext.size.toLong(),
                    aad,
                    aad.size.toLong(),
                    header.nonce,
                    key,
                )
            if (!ok) {
                null
            } else if (plainLen[0].toInt() == out.size) {
                out
            } else {
                out.copyOf(plainLen[0].toInt())
            }
        } finally {
            key.fill(0)
        }
    }

    private fun deriveKey(
        passphrase: CharArray,
        header: BackupHeader,
    ): ByteArray {
        val passwordBytes = charToUtf8(passphrase)
        val key = ByteArray(DERIVED_KEY_BYTES)
        var succeeded = false
        try {
            val memBytes = NativeLong(header.kdfParams.memoryKiB.toLong() * 1024L)
            val ok =
                sodium.cryptoPwHash(
                    key,
                    key.size,
                    passwordBytes,
                    passwordBytes.size,
                    header.salt,
                    header.kdfParams.iterations.toLong(),
                    memBytes,
                    PwHash.Alg.PWHASH_ALG_ARGON2ID13,
                )
            check(ok) { "Argon2id key derivation failed." }
            succeeded = true
            return key
        } finally {
            if (!succeeded) key.fill(0)
            passwordBytes.fill(0)
        }
    }

    private fun charToUtf8(chars: CharArray): ByteArray {
        val bb: ByteBuffer = Charsets.UTF_8.encode(CharBuffer.wrap(chars))
        return ByteArray(bb.remaining()).also {
            bb.get(it)
            if (bb.hasArray()) {
                bb.array().fill(0)
            }
        }
    }

    companion object {
        private const val DERIVED_KEY_BYTES = 32
    }
}
