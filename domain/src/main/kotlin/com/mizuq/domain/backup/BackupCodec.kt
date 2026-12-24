/*
 * Pure backup envelope encoding, GZIP compression, decryption, and preview extraction.
 */
package com.mizuq.domain.backup

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Encodes and decodes `.mizuqbak` encrypted backup envelopes using an injected [BackupCrypto].
 */
public class BackupCodec(
    private val crypto: BackupCrypto,
    private val random: SecureRandom = SecureRandom(),
) {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    /**
     * Sanitizes, JSON-serializes, GZIP-compresses, and encrypts [snapshot] into `.mizuqbak` bytes.
     *
     * @throws BackupException.WeakPassphrase if [passphrase] is shorter than [BackupPassphrase.MIN_LENGTH].
     */
    public fun encode(
        snapshot: BackupSnapshot,
        passphrase: CharArray,
        kdfParams: KdfParams = KdfParams(),
    ): ByteArray {
        if (passphrase.size < BackupPassphrase.MIN_LENGTH) {
            throw BackupException.WeakPassphrase(BackupPassphrase.MIN_LENGTH)
        }
        val cleanSnapshot = snapshot.sanitizedForExport()
        val payloadBytes = json.encodeToString(BackupSnapshot.serializer(), cleanSnapshot).toByteArray(Charsets.UTF_8)
        val compressed = gzip(payloadBytes)
        val header = BackupHeader.create(kdfParams = kdfParams, random = random)
        val headerBytes = header.toBytes()
        val ciphertext =
            crypto.encrypt(
                passphrase = passphrase,
                plaintext = compressed,
                header = header,
                aad = headerBytes,
            )
        return ByteArray(headerBytes.size + ciphertext.size).apply {
            System.arraycopy(headerBytes, 0, this, 0, headerBytes.size)
            System.arraycopy(ciphertext, 0, this, headerBytes.size, ciphertext.size)
        }
    }

    /**
     * Validates header, derives the key, authenticates and decrypts [backupBytes], decompresses,
     * validates schema version, and returns a [BackupPreview].
     *
     * Throws [BackupException.UnsupportedNewerVersion] for newer versions and generic
     * [BackupException.InvalidBackup] for wrong passphrases, tampering, or corruption.
     */
    public fun decodeAndPreview(
        backupBytes: ByteArray,
        passphrase: CharArray,
    ): BackupPreview {
        val header = BackupHeader.parse(backupBytes)
        val headerBytes = backupBytes.copyOfRange(0, BackupHeader.HEADER_BYTES)
        val ciphertext = backupBytes.copyOfRange(BackupHeader.HEADER_BYTES, backupBytes.size)
        val compressed =
            crypto.decryptOrNull(passphrase = passphrase, ciphertext = ciphertext, header = header, aad = headerBytes)
                ?: throw BackupException.InvalidBackup()
        val sanitized = parseAndValidateSnapshot(compressed).sanitizedForRestore()
        return BackupPreview(
            formatVersion = header.formatVersion,
            schemaVersion = sanitized.schemaVersion,
            accountCount = sanitized.accounts.size,
            transactionCount = sanitized.transactions.size,
            earliestOccurredAt = sanitized.transactions.minOfOrNull { it.occurredAt },
            latestOccurredAt = sanitized.transactions.maxOfOrNull { it.occurredAt },
            pendingCount = sanitized.pendingTransactions.size,
            snapshot = sanitized,
        )
    }

    private fun parseAndValidateSnapshot(compressed: ByteArray): BackupSnapshot {
        val payloadJson =
            try {
                gunzip(compressed).toString(Charsets.UTF_8)
            } catch (e: IOException) {
                throw BackupException.InvalidBackup(e)
            }
        val snapshot =
            try {
                json.decodeFromString(BackupSnapshot.serializer(), payloadJson)
            } catch (e: SerializationException) {
                throw BackupException.InvalidBackup(e)
            } catch (e: IllegalArgumentException) {
                throw BackupException.InvalidBackup(e)
            }
        validateSchemaVersion(snapshot)
        return snapshot
    }

    private fun validateSchemaVersion(snapshot: BackupSnapshot) {
        when {
            snapshot.schemaVersion > BackupSnapshot.CURRENT_SCHEMA_VERSION -> {
                throw BackupException.UnsupportedNewerVersion(
                    foundVersion = snapshot.schemaVersion,
                    maxSupportedVersion = BackupSnapshot.CURRENT_SCHEMA_VERSION,
                )
            }

            snapshot.schemaVersion < 1 -> {
                throw BackupException.InvalidBackup()
            }
        }
    }

    private fun gzip(input: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(input) }
        return bos.toByteArray()
    }

    private fun gunzip(input: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPInputStream(ByteArrayInputStream(input)).use { gis ->
            val buf = ByteArray(8_192)
            var read = gis.read(buf)
            var total = 0
            while (read != -1) {
                total += read
                if (total > MAX_DECOMPRESSED_BYTES) {
                    throw IOException("Backup payload exceeds maximum safe decompressed size.")
                }
                bos.write(buf, 0, read)
                read = gis.read(buf)
            }
        }
        return bos.toByteArray()
    }

    public companion object {
        /** Guard against zip bombs (256 MiB max decompressed JSON payload). */
        private const val MAX_DECOMPRESSED_BYTES: Int = 256 * 1024 * 1024
    }
}
