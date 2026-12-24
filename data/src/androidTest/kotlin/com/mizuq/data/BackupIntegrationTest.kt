package com.mizuq.data

import android.content.Context
import android.util.Base64
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mizuq.data.backup.BackupRepositoryImpl
import com.mizuq.data.backup.LazysodiumBackupCrypto
import com.mizuq.data.crypto.KeystoreKeyManager
import com.mizuq.data.db.MizuqDatabase
import com.mizuq.data.repo.AccountRepositoryImpl
import com.mizuq.data.repo.CategoryRepositoryImpl
import com.mizuq.data.repo.SettingsRepositoryImpl
import com.mizuq.data.repo.TransactionRepositoryImpl
import com.mizuq.domain.backup.BackupCodec
import com.mizuq.domain.backup.BackupException
import com.mizuq.domain.backup.BackupTransaction
import com.mizuq.domain.backup.RestoreMode
import com.mizuq.domain.categorizer.BuiltinCategories
import com.mizuq.domain.model.Account
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.AccountKind
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.CategorySource
import com.mizuq.domain.model.SettingsKeys
import com.mizuq.domain.model.Source
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxId
import com.mizuq.domain.model.TxKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real-device integration tests for Step 13:
 * - Lazysodium Argon2id (64 MiB / 3 iter) + XChaCha20-Poly1305 round-trip
 * - Uniform InvalidBackup on wrong passphrase, tampered header, tampered ciphertext
 * - Atomic Replace rollback when a mid-restore failure occurs
 * - Merge skips existing IDs without overwriting
 * - Golden v1 backup file export (written to cache for archival in testdata/backups/v1.mizuqbak)
 */
@RunWith(AndroidJUnit4::class)
class BackupIntegrationTest {
    private lateinit var context: Context
    private lateinit var db: MizuqDatabase
    private lateinit var keyManager: KeystoreKeyManager
    private lateinit var backupRepo: BackupRepositoryImpl
    private val codec = BackupCodec(LazysodiumBackupCrypto())
    private val dbName = "mizuq_backup_test.db"

