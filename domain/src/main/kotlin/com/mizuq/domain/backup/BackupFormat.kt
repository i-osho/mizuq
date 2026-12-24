/*
 * Encrypted backup binary header format, KDF parameters, passphrase helpers, and crypto interface.
 */
package com.mizuq.domain.backup

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom

/** Errors emitted while validating, decrypting, or restoring a `.mizuqbak` file. */
public sealed class BackupException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    /** Returned uniformly for wrong passphrase, truncation, corruption, or tampered header/body. */
    public class InvalidBackup(
        cause: Throwable? = null,
    ) : BackupException("Backup file is invalid or passphrase is incorrect.", cause)

    /** Returned when a backup declares a newer format or snapshot version than this app supports. */
    public class UnsupportedNewerVersion(
        public val foundVersion: Int,
        public val maxSupportedVersion: Int,
    ) : BackupException("Backup version $foundVersion requires a newer version of mizuq.")

    /** Returned when a user supplies a passphrase shorter than the required minimum length. */
    public class WeakPassphrase(
        public val minLength: Int,
    ) : BackupException("Passphrase must be at least $minLength characters.")
}

/** Key derivation parameters stored in the backup header so defaults can be raised over time. */
public data class KdfParams(
    public val kdfId: Int = KDF_ARGON2ID,
    public val memoryKiB: Int = DEFAULT_MEMORY_KIB,
    public val iterations: Int = DEFAULT_ITERATIONS,
) {
    init {
        require(kdfId == KDF_ARGON2ID) { "Unsupported kdfId: $kdfId" }
        require(memoryKiB >= MIN_ALLOWED_MEMORY_KIB) { "memoryKiB must be >= $MIN_ALLOWED_MEMORY_KIB" }
        require(iterations >= MIN_ALLOWED_ITERATIONS) { "iterations must be >= $MIN_ALLOWED_ITERATIONS" }
    }

    public companion object {
        /** KDF identifier 1 = Argon2id (parallelism fixed at 1). */
        public const val KDF_ARGON2ID: Int = 1

        /** Default Argon2id memory: 64 MiB (65,536 KiB). */
        public const val DEFAULT_MEMORY_KIB: Int = 65_536

        /** Default Argon2id iterations: 3. */
        public const val DEFAULT_ITERATIONS: Int = 3

        /** Minimum accepted memory floor (8 MiB) preventing trivially weakened files. */
        public const val MIN_ALLOWED_MEMORY_KIB: Int = 8_192

        /** Minimum accepted iteration floor. */
        public const val MIN_ALLOWED_ITERATIONS: Int = 1

        /** Maximum memory cap (512 MiB) preventing hostile-header OOM attacks during restore. */
        public const val MAX_ALLOWED_MEMORY_KIB: Int = 524_288

        /** Maximum iteration cap preventing hostile-header CPU DoS during restore. */
        public const val MAX_ALLOWED_ITERATIONS: Int = 20
    }
}

