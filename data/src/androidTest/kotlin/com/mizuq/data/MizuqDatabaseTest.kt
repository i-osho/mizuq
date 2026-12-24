package com.mizuq.data

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mizuq.data.crypto.KeystoreKeyManager
import com.mizuq.data.db.MizuqDatabase
import com.mizuq.data.repo.AccountMaintenanceRepositoryImpl
import com.mizuq.data.repo.AccountRepositoryImpl
import com.mizuq.data.repo.CategoryRepositoryImpl
import com.mizuq.data.repo.MetaRepositoryImpl
import com.mizuq.data.repo.PendingTransactionRepositoryImpl
import com.mizuq.data.repo.SettingsRepositoryImpl
import com.mizuq.data.repo.TransactionLookupRepositoryImpl
import com.mizuq.data.repo.TransactionRepositoryImpl
import com.mizuq.domain.categorizer.BuiltinCategories
import com.mizuq.domain.model.Account
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.AccountKind
import com.mizuq.domain.model.Category
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.CategoryKind
import com.mizuq.domain.model.CategorySource
import com.mizuq.domain.model.Direction
import com.mizuq.domain.model.ParsedTxn
import com.mizuq.domain.model.Source
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxId
import com.mizuq.domain.model.TxKind
import com.mizuq.domain.repository.IngestResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MizuqDatabaseTest {
    private lateinit var context: Context
    private lateinit var db: MizuqDatabase
    private lateinit var keyManager: KeystoreKeyManager
    private lateinit var accountRepo: AccountRepositoryImpl
    private lateinit var maintenanceRepo: AccountMaintenanceRepositoryImpl
    private lateinit var categoryRepo: CategoryRepositoryImpl
    private lateinit var txRepo: TransactionRepositoryImpl
    private lateinit var lookupRepo: TransactionLookupRepositoryImpl
    private lateinit var pendingRepo: PendingTransactionRepositoryImpl
    private lateinit var settingsRepo: SettingsRepositoryImpl
    private lateinit var metaRepo: MetaRepositoryImpl
    private val dbName = "mizuq_repo_test.db"

    @Before
    fun setUp() =
        runTest {
            context = InstrumentationRegistry.getInstrumentation().targetContext
            context.deleteDatabase(dbName)
            keyManager = KeystoreKeyManager(context, "mizuq_repo_test_key", "mizuq_repo_test_key.bin")
            keyManager.clearWrappedKey()
            val key = keyManager.getOrCreateDatabaseKey()
            db = MizuqDatabase.openEncrypted(context, key, dbName)
            key.fill(0)
            accountRepo = AccountRepositoryImpl(db)
            maintenanceRepo = AccountMaintenanceRepositoryImpl(db)
            categoryRepo = CategoryRepositoryImpl(db)
            txRepo = TransactionRepositoryImpl(db)
            lookupRepo = TransactionLookupRepositoryImpl(db)
            pendingRepo = PendingTransactionRepositoryImpl(db)
            settingsRepo = SettingsRepositoryImpl(db)
            metaRepo = MetaRepositoryImpl(db)
            categoryRepo.upsertCategories(BuiltinCategories.all)
        }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(dbName)
        keyManager.clearWrappedKey()
    }

    @Test
    fun triggersRejectInvalidAmountAndTransferRows() {
        val sqlDb = db.openHelper.writableDatabase
        sqlDb.execSQL(
            "INSERT INTO accounts (id, name, kind, created_at, updated_at) VALUES ('a1', 'Bank', 'bank', 1, 1)",
        )
        assertThrowsSqlite {
            sqlDb.execSQL(
                "INSERT INTO transactions " +
                    "(id, account_id, kind, amount_paise, occurred_at, source, created_at, updated_at) " +
                    "VALUES ('bad1', 'a1', 'expense', -10, 1, 'manual', 1, 1)",
            )
        }
        assertThrowsSqlite {
            sqlDb.execSQL(
                "INSERT INTO transactions " +
                    "(id, account_id, kind, amount_paise, occurred_at, source, created_at, updated_at) " +
                    "VALUES ('bad2', 'a1', 'transfer', 100, 1, 'manual', 1, 1)",
            )
        }
        assertThrowsSqlite {
            sqlDb.execSQL(
                "INSERT INTO transactions " +
                    "(id, account_id, kind, amount_paise, occurred_at, transfer_account_id, " +
                    "source, created_at, updated_at) " +
                    "VALUES ('bad3', 'a1', 'transfer', 100, 1, 'a1', 'manual', 1, 1)",
            )
        }
    }

    @Test
    fun computedBalancesReflectIncomeExpenseAndTransfers() =
        runTest {
            val a1 = sampleAccount("a1", "HDFC", "hdfc", "1234", opening = 100_000L)
            val a2 = sampleAccount("a2", "Cash", null, null, opening = 20_000L)
            accountRepo.upsertAccount(a1)
            accountRepo.upsertAccount(a2)

            txRepo.insertManual(manualTx("t1", "a1", TxKind.INCOME, 50_000L, 1_000L))
            txRepo.insertManual(manualTx("t2", "a1", TxKind.EXPENSE, 15_000L, 2_000L))
            txRepo.insertManual(manualTx("t3", "a1", TxKind.TRANSFER, 25_000L, 3_000L, transferTo = "a2"))

            val balances = accountRepo.computeBalances().associateBy { it.account.id.value }
            assertEquals(110_000L, balances.getValue("a1").balancePaise)
            assertEquals(45_000L, balances.getValue("a2").balancePaise)
        }

    @Test
    fun dedupeMergesRefSkipsSuppressedFlagsManualAndHandlesPendingInbox() =
        runTest {
            val acc = sampleAccount("a1", "HDFC", "hdfc", "1234", opening = 0L)
            accountRepo.upsertAccount(acc)

            val sms1 =
                ParsedTxn(
                    direction = Direction.DEBIT,
                    amountPaise = 25_000L,
                    occurredAt = 10_000L,
                    bank = "hdfc",
                    accountTail = "1234",
                    merchantRaw = "DEMO CAFE",
                    reference = "400100000001",
                    balancePaise = null,
                    rawTextHash = "hash-sms-1",
                    source = Source.SMS,
                )
            val r1 = txRepo.ingestParsed(sms1, null, null, nowEpochMillis = 10_000L)
            assertTrue(r1 is IngestResult.Inserted)

            // Exact hash re-scan is skipped.
            val dupHash = txRepo.ingestParsed(sms1, "Demo Cafe", CategoryId("food"), nowEpochMillis = 10_100L)
            assertTrue(dupHash is IngestResult.DuplicateSkipped)

            // Same reference from email enriches empty merchant/category without overwriting merchantRaw.
            val emailMatch = sms1.copy(rawTextHash = "hash-email-1", merchantRaw = "FULLER NAME", source = Source.EMAIL)
            val r2 = txRepo.ingestParsed(emailMatch, "Demo Cafe", CategoryId("food"), nowEpochMillis = 10_200L)
            val merged = (r2 as IngestResult.Merged).transaction
            assertEquals("DEMO CAFE", merged.merchantRaw)
            assertEquals("Demo Cafe", merged.merchant)
            assertEquals(CategoryId("food"), merged.categoryId)

            // Delete with suppressRescan -> re-scan does not resurrect.
            assertNotNull(txRepo.deleteTransaction(merged.id, suppressRescan = true, nowEpochMillis = 10_300L))
            val suppressedRes = txRepo.ingestParsed(sms1, "Demo Cafe", CategoryId("food"), nowEpochMillis = 10_400L)
            assertTrue(suppressedRes is IngestResult.SuppressedSkipped)

            // Manual entry + resembling automatic entry -> flagged possibleDuplicateOf, never merged silently.
            txRepo.insertManual(manualTx("m1", "a1", TxKind.EXPENSE, 50_000L, 100_000L))
            val autoNearManual =
                sms1.copy(
                    amountPaise = 50_000L,
                    occurredAt = 130_000L,
                    reference = "400100000002",
                    rawTextHash = "hash-near",
                )
            val flagged = txRepo.ingestParsed(autoNearManual, "Demo", null, nowEpochMillis = 130_000L)
            assertTrue(flagged is IngestResult.FlaggedPossibleDuplicate)
            val flaggedTx = (flagged as IngestResult.FlaggedPossibleDuplicate).transaction
            assertEquals(TxId("m1"), flaggedTx.possibleDuplicateOf)
            txRepo.keepBothPossibleDuplicate(flaggedTx.id, nowEpochMillis = 131_000L)
            assertNull(txRepo.getTransaction(flaggedTx.id)?.possibleDuplicateOf)

            // Unknown bank/tail goes to pending inbox; duplicate pending skipped; link saves bank/tail mapping.
            val unknown =
                sms1.copy(
                    bank = "sbi",
                    accountTail = "5678",
                    reference = "400200000001",
                    rawTextHash = "hash-pend",
                )
            val pendRes = txRepo.ingestParsed(unknown, null, null, nowEpochMillis = 200_000L)
            assertTrue(pendRes is IngestResult.QueuedPending)
            val pendingId = (pendRes as IngestResult.QueuedPending).pending.id
            val dupPending = txRepo.ingestParsed(unknown, null, null, nowEpochMillis = 200_100L)
            assertTrue(dupPending is IngestResult.DuplicateSkipped)

            val sbiAcc = sampleAccount("a2", "SBI", null, null, opening = 0L)
            accountRepo.upsertAccount(sbiAcc)
            val linked =
                pendingRepo.linkToAccount(
                    pendingId = pendingId,
                    accountId = sbiAcc.id,
                    normalizedMerchant = "Demo Shop",
                    categoryId = CategoryId("shopping"),
                    alwaysLinkBankTail = true,
                    nowEpochMillis = 201_000L,
                )
            assertTrue(linked is IngestResult.Inserted)
            assertEquals("sbi", accountRepo.getAccount(sbiAcc.id)?.bank)
            assertEquals("5678", accountRepo.getAccount(sbiAcc.id)?.accountTail)
            assertTrue(pendingRepo.observePending().first().isEmpty())

            // Override applies to all matching merchants.
            txRepo.applyCategoryOverrideToMerchant(
                merchant = "Demo Shop",
                categoryId = CategoryId("groceries"),
                nowEpochMillis = 202_000L,
            )
            val updated = txRepo.getTransaction((linked as IngestResult.Inserted).transaction.id)
            assertEquals(CategoryId("groceries"), updated?.categoryId)
            assertEquals(CategorySource.USER_OVERRIDE, updated?.categorySource)
            assertFalse(updated?.userEdited == false)
        }

    @Test
    fun undoRestoreUnsuppressesKeysAndReactiveBalancesAndLookupsWork() =
        runTest {
            val a1 = sampleAccount("a1", "HDFC", "hdfc", "1234", opening = 50_000L)
            accountRepo.upsertAccount(a1)

            val sms =
                ParsedTxn(
                    direction = Direction.DEBIT,
                    amountPaise = 12_000L,
                    occurredAt = 50_000L,
                    bank = "hdfc",
                    accountTail = "1234",
                    merchantRaw = "DEMO BOOKSTORE",
                    reference = "500100000001",
                    balancePaise = null,
                    rawTextHash = "hash-undo-1",
                    source = Source.SMS,
                )
            val inserted =
                (
                    txRepo.ingestParsed(sms, "Demo Bookstore", CategoryId("education"), nowEpochMillis = 50_000L)
                        as IngestResult.Inserted
                ).transaction

            // observeBalances reflects inserted transaction.
            val afterInsert = accountRepo.observeBalances().first().single { it.account.id == a1.id }
            assertEquals(38_000L, afterInsert.balancePaise)

            // Lookup helpers return merchant and recent category.
            assertEquals(listOf("Demo Bookstore"), lookupRepo.getDistinctMerchants())
            assertEquals(listOf(CategoryId("education")), lookupRepo.getRecentCategoryIds(TxKind.EXPENSE))

            // Delete with suppress, verify suppressed, then Undo restore unsuppresses it.
            val deleted = checkNotNull(txRepo.deleteTransaction(inserted.id, suppressRescan = true, 51_000L))
            val whileDeleted =
                txRepo.ingestParsed(
                    sms,
                    "Demo Bookstore",
                    CategoryId("education"),
                    nowEpochMillis = 52_000L,
                )
            assertTrue(whileDeleted is IngestResult.SuppressedSkipped)

            txRepo.restoreDeletedTransaction(deleted, unsuppressAutoKeys = true)
            assertNotNull(txRepo.getTransaction(deleted.id))
            val afterUndo =
                txRepo.ingestParsed(
                    sms,
                    "Demo Bookstore",
                    CategoryId("education"),
                    nowEpochMillis = 53_000L,
                )
            assertTrue(afterUndo is IngestResult.DuplicateSkipped)

            // Possible-duplicate merge enriches manual entry and clears auto row.
            val manual = manualTx("man-1", "a1", TxKind.EXPENSE, 20_000L, 90_000L)
            txRepo.insertManual(manual)
            val nearSms =
                sms.copy(
                    amountPaise = 20_000L,
                    occurredAt = 95_000L,
                    reference = "500100000002",
                    rawTextHash = "hash-m-2",
                )
            val flagged =
                (
                    txRepo.ingestParsed(
                        nearSms,
                        "Cafe",
                        null,
                        nowEpochMillis = 95_000L,
                    ) as IngestResult.FlaggedPossibleDuplicate
                ).transaction
            assertEquals(1, lookupRepo.observePossibleDuplicates().first().size)
            assertEquals(1, lookupRepo.getTransactionsByIds(listOf(manual.id)).size)

            txRepo.mergePossibleDuplicateIntoManual(flagged.id, nowEpochMillis = 96_000L)
            assertNull(txRepo.getTransaction(flagged.id))
            assertEquals("500100000002", txRepo.getTransaction(manual.id)?.dedupeKey)

            // Custom category upsert and archive toggle.
            val customCat =
                com.mizuq.domain.model.Category(
                    id = CategoryId("pets"),
                    name = "Pets",
                    kind = com.mizuq.domain.model.CategoryKind.EXPENSE,
                    icon = null,
                    color = "#81C784",
                    builtin = false,
                    archived = false,
                )
            categoryRepo.upsertCategory(customCat)
            assertEquals("Pets", categoryRepo.getCategory(CategoryId("pets"))?.name)
            categoryRepo.setArchived(CategoryId("pets"), archived = true)
            assertTrue(categoryRepo.getCategory(CategoryId("pets"))?.archived == true)
        }

    @Test
    fun deleteAccountCascadesTransfersAndWipeAllClearsMetaAndSettings() =
        runTest {
            val a1 = sampleAccount("a1", "HDFC", "hdfc", "1234", opening = 10_000L)
            val a2 = sampleAccount("a2", "Cash", null, null, opening = 5_000L)
            accountRepo.upsertAccount(a1)
            accountRepo.upsertAccount(a2)
            txRepo.insertManual(manualTx("t1", "a1", TxKind.INCOME, 20_000L, 1_000L))
            txRepo.insertManual(manualTx("t2", "a1", TxKind.TRANSFER, 5_000L, 2_000L, transferTo = "a2"))
            settingsRepo.setString("theme_mode", "paper")
            metaRepo.setValue("first_launch_at", "12345")

            assertEquals(2L, maintenanceRepo.countTransactionsForAccount(a1.id))
            assertEquals(1L, maintenanceRepo.countTransactionsForAccount(a2.id))

            maintenanceRepo.deleteAccountAndTransactions(a2.id)
            assertNull(accountRepo.getAccount(a2.id))
            assertEquals(1L, maintenanceRepo.countTransactionsForAccount(a1.id))
            assertNotNull(txRepo.getTransaction(TxId("t1")))
            assertNull(txRepo.getTransaction(TxId("t2")))

            maintenanceRepo.wipeAllData()
            assertTrue(accountRepo.observeAccounts(includeArchived = true).first().isEmpty())
            assertTrue(categoryRepo.observeCategories(includeArchived = true).first().isEmpty())
            assertTrue(settingsRepo.getAllSettings().isEmpty())
            assertNull(metaRepo.getValue("first_launch_at"))
        }

    @Test
    fun migration1To2PreservesRowsAndCreatesCoveringStatsIndex() {
        val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), MizuqDatabase::class.java)
        val migDbName = "mizuq_mig_1_2_test.db"
        context.deleteDatabase(migDbName)
        helper.createDatabase(migDbName, 1).apply {
            execSQL(
                "INSERT INTO accounts (id, name, kind, created_at, updated_at) VALUES ('a1', 'Bank', 'bank', 1, 1)",
            )
            execSQL(
                "INSERT INTO transactions " +
                    "(id, account_id, kind, amount_paise, occurred_at, source, created_at, updated_at) " +
                    "VALUES ('t1', 'a1', 'expense', 5000, 1000, 'manual', 1000, 1000)",
            )
            close()
        }
        val migrated = helper.runMigrationsAndValidate(migDbName, 2, true, MizuqDatabase.MIGRATION_1_2)
        migrated.query("SELECT amount_paise FROM transactions WHERE id = 't1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(5000L, cursor.getLong(0))
        }
        migrated.query("PRAGMA index_list('transactions')").use { cursor ->
            val names = mutableSetOf<String>()
            while (cursor.moveToNext()) {
                names += cursor.getString(1)
            }
            assertTrue("Expected idx_tx_stats_cover after v1->v2 migration", "idx_tx_stats_cover" in names)
        }
        migrated.close()
        context.deleteDatabase(migDbName)
    }

    @Test
    fun migration2To3PreservesAccountsAndAddsCreditCardColumns() {
        val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), MizuqDatabase::class.java)
        val migDbName = "mizuq_mig_2_3_test.db"
        context.deleteDatabase(migDbName)
        helper.createDatabase(migDbName, 2).apply {
            execSQL(
                "INSERT INTO accounts (id, name, kind, created_at, updated_at) VALUES ('a1', 'Bank', 'bank', 1, 1)",
            )
            close()
        }
        val migrated = helper.runMigrationsAndValidate(migDbName, 3, true, MizuqDatabase.MIGRATION_2_3)
        migrated.query("SELECT id, repayment_reminder_enabled FROM accounts WHERE id = 'a1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("a1", cursor.getString(0))
            assertEquals(0, cursor.getInt(1))
        }
        migrated.close()
        context.deleteDatabase(migDbName)
    }

    @Test
    fun autoRoutingPrefersCreditCardAndSingleBankFallbackWhenTailMissing() =
        runTest {
            val bank = sampleAccount("b1", "HDFC Bank", "hdfc", "1111", opening = 0L)
            val cc =
                sampleAccount("c1", "HDFC CC", "hdfc", "2222", opening = 0L).copy(
                    kind = AccountKind.CREDIT_CARD,
                    billingCycleStartDay = 21,
                    dueDaysAfterCycleEnd = 15,
                    repaymentReminderEnabled = true,
                    repaymentReminderDaysBefore = 5,
                )
            val singleSlice = sampleAccount("s1", "slice", "slice", null, opening = 0L)
            accountRepo.upsertAccount(bank)
            accountRepo.upsertAccount(cc)
            accountRepo.upsertAccount(singleSlice)

            val ccSms =
                ParsedTxn(
                    direction = Direction.DEBIT,
                    amountPaise = 10_000L,
                    occurredAt = 50_000L,
                    bank = "hdfc",
                    accountTail = null,
                    merchantRaw = "DEMO CAFE",
                    reference = "600100000001",
                    balancePaise = null,
                    rawTextHash = "hash-cc-auto",
                    source = Source.SMS,
                    isCreditCard = true,
                )
            val ccRes = txRepo.ingestParsed(ccSms, "Demo Cafe", null, nowEpochMillis = 50_000L)
            assertEquals(cc.id, (ccRes as IngestResult.Inserted).transaction.accountId)

            val sliceSms =
                ccSms.copy(
                    bank = "slice",
                    accountTail = "9999",
                    reference = "600100000002",
                    rawTextHash = "hash-slice-single",
                    isCreditCard = false,
                )
            val sliceRes = txRepo.ingestParsed(sliceSms, "Demo Cafe", null, nowEpochMillis = 51_000L)
            assertEquals(singleSlice.id, (sliceRes as IngestResult.Inserted).transaction.accountId)
        }

    @Test
    fun updatingAccountAndCategoryWithTransactionsPreservesForeignKeys() =
        runTest {
            val acc = sampleAccount("fk1", "Slice", "slice", null, opening = 0L)
            accountRepo.upsertAccount(acc)
            val cat =
                Category(
                    id = CategoryId("cat_fk"),
                    name = "Food",
                    kind = CategoryKind.EXPENSE,
                    icon = null,
                    color = null,
                    builtin = false,
                    archived = false,
                )
            categoryRepo.upsertCategories(listOf(cat))
            val tx = manualTx("fk-tx1", "fk1", TxKind.EXPENSE, 5_000L, 10_000L).copy(categoryId = cat.id)
            txRepo.insertManual(tx)

            val updated =
                acc.copy(
                    kind = AccountKind.CREDIT_CARD,
                    accountTail = "0879",
                    billingCycleStartDay = 21,
                    dueDaysAfterCycleEnd = 15,
                    repaymentReminderEnabled = true,
                    repaymentReminderDaysBefore = 3,
                    updatedAt = 20_000L,
                )
            accountRepo.upsertAccount(updated)
            categoryRepo.upsertCategories(listOf(cat.copy(name = "Dining")))

            val reloaded = accountRepo.getAccount(acc.id)
            assertEquals(AccountKind.CREDIT_CARD, reloaded?.kind)
            assertEquals("0879", reloaded?.accountTail)
            assertEquals(21, reloaded?.billingCycleStartDay)
            assertEquals(1, maintenanceRepo.countTransactionsForAccount(acc.id))
        }

    private fun sampleAccount(
        id: String,
        name: String,
        bank: String?,
        tail: String?,
        opening: Long,
    ): Account =
        Account(
            id = AccountId(id),
            name = name,
            kind = AccountKind.BANK,
            openingBalancePaise = opening,
            bank = bank,
            accountTail = tail,
            color = null,
            icon = null,
            sortOrder = 0,
            archived = false,
            createdAt = 1L,
            updatedAt = 1L,
        )

    private fun manualTx(
        id: String,
        accountId: String,
        kind: TxKind,
        amount: Long,
        occurredAt: Long,
        transferTo: String? = null,
    ): Transaction =
        Transaction(
            id = TxId(id),
            accountId = AccountId(accountId),
            kind = kind,
            amountPaise = amount,
            occurredAt = occurredAt,
            transferAccountId = transferTo?.let(::AccountId),
            dedupeKey = null,
            merchantRaw = null,
            merchant = null,
            categoryId = null,
            categorySource = CategorySource.MANUAL,
            source = Source.MANUAL,
            rawTextHash = null,
            note = null,
            userEdited = false,
            possibleDuplicateOf = null,
            createdAt = occurredAt,
            updatedAt = occurredAt,
        )

    private fun assertThrowsSqlite(block: () -> Unit) {
        val threw =
            try {
                block()
                false
            } catch (_: SQLiteException) {
                true
            } catch (_: RuntimeException) {
                true
            }
        assertTrue("Expected SQLite constraint trigger to reject invalid row", threw)
    }
}
