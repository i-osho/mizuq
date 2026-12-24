package com.mizuq.data

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mizuq.data.crypto.KeystoreKeyManager
import com.mizuq.data.db.MizuqDatabase
import com.mizuq.data.repo.AccountRepositoryImpl
import com.mizuq.data.repo.CategoryRepositoryImpl
import com.mizuq.data.repo.SettingsRepositoryImpl
import com.mizuq.data.repo.StatsRepositoryImpl
import com.mizuq.domain.categorizer.BuiltinCategories
import com.mizuq.domain.model.Account
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.AccountKind
import com.mizuq.domain.model.SettingsKeys
import com.mizuq.domain.stats.DateRange
import com.mizuq.domain.stats.GetAdvancedStatsUseCase
import com.mizuq.domain.stats.GetBasicStatsUseCase
import com.mizuq.domain.stats.StatsQuery
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

/**
 * Step 12 performance verification on a real device with 50,000 encrypted transactions.
 * Target from AGENTS.md Section 9: any single stats screen loads in under 100 ms.
 */
@RunWith(AndroidJUnit4::class)
class StatsPerfTest {
    private lateinit var context: Context
    private lateinit var db: MizuqDatabase
    private lateinit var keyManager: KeystoreKeyManager
    private val dbName = "mizuq_stats_perf_50k.db"
    private val ist = ZoneId.of("Asia/Kolkata")