/** Parsed 59-byte binary header of a `.mizuqbak` file (used verbatim as AEAD AAD). */
public data class BackupHeader(
    public val formatVersion: Int,
    public val kdfParams: KdfParams,
    public val salt: ByteArray,
    public val nonce: ByteArray,
) {
    init {
        require(salt.size == SALT_BYTES) { "salt must be $SALT_BYTES bytes." }
        require(nonce.size == NONCE_BYTES) { "nonce must be $NONCE_BYTES bytes." }
    }

    /** Encodes this header to the exact 59-byte big-endian wire representation (also used as AAD). */
    public fun toBytes(): ByteArray =
        ByteBuffer
            .allocate(HEADER_BYTES)
            .order(ByteOrder.BIG_ENDIAN)
            .put(MAGIC_BYTES)
            .putShort(formatVersion.toShort())
            .put(kdfParams.kdfId.toByte())
            .putInt(kdfParams.memoryKiB)
            .putInt(kdfParams.iterations)
            .put(salt)
            .put(nonce)
            .array()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BackupHeader) return false
        return formatVersion == other.formatVersion &&
            kdfParams == other.kdfParams &&
            salt.contentEquals(other.salt) &&
            nonce.contentEquals(other.nonce)
    }

    override fun hashCode(): Int {
        var result = formatVersion
        result = 31 * result + kdfParams.hashCode()
        result = 31 * result + salt.contentHashCode()
        result = 31 * result + nonce.contentHashCode()
        return result
    }

    public companion object {
        /** 8-byte file magic `"MIZUQBK1"`. */
        public val MAGIC_BYTES: ByteArray = "MIZUQBK1".toByteArray(Charsets.US_ASCII)

        /** Current backup envelope format version. */
        public const val CURRENT_FORMAT_VERSION: Int = 1

        /** Default backup file extension. */
        public const val FILE_EXTENSION: String = "mizuqbak"

        public const val SALT_BYTES: Int = 16
        public const val NONCE_BYTES: Int = 24
        public const val HEADER_BYTES: Int = 8 + 2 + 1 + 4 + 4 + SALT_BYTES + NONCE_BYTES // 59 bytes
        public const val AEAD_TAG_BYTES: Int = 16

        /**
         * Parses and validates the header bytes from [fileBytes].
         * Throws [BackupException.UnsupportedNewerVersion] when `format_version > CURRENT_FORMAT_VERSION`
         * and [BackupException.InvalidBackup] for any magic, truncation, or bounds error.
         */
        public fun parse(fileBytes: ByteArray): BackupHeader {
            if (fileBytes.size <= HEADER_BYTES + AEAD_TAG_BYTES) {
                throw BackupException.InvalidBackup()
            }
            val magic = fileBytes.copyOfRange(0, MAGIC_BYTES.size)
            val buf = ByteBuffer.wrap(fileBytes, MAGIC_BYTES.size, HEADER_BYTES - MAGIC_BYTES.size)
            buf.order(ByteOrder.BIG_ENDIAN)

            val version = buf.short.toInt() and 0xFFFF
            if (magic.contentEquals(MAGIC_BYTES) && version > CURRENT_FORMAT_VERSION) {
                throw BackupException.UnsupportedNewerVersion(version, CURRENT_FORMAT_VERSION)
            }
            val kdfId = buf.get().toInt() and 0xFF
            val memKiB = buf.int
            val iterations = buf.int
            val headerInvalid =
                !magic.contentEquals(MAGIC_BYTES) ||
                    version < 1 ||
                    kdfId != KdfParams.KDF_ARGON2ID ||
                    memKiB !in KdfParams.MIN_ALLOWED_MEMORY_KIB..KdfParams.MAX_ALLOWED_MEMORY_KIB ||
                    iterations !in KdfParams.MIN_ALLOWED_ITERATIONS..KdfParams.MAX_ALLOWED_ITERATIONS
            if (headerInvalid) {
                throw BackupException.InvalidBackup()
            }

            val salt = ByteArray(SALT_BYTES).also { buf.get(it) }
            val nonce = ByteArray(NONCE_BYTES).also { buf.get(it) }
            return BackupHeader(
                formatVersion = version,
                kdfParams = KdfParams(kdfId = kdfId, memoryKiB = memKiB, iterations = iterations),
                salt = salt,
                nonce = nonce,
            )
        }

        /** Generates a new header with cryptographically random salt and nonce. */
        public fun create(
            kdfParams: KdfParams = KdfParams(),
            random: SecureRandom = SecureRandom(),
        ): BackupHeader {
            val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
            val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
            return BackupHeader(
                formatVersion = CURRENT_FORMAT_VERSION,
                kdfParams = kdfParams,
                salt = salt,
                nonce = nonce,
            )
        }
    }
}

/** Qualitative strength rating for a backup passphrase. */
public enum class PassphraseStrength {
    TOO_SHORT,
    WEAK,
    FAIR,
    STRONG,
}

/** Pure passphrase policy and strength evaluation shared across domain and UI. */
public object BackupPassphrase {
    public const val MIN_LENGTH: Int = 8
    public const val RECOMMENDED_LENGTH: Int = 12

    /** Evaluates [passphrase] without retaining or logging its contents. */
    public fun evaluateStrength(passphrase: CharArray): PassphraseStrength {
        if (passphrase.size < MIN_LENGTH) return PassphraseStrength.TOO_SHORT
        var categories = 0
        if (passphrase.any { it.isLowerCase() }) categories++
        if (passphrase.any { it.isUpperCase() }) categories++
        if (passphrase.any { it.isDigit() }) categories++
        if (passphrase.any { !it.isLetterOrDigit() }) categories++

        return when {
            passphrase.size >= RECOMMENDED_LENGTH && categories >= 3 -> PassphraseStrength.STRONG
            passphrase.size >= RECOMMENDED_LENGTH && categories >= 2 -> PassphraseStrength.FAIR
            categories >= 3 -> PassphraseStrength.FAIR
            else -> PassphraseStrength.WEAK
        }
    }
}

/**
 * Cryptographic primitive contract implemented by `:data` (Lazysodium native libsodium).
 */
public interface BackupCrypto {
    /** Derives a 256-bit key using Argon2id (p=1) and encrypts [plaintext] with XChaCha20-Poly1305. */
    public fun encrypt(
        passphrase: CharArray,
        plaintext: ByteArray,
        header: BackupHeader,
        aad: ByteArray,
    ): ByteArray

    /**
     * Derives the key from [passphrase] and decrypts + authenticates [ciphertext] using [aad].
     * Returns `null` on wrong passphrase, tampered AAD, or corrupted ciphertext.
     */
    public fun decryptOrNull(
        passphrase: CharArray,
        ciphertext: ByteArray,
        header: BackupHeader,
        aad: ByteArray,
    ): ByteArray?
}