    @Before
    fun setUp() =
        runBlocking {
            context = InstrumentationRegistry.getInstrumentation().targetContext
            context.deleteDatabase(dbName)
            keyManager = KeystoreKeyManager(context, "mizuq_backup_test_key", "mizuq_backup_test_key.bin")
            keyManager.clearWrappedKey()
            val key = keyManager.getOrCreateDatabaseKey()
            db = MizuqDatabase.openEncrypted(context, key, dbName)
            key.fill(0)
            backupRepo = BackupRepositoryImpl(db)
        }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(dbName)
        keyManager.clearWrappedKey()
    }

    @Test
    fun roundTripReplaceMergeAndAtomicRollbackWorkOnDevice() =
        runBlocking {
            val accRepo = AccountRepositoryImpl(db)
            val catRepo = CategoryRepositoryImpl(db)
            val txRepo = TransactionRepositoryImpl(db)
            val settingsRepo = SettingsRepositoryImpl(db)

            catRepo.upsertCategories(BuiltinCategories.all)
            accRepo.upsertAccount(sampleAccount("a1", "HDFC Main", 100_000L))
            txRepo.insertManual(sampleTx("tx-1", "a1", 25_000L, 1_000_000L, "Original Note"))
            settingsRepo.setBoolean(SettingsKeys.ADVANCED_STATS_ENABLED, true)
            settingsRepo.setBoolean(SettingsKeys.GMAIL_ENABLED, true)

            val snapshot = backupRepo.exportSnapshot(includePending = false, exportedAtEpochMillis = 2_000_000L)
            val pass = "mizuq-golden-test-v1".toCharArray()
            val encStart = System.nanoTime()
            val backupBytes = codec.encode(snapshot, pass)
            val encMs = (System.nanoTime() - encStart) / 1_000_000.0

            // Log base64 golden v1 fixture (synthetic test data only) for archival in testdata/backups/v1.mizuqbak.
            val b64 = Base64.encodeToString(backupBytes, Base64.NO_WRAP)
            Log.i("BackupIntegrationTest", "golden_len=${backupBytes.size} enc=${"%.1f".format(encMs)}ms b64=$b64")

            // Wrong passphrase & tampered bytes fail cleanly with generic InvalidBackup.
            assertInvalidBackup { codec.decodeAndPreview(backupBytes, "wrong-pass-123".toCharArray()) }
            val tamperedHeader = backupBytes.copyOf().apply { this[12] = (this[12].toInt() xor 1).toByte() }
            assertInvalidBackup { codec.decodeAndPreview(tamperedHeader, pass) }
            val tamperedBody = backupBytes.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte() }
            assertInvalidBackup { codec.decodeAndPreview(tamperedBody, pass) }

            val preview = codec.decodeAndPreview(backupBytes, pass)
            assertEquals(1, preview.accountCount)
            assertEquals(1, preview.transactionCount)
            assertEquals("false", preview.snapshot.settings[SettingsKeys.GMAIL_ENABLED])

            // Merge mode skips existing IDs and never overwrites user modifications.
            txRepo.updateTransaction(sampleTx("tx-1", "a1", 99_000L, 1_000_000L, "Edited Note"))
            backupRepo.restoreSnapshot(preview.snapshot, RestoreMode.MERGE)
            val afterMerge = checkNotNull(txRepo.getTransaction(TxId("tx-1")))
            assertEquals(99_000L, afterMerge.amountPaise)
            assertEquals("Edited Note", afterMerge.note)

            // Replace mode restores snapshot cleanly.
            backupRepo.restoreSnapshot(preview.snapshot, RestoreMode.REPLACE)
            val afterReplace = checkNotNull(txRepo.getTransaction(TxId("tx-1")))
            assertEquals(25_000L, afterReplace.amountPaise)
            assertEquals("Original Note", afterReplace.note)

            // Atomic rollback: inject a broken FK reference mid-Replace and confirm existing data is untouched.
            val brokenSnapshot =
                preview.snapshot.copy(
                    transactions =
                        listOf(
                            BackupTransaction(
                                id = "bad-fk-tx",
                                accountId = "missing-account",
                                kind = TxKind.EXPENSE,
                                amountPaise = 10_000L,
                                occurredAt = 1_000_000L,
                                source = Source.MANUAL,
                                createdAt = 1_000_000L,
                                updatedAt = 1_000_000L,
                            ),
                        ),
                )
            var rolledBack = false
            try {
                backupRepo.restoreSnapshot(brokenSnapshot, RestoreMode.REPLACE)
            } catch (_: Exception) {
                rolledBack = true
            }
            assertTrue("Expected FK failure during broken Replace restore", rolledBack)
            val untouched = txRepo.getTransaction(TxId("tx-1"))
            assertEquals(25_000L, untouched?.amountPaise)
            assertFalse(settingsRepo.getBoolean(SettingsKeys.GMAIL_ENABLED, true))
        }

    @Test
    fun large50kBackupAndRestoreCompletesCleanly() =
        runBlocking {
            val accRepo = AccountRepositoryImpl(db)
            val catRepo = CategoryRepositoryImpl(db)
            catRepo.upsertCategories(BuiltinCategories.all)
            accRepo.upsertAccount(sampleAccount("a1", "HDFC Main", 0L))

            val sqlDb = db.openHelper.writableDatabase
            sqlDb.beginTransaction()
            try {
                val stmt =
                    sqlDb.compileStatement(
                        "INSERT INTO transactions " +
                            "(id, account_id, kind, amount_paise, occurred_at, merchant, category_id, " +
                            "category_source, source, user_edited, created_at, updated_at) " +
                            "VALUES (?, 'a1', 'expense', ?, ?, 'Demo Cafe', 'food', 'rule', 'sms', 0, ?, ?)",
                    )
                for (i in 0 until 50_000) {
                    val ts = 1_700_000_000_000L + i * 60_000L
                    stmt.clearBindings()
                    stmt.bindString(1, "bulk-$i")
                    stmt.bindLong(2, 1000L + (i % 5000))
                    stmt.bindLong(3, ts)
                    stmt.bindLong(4, ts)
                    stmt.bindLong(5, ts)
                    stmt.executeInsert()
                }
                stmt.close()
                sqlDb.setTransactionSuccessful()
            } finally {
                sqlDb.endTransaction()
            }

            val pass = "large-backup-test-123".toCharArray()
            val t0 = System.nanoTime()
            val snap = backupRepo.exportSnapshot(includePending = false, exportedAtEpochMillis = 1_800_000_000_000L)
            val encoded = codec.encode(snap, pass)
            val backupMs = (System.nanoTime() - t0) / 1_000_000.0

            val t1 = System.nanoTime()
            val preview = codec.decodeAndPreview(encoded, pass)
            backupRepo.restoreSnapshot(preview.snapshot, RestoreMode.REPLACE)
            val restoreMs = (System.nanoTime() - t1) / 1_000_000.0

            Log.i(
                "BackupIntegrationTest",
                "50k backup: size=${encoded.size}B backup=${"%.0f".format(backupMs)}ms " +
                    "restore=${"%.0f".format(restoreMs)}ms",
            )
            assertEquals(50_000, preview.transactionCount)
            assertEquals(50_000L, db.transactionDao().countAll())
        }

    @Test
    fun goldenV1FixtureRestoresCleanly() =
        runBlocking {
            val testAssets = InstrumentationRegistry.getInstrumentation().context.assets
            val goldenBytes = testAssets.open("v1.mizuqbak").use { it.readBytes() }
            val preview = codec.decodeAndPreview(goldenBytes, "mizuq-golden-test-v1".toCharArray())
            assertEquals(1, preview.accountCount)
            assertEquals(1, preview.transactionCount)
            assertEquals("true", preview.snapshot.settings[SettingsKeys.ADVANCED_STATS_ENABLED])
            assertEquals("false", preview.snapshot.settings[SettingsKeys.GMAIL_ENABLED])

            backupRepo.restoreSnapshot(preview.snapshot, RestoreMode.REPLACE)
            val tx = checkNotNull(TransactionRepositoryImpl(db).getTransaction(TxId("tx-1")))
            assertEquals(25_000L, tx.amountPaise)
            assertEquals("Original Note", tx.note)
        }

    private fun sampleAccount(
        id: String,
        name: String,
        opening: Long,
    ): Account =
        Account(
            id = AccountId(id),
            name = name,
            kind = AccountKind.BANK,
            openingBalancePaise = opening,
            bank = "hdfc",
            accountTail = "1234",
            color = null,
            icon = null,
            sortOrder = 0,
            archived = false,
            createdAt = 1L,
            updatedAt = 1L,
        )

    private fun sampleTx(
        id: String,
        accountId: String,
        amount: Long,
        occurredAt: Long,
        note: String,
    ): Transaction =
        Transaction(
            id = TxId(id),
            accountId = AccountId(accountId),
            kind = TxKind.EXPENSE,
            amountPaise = amount,
            occurredAt = occurredAt,
            transferAccountId = null,
            dedupeKey = null,
            merchantRaw = "DEMO CAFE",
            merchant = "Demo Cafe",
            categoryId = CategoryId("food"),
            categorySource = CategorySource.MANUAL,
            source = Source.MANUAL,
            rawTextHash = null,
            note = note,
            userEdited = false,
            possibleDuplicateOf = null,
            createdAt = occurredAt,
            updatedAt = occurredAt,
        )

    private fun assertInvalidBackup(block: () -> Unit) {
        val caught =
            try {
                block()
                false
            } catch (_: BackupException.InvalidBackup) {
                true
            }
        assertTrue("Expected generic InvalidBackup exception", caught)
    }
}