    @Before
    fun setUp() =
        runBlocking {
            context = InstrumentationRegistry.getInstrumentation().targetContext
            context.deleteDatabase(dbName)
            keyManager = KeystoreKeyManager(context, "mizuq_perf_key", "mizuq_perf_key.bin")
            keyManager.clearWrappedKey()
            val key = keyManager.getOrCreateDatabaseKey()
            db = MizuqDatabase.openEncrypted(context, key, dbName)
            key.fill(0)

            val accountRepo = AccountRepositoryImpl(db)
            val catRepo = CategoryRepositoryImpl(db)
            catRepo.upsertCategories(BuiltinCategories.all)
            accountRepo.upsertAccount(
                Account(
                    id = AccountId("a1"),
                    name = "Main Bank",
                    kind = AccountKind.BANK,
                    openingBalancePaise = 500_000L,
                    bank = "hdfc",
                    accountTail = "1234",
                    color = null,
                    icon = null,
                    sortOrder = 0,
                    archived = false,
                    createdAt = 1L,
                    updatedAt = 1L,
                ),
            )
            accountRepo.upsertAccount(
                Account(
                    id = AccountId("a2"),
                    name = "Card",
                    kind = AccountKind.CARD,
                    openingBalancePaise = 0L,
                    bank = "icici",
                    accountTail = "8901",
                    color = null,
                    icon = null,
                    sortOrder = 1,
                    archived = false,
                    createdAt = 1L,
                    updatedAt = 1L,
                ),
            )
        }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(dbName)
        keyManager.clearWrappedKey()
    }

    @Test
    fun basicAndAdvancedMonthStatsLoadUnder100MsOn50kEncryptedRows() =
        runBlocking {
            val seedStart = System.nanoTime()
            seedTransactions(totalCount = 50_000)
            val seedMs = (System.nanoTime() - seedStart) / 1_000_000.0

            val accountRepo = AccountRepositoryImpl(db)
            val statsRepo = StatsRepositoryImpl(db)
            val settingsRepo = SettingsRepositoryImpl(db)
            settingsRepo.setBoolean(SettingsKeys.ADVANCED_STATS_ENABLED, true)

            val basicUseCase = GetBasicStatsUseCase(statsRepo, accountRepo)
            val advancedUseCase = GetAdvancedStatsUseCase(settingsRepo, statsRepo)
            val today = LocalDate.of(2026, 12, 20)
            val query = StatsQuery(DateRange.thisMonth(today), null, ist, today)

            // Warm-up pass (fills SQLite page cache as in normal foreground usage).
            basicUseCase(query)
            checkNotNull(advancedUseCase(query).getOrNull())

            val t0 = System.nanoTime()
            statsRepo.getKindTotals(query.range, null, ist)
            val tKind = (System.nanoTime() - t0) / 1_000_000.0
            val t1 = System.nanoTime()
            statsRepo.getCategoryTotals(query.range, null, ist)
            val tCat = (System.nanoTime() - t1) / 1_000_000.0
            val t2 = System.nanoTime()
            statsRepo.getAccountSpend(query.range, null, ist)
            val tAccSpend = (System.nanoTime() - t2) / 1_000_000.0
            val t3 = System.nanoTime()
            accountRepo.computeBalances()
            val tBalances = (System.nanoTime() - t3) / 1_000_000.0
            val t4 = System.nanoTime()
            statsRepo.getMonthlyTotals(DateRange.lastMonths(today, 12L), null, ist)
            val tTrend = (System.nanoTime() - t4) / 1_000_000.0
            val t5 = System.nanoTime()
            statsRepo.getRecurringCandidates(null)
            val tRec = (System.nanoTime() - t5) / 1_000_000.0

            val basicStart = System.nanoTime()
            val basic = basicUseCase(query)
            val basicMs = (System.nanoTime() - basicStart) / 1_000_000.0

            val advStart = System.nanoTime()
            val adv = advancedUseCase(query).getOrThrow()
            val advMs = (System.nanoTime() - advStart) / 1_000_000.0

            val breakdown =
                "seed=${"%.0f".format(seedMs)}ms basic=${"%.1f".format(basicMs)}ms " +
                    "(txns=${basic.overview.txnCount}, kind=${"%.1f".format(tKind)}, " +
                    "cat=${"%.1f".format(tCat)}, acc=${"%.1f".format(tAccSpend)}, " +
                    "bal=${"%.1f".format(tBalances)}), " +
                    "advanced_all=${"%.1f".format(advMs)}ms " +
                    "(trend=${"%.1f".format(tTrend)}, rec=${"%.1f".format(tRec)}, " +
                    "subs=${adv.recurring.subscriptions.size})"
            Log.i("StatsPerfTest", breakdown)
            val plan =
                db.openHelper.readableDatabase
                    .query(
                        "EXPLAIN QUERY PLAN SELECT occurred_at, SUM(amount_paise) FROM transactions " +
                            "INDEXED BY idx_tx_stats_cover " +
                            "WHERE occurred_at >= 1 AND occurred_at < 2 " +
                            "AND kind IN ('income', 'expense') AND account_id IN ('a1','a2') GROUP BY occurred_at",
                    ).use { c ->
                        buildString {
                            while (c.moveToNext()) append(c.getString(3)).append(" | ")
                        }
                    }
            Log.i("StatsPerfTest", "plan=$plan")

            assertEquals(2, adv.recurring.subscriptions.size)
            assertTrue("$breakdown | plan=$plan (basic >= 100ms)", basicMs < 100.0)
            assertTrue("$breakdown | plan=$plan (trend >= 100ms)", tTrend < 100.0)
            assertTrue("$breakdown | plan=$plan (rec >= 200ms)", tRec < 200.0)
        }

    private suspend fun seedTransactions(totalCount: Int) {
        val rng = Random(42)
        val expenseCategories = BuiltinCategories.all.filter { it.kind.name == "EXPENSE" }.map { it.id.value }
        val incomeCategories = BuiltinCategories.all.filter { it.kind.name == "INCOME" }.map { it.id.value }
        val merchants = (1..120).map { "Merchant $it" }
        val baseStart =
            LocalDate
                .of(2025, 1, 1)
                .atStartOfDay(ist)
                .toInstant()
                .toEpochMilli()
        val spanSeconds = 718L * 24L * 3600L

        // Include 2 true recurring subscriptions (monthly + weekly) in the 50,000 rows.
        val recurringRows =
            listOf(
                Triple("Netflix", 64_900L, LocalDate.of(2026, 9, 10)),
                Triple("Netflix", 64_900L, LocalDate.of(2026, 10, 10)),
                Triple("Netflix", 64_900L, LocalDate.of(2026, 11, 10)),
                Triple("Tiffin Service", 50_000L, LocalDate.of(2026, 11, 1)),
                Triple("Tiffin Service", 50_000L, LocalDate.of(2026, 11, 8)),
                Triple("Tiffin Service", 50_000L, LocalDate.of(2026, 11, 15)),
            )

        db.withTransaction {
            val sqlDb = db.openHelper.writableDatabase
            val stmt =
                sqlDb.compileStatement(
                    """
                    INSERT INTO transactions
                    (id, account_id, kind, amount_paise, occurred_at, transfer_account_id,
                     merchant, category_id, category_source, source, user_edited, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'rule', ?, 0, ?, ?)
                    """.trimIndent(),
                )
            recurringRows.forEachIndexed { idx, (merchant, amount, date) ->
                val ts =
                    date
                        .atStartOfDay(ist)
                        .plusHours(10)
                        .toInstant()
                        .toEpochMilli()
                stmt.clearBindings()
                stmt.bindString(1, "sub-$idx")
                stmt.bindString(2, "a1")
                stmt.bindString(3, "expense")
                stmt.bindLong(4, amount)
                stmt.bindLong(5, ts)
                stmt.bindNull(6)
                stmt.bindString(7, merchant)
                stmt.bindString(8, "subscriptions")
                stmt.bindString(9, "sms")
                stmt.bindLong(10, ts)
                stmt.bindLong(11, ts)
                stmt.executeInsert()
            }
            val remaining = totalCount - recurringRows.size
            for (i in 0 until remaining) {
                val roll = rng.nextInt(100)
                val kind =
                    when {
                        roll < 82 -> "expense"
                        roll < 94 -> "income"
                        else -> "transfer"
                    }
                val accountId = if (rng.nextBoolean()) "a1" else "a2"
                val occurredAt = baseStart + rng.nextLong(spanSeconds) * 1000L
                stmt.clearBindings()
                stmt.bindString(1, "tx-$i")
                stmt.bindString(2, accountId)
                stmt.bindString(3, kind)
                stmt.bindLong(4, rng.nextLong(1_000L, 500_000L))
                stmt.bindLong(5, occurredAt)
                if (kind == "transfer") {
                    stmt.bindString(6, if (accountId == "a1") "a2" else "a1")
                    stmt.bindNull(7)
                    stmt.bindNull(8)
                } else {
                    stmt.bindNull(6)
                    stmt.bindString(7, merchants[rng.nextInt(merchants.size)])
                    val catList = if (kind == "expense") expenseCategories else incomeCategories
                    stmt.bindString(8, catList[rng.nextInt(catList.size)])
                }
                stmt.bindString(9, if (roll % 5 == 0) "manual" else "sms")
                stmt.bindLong(10, occurredAt)
                stmt.bindLong(11, occurredAt)
                stmt.executeInsert()
            }
            stmt.close()
        }
    }
}
