package com.mizuq.domain.backup

import com.mizuq.domain.model.AccountKind
import com.mizuq.domain.model.CategoryKind
import com.mizuq.domain.model.CategorySource
import com.mizuq.domain.model.SettingsKeys
import com.mizuq.domain.model.Source
import com.mizuq.domain.model.TxKind
import io.kotest.property.Arb
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class BackupCodecTest {
    private val codec = BackupCodec(FakeBackupCrypto())

    private fun sampleSnapshot(txCount: Int = 2): BackupSnapshot {
        val accounts =
            listOf(
                BackupAccount(
                    id = "a1",
                    name = "HDFC Bank",
                    kind = AccountKind.BANK,
                    openingBalancePaise = 100_000L,
                    bank = "hdfc",
                    accountTail = "1234",
                    createdAt = 1_000L,
                    updatedAt = 1_000L,
                ),
            )
        val categories =
            listOf(
                BackupCategory(id = "food", name = "Food", kind = CategoryKind.EXPENSE, builtin = true),
            )
        val txns =
            (1..txCount).map { idx ->
                BackupTransaction(
                    id = "tx-$idx",
                    accountId = "a1",
                    kind = TxKind.EXPENSE,
                    amountPaise = idx * 1_000L,
                    occurredAt = idx * 10_000L,
                    merchantRaw = "DEMO CAFE",
                    merchant = "Demo Cafe",
                    categoryId = "food",
                    categorySource = CategorySource.RULE,
                    source = Source.SMS,
                    rawTextHash = "hash-$idx",
                    createdAt = idx * 10_000L,
                    updatedAt = idx * 10_000L,
                )
            }
        return BackupSnapshot(
            exportedAtEpochMillis = 50_000L,
            accounts = accounts,
            categories = categories,
            transactions = txns,
            categoryOverrides = listOf(BackupCategoryOverride("Demo Cafe", "food", 20_000L)),
            suppressedKeys = listOf(BackupSuppressedKey("sup-1", 30_000L)),
            settings =
                mapOf(
                    SettingsKeys.ADVANCED_STATS_ENABLED to "true",
                    SettingsKeys.GMAIL_ENABLED to "true",
                    SettingsKeys.APP_LOCK_ENABLED to "true",
                ),
        )
    }

    @Test
    fun `round trip preserves data and sanitizes gmail_enabled and app_lock_enabled`() {
        val pass = "strong-test-passphrase".toCharArray()
        val encoded = codec.encode(sampleSnapshot(), pass)
        val preview = codec.decodeAndPreview(encoded, pass)

        assertEquals(1, preview.formatVersion)
        assertEquals(1, preview.schemaVersion)
        assertEquals(1, preview.accountCount)
        assertEquals(2, preview.transactionCount)
        assertEquals(10_000L, preview.earliestOccurredAt)
        assertEquals(20_000L, preview.latestOccurredAt)
        assertEquals("true", preview.snapshot.settings[SettingsKeys.ADVANCED_STATS_ENABLED])
        assertEquals("false", preview.snapshot.settings[SettingsKeys.GMAIL_ENABLED])
        assertEquals(null, preview.snapshot.settings[SettingsKeys.APP_LOCK_ENABLED])
    }

    @Test
    fun `rejects weak passphrase`() {
        assertThrows(BackupException.WeakPassphrase::class.java) {
            codec.encode(sampleSnapshot(), "short".toCharArray())
        }
        assertEquals(PassphraseStrength.TOO_SHORT, BackupPassphrase.evaluateStrength("1234567".toCharArray()))
        assertEquals(PassphraseStrength.WEAK, BackupPassphrase.evaluateStrength("abcdefgh".toCharArray()))
        assertEquals(PassphraseStrength.STRONG, BackupPassphrase.evaluateStrength("Mizuq!2026Safe".toCharArray()))
    }

    @Test
    fun `wrong passphrase, truncation, and flipped bits all return generic InvalidBackup`() {
        val pass = "correct-horse-battery".toCharArray()
        val encoded = codec.encode(sampleSnapshot(), pass)

        assertThrows(BackupException.InvalidBackup::class.java) {
            codec.decodeAndPreview(encoded, "wrong-passphrase-123".toCharArray())
        }
        assertThrows(BackupException.InvalidBackup::class.java) {
            codec.decodeAndPreview(encoded.copyOf(20), pass)
        }
        // Flip bit in header (AAD tampering).
        val headerFlipped = encoded.copyOf().apply { this[15] = (this[15].toInt() xor 0x01).toByte() }
        assertThrows(BackupException.InvalidBackup::class.java) {
            codec.decodeAndPreview(headerFlipped, pass)
        }
        // Flip bit in ciphertext.
        val bodyFlipped =
            encoded.copyOf().apply {
                val last = size - 1
                this[last] = (this[last].toInt() xor 0x80).toByte()
            }
        assertThrows(BackupException.InvalidBackup::class.java) {
            codec.decodeAndPreview(bodyFlipped, pass)
        }
        // Corrupt magic bytes.
        val badMagic = encoded.copyOf().apply { this[0] = 'X'.code.toByte() }
        assertThrows(BackupException.InvalidBackup::class.java) {
            codec.decodeAndPreview(badMagic, pass)
        }
    }

    @Test
    fun `rejects newer format version and newer schema version clearly`() {
        val pass = "correct-horse-battery".toCharArray()
        val encoded = codec.encode(sampleSnapshot(), pass)
        val futureHeader = encoded.copyOf()
        ByteBuffer
            .wrap(futureHeader, 8, 2)
            .order(ByteOrder.BIG_ENDIAN)
            .putShort(2)

        val ex =
            assertThrows(BackupException.UnsupportedNewerVersion::class.java) {
                codec.decodeAndPreview(futureHeader, pass)
            }
        assertEquals(2, ex.foundVersion)

        val futureSchema = sampleSnapshot().copy(schemaVersion = 99)
        val futureSchemaBytes = codec.encode(futureSchema, pass)
        val schemaEx =
            assertThrows(BackupException.UnsupportedNewerVersion::class.java) {
                codec.decodeAndPreview(futureSchemaBytes, pass)
            }
        assertEquals(99, schemaEx.foundVersion)
    }

    @Test
    fun `property round trip holds for arbitrary merchant notes and amounts`() =
        runTest {
            val pass = "property-test-pass-1".toCharArray()
            checkAll(
                iterations = 100,
                Arb.string(0..60),
                Arb.long(0L..10_000_000_000L),
            ) { note, amount ->
                val base = sampleSnapshot(txCount = 1)
                val snap =
                    base.copy(
                        transactions =
                            listOf(
                                base.transactions.first().copy(
                                    amountPaise = amount,
                                    note = note,
                                ),
                            ),
                    )
                val bytes = codec.encode(snap, pass)
                val preview = codec.decodeAndPreview(bytes, pass)
                assertEquals(
                    amount,
                    preview.snapshot.transactions
                        .first()
                        .amountPaise,
                )
                assertEquals(
                    note,
                    preview.snapshot.transactions
                        .first()
                        .note,
                )
                assertInstanceOf(BackupPreview::class.java, preview)
            }
        }

    @Test
    fun `header bytes match exact 59 byte specification`() {
        val header = BackupHeader.create()
        val bytes = header.toBytes()
        assertEquals(59, bytes.size)
        assertTrue(bytes.copyOfRange(0, 8).contentEquals("MIZUQBK1".toByteArray(Charsets.US_ASCII)))
        assertEquals(header, BackupHeader.parse(bytes + ByteArray(32)))
    }

    /**
     * Pure-JVM AEAD stand-in for testing BackupCodec envelope logic without native libsodium.
     * Production Android crypto uses LazysodiumBackupCrypto (Argon2id + XChaCha20-Poly1305).
     */
    private class FakeBackupCrypto : BackupCrypto {
        override fun encrypt(
            passphrase: CharArray,
            plaintext: ByteArray,
            header: BackupHeader,
            aad: ByteArray,
        ): ByteArray {
            val key = derive(passphrase, header.salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, header.nonce.copyOf(12)))
            cipher.updateAAD(aad)
            return cipher.doFinal(plaintext)
        }

        override fun decryptOrNull(
            passphrase: CharArray,
            ciphertext: ByteArray,
            header: BackupHeader,
            aad: ByteArray,
        ): ByteArray? =
            try {
                val key = derive(passphrase, header.salt)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, header.nonce.copyOf(12)))
                cipher.updateAAD(aad)
                cipher.doFinal(ciphertext)
            } catch (_: Exception) {
                null
            }

        private fun derive(
            passphrase: CharArray,
            salt: ByteArray,
        ): SecretKeySpec {
            val md = MessageDigest.getInstance("SHA-256")
            md.update(salt)
            md.update(String(passphrase).toByteArray(Charsets.UTF_8))
            return SecretKeySpec(md.digest(), "AES")
        }
    }
}
