package com.mizuq.domain.stats

import com.mizuq.domain.model.Account
import com.mizuq.domain.model.AccountBalance
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.AccountKind
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.SettingsKeys
import com.mizuq.domain.model.TxKind
import com.mizuq.domain.recurring.RecurringCandidate
import com.mizuq.domain.repository.AccountRepository
import com.mizuq.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class StatsCalculatorAndGatingTest {
    private val ist = ZoneId.of("Asia/Kolkata")

    @Test
    fun `basic overview ignores transfers and uses elapsed days for current month`() {
        val today = LocalDate.of(2026, 12, 10)
        val range = DateRange.thisMonth(today)
        val overview =
            StatsCalculator.computeBasicOverview(
                kindTotals =
                    listOf(
                        KindTotalRow(TxKind.INCOME, 100_000L, 2L),
                        KindTotalRow(TxKind.EXPENSE, 40_000L, 4L),
                        KindTotalRow(TxKind.TRANSFER, 999_999L, 3L),
                    ),
                range = range,
                today = today,
            )
        assertEquals(100_000L, overview.totalIncomePaise)
        assertEquals(40_000L, overview.totalExpensePaise)
        assertEquals(60_000L, overview.netPaise)
        assertEquals(6L, overview.txnCount)
        assertEquals(10L, overview.daysInRange)
        assertEquals(4_000L, overview.dailyAvgExpensePaise)
    }

    @Test
    fun `savingsRate and changePct handle zero denominator cleanly`() {
        assertNull(StatsCalculator.computeSavingsRate(0L, 10_000L))
        assertEquals(0.4, StatsCalculator.computeSavingsRate(100_000L, 60_000L)!!, 1e-9)
        assertNull(StatsCalculator.computeChangePct(50_000L, 0L))
        assertEquals(25.0, StatsCalculator.computeChangePct(125_000L, 100_000L)!!, 1e-9)
    }

    @Test
    fun `resolveMomPeriod clamps shorter previous month in MONTH_TO_DATE mode`() {
        val march31 = LocalDate.of(2026, 3, 31)
        val (mode, prevRange) = StatsCalculator.resolveMomPeriod(DateRange.thisMonth(march31), march31)
        assertEquals(MomMode.MONTH_TO_DATE, mode)
        assertEquals(DateRange(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 3, 1)), prevRange)

        val finishedMonth = DateRange.lastMonth(march31)
        val (mode2, prevRange2) = StatsCalculator.resolveMomPeriod(finishedMonth, march31)
        assertEquals(MomMode.FULL_MONTH, mode2)
        assertEquals(DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1)), prevRange2)
    }

    @Test
    fun `top places breaks ties by higher total amount and excludes blanks`() {
        val top =
            StatsCalculator.computeTopPlaces(
                listOf(
                    MerchantAggregateRow(" ", 999_999L, 99L),
                    MerchantAggregateRow("Cafe A", 50_000L, 5L),
                    MerchantAggregateRow("Cafe B", 80_000L, 5L),
                    MerchantAggregateRow("Rent", 200_000L, 1L),
                ),
            )
        assertEquals("Cafe B", top.mostVisited?.merchant)
        assertEquals(16_000L, top.mostVisited?.avgSpendPerVisitPaise)
        assertEquals("Rent", top.byAmount.first().merchant)
    }

    @Test
    fun `time patterns compute weekday averages no-spend days and longest streak`() {
        val range = DateRange(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8))
        val patterns =
            StatsCalculator.computeTimePatterns(
                dailyExpenses =
                    listOf(
                        DailyExpenseRow(LocalDate.of(2026, 12, 1), 10_000L), // Tue
                        DailyExpenseRow(LocalDate.of(2026, 12, 5), 5_000L), // Sat
                    ),
                hourExpenses = listOf(HourExpenseRow(9, 10_000L), HourExpenseRow(20, 5_000L)),
                range = range,
                today = LocalDate.of(2026, 12, 10),
            )
        assertEquals(5L, patterns.noSpendDays)
        assertEquals(3L, patterns.longestNoSpendStreak) // Dec 2, 3, 4
        val tue = patterns.byWeekday.first { it.dayOfWeek == DayOfWeek.TUESDAY }
        assertEquals(1L, tue.occurrenceCount)
        assertEquals(10_000L, tue.avgPerOccurrencePaise)
        assertEquals(mapOf(9 to 10_000L, 20 to 5_000L), patterns.byHour)
    }

    @Test
    fun `median helper and trend cap work cleanly`() {
        assertNull(StatsCalculator.computeMedianFromMiddleValues(emptyList()))
        assertEquals(500L, StatsCalculator.computeMedianFromMiddleValues(listOf(500L)))
        assertEquals(750L, StatsCalculator.computeMedianFromMiddleValues(listOf(500L, 1000L)))

        val rows =
            (1..15).map { idx ->
                MonthlyTotalRow(YearMonth.of(2025, 1).plusMonths(idx.toLong() - 1L), 1000L, 400L)
            }
        val trend = StatsCalculator.computeMonthlyTrend(rows)
        assertEquals(12, trend.size)
        assertEquals(600L, trend.last().netPaise)
    }

    @Test
    fun `advanced stats use case fails with FeatureDisabledException without invoking stats queries`() =
        runTest {
            val settings = FakeSettingsRepository(mutableMapOf(SettingsKeys.ADVANCED_STATS_ENABLED to "false"))
            val statsRepo = CountingStatsRepository()
            val accountRepo = FakeAccountRepository()
            val basicUseCase = GetBasicStatsUseCase(statsRepo, accountRepo)
            val advancedUseCase = GetAdvancedStatsUseCase(settings, statsRepo)
            val today = LocalDate.of(2026, 12, 15)
            val query = StatsQuery(DateRange.thisMonth(today), null, ist, today)

            // Basic stats always succeed.
            val basic = basicUseCase(query)
            assertEquals(100_000L, basic.overview.totalIncomePaise)
            val callsAfterBasic = statsRepo.callCount

            // Advanced stats fail cleanly and issue zero extra repository calls while disabled.
            val disabled = advancedUseCase(query)
            assertTrue(disabled.isFailure)
            assertInstanceOf(FeatureDisabledException::class.java, disabled.exceptionOrNull())
            assertEquals(callsAfterBasic, statsRepo.callCount)

            // After opt-in, advanced stats run and succeed.
            settings.setBoolean(SettingsKeys.ADVANCED_STATS_ENABLED, true)
            val enabled = advancedUseCase(query)
            assertTrue(enabled.isSuccess)
            assertTrue(statsRepo.callCount > callsAfterBasic)
        }

    private class FakeSettingsRepository(
        private val map: MutableMap<String, String>,
    ) : SettingsRepository {
        private val flow = MutableStateFlow(map.toMap())

        override fun observeBoolean(
            key: String,
            defaultValue: Boolean,
        ): Flow<Boolean> = flow.map { it[key]?.toBooleanStrictOrNull() ?: defaultValue }

        override suspend fun getBoolean(
            key: String,
            defaultValue: Boolean,
        ): Boolean = map[key]?.toBooleanStrictOrNull() ?: defaultValue

        override suspend fun setBoolean(
            key: String,
            value: Boolean,
        ) {
            map[key] = value.toString()
            flow.value = map.toMap()
        }

        override fun observeString(key: String): Flow<String?> = flow.map { it[key] }

        override suspend fun getString(key: String): String? = map[key]

        override suspend fun setString(
            key: String,
            value: String,
        ) {
            map[key] = value
            flow.value = map.toMap()
        }

        override suspend fun getAllSettings(): Map<String, String> = map.toMap()
    }

    private class FakeAccountRepository : AccountRepository {
        private val acc =
            Account(
                id = AccountId("a1"),
                name = "Main",
                kind = AccountKind.BANK,
                openingBalancePaise = 50_000L,
                bank = "hdfc",
                accountTail = "1234",
                color = null,
                icon = null,
                sortOrder = 0,
                archived = false,
                createdAt = 0L,
                updatedAt = 0L,
            )

        override fun observeAccounts(includeArchived: Boolean): Flow<List<Account>> = MutableStateFlow(listOf(acc))

        override fun observeBalances(includeArchived: Boolean): Flow<List<AccountBalance>> =
            MutableStateFlow(listOf(AccountBalance.compute(acc, 100_000L, 40_000L, 0L, 0L)))

        override suspend fun getAccount(id: AccountId): Account? = if (id == acc.id) acc else null

        override suspend fun findByBankAndTail(
            bank: String,
            accountTail: String,
        ): Account? = null

        override suspend fun upsertAccount(account: Account) = Unit

        override suspend fun setArchived(
            id: AccountId,
            archived: Boolean,
            updatedAt: Long,
        ) = Unit

        override suspend fun computeBalances(includeArchived: Boolean): List<AccountBalance> =
            listOf(AccountBalance.compute(acc, 100_000L, 40_000L, 0L, 0L))
    }

    private class CountingStatsRepository : StatsRepository {
        var callCount: Int = 0

        override suspend fun getKindTotals(
            range: DateRange,
            accountIds: Set<AccountId>?,
            zone: ZoneId,
        ): List<KindTotalRow> {
            callCount++
            return listOf(KindTotalRow(TxKind.INCOME, 100_000L, 1L), KindTotalRow(TxKind.EXPENSE, 40_000L, 1L))
        }

        override suspend fun getCategoryTotals(
            range: DateRange,
            accountIds: Set<AccountId>?,
            zone: ZoneId,
        ): List<CategoryTotalRow> {
            callCount++
            return listOf(CategoryTotalRow(CategoryId("food"), "Food", TxKind.EXPENSE, 40_000L, 1L))
        }

        override suspend fun getAccountSpend(
            range: DateRange,
            accountIds: Set<AccountId>?,
            zone: ZoneId,
        ): List<AccountSpendRow> {
            callCount++
            return listOf(AccountSpendRow(AccountId("a1"), 40_000L))
        }

        override suspend fun getMerchantAggregates(
            range: DateRange,
            accountIds: Set<AccountId>?,
            zone: ZoneId,
        ): List<MerchantAggregateRow> {
            callCount++
            return emptyList()
        }

        override suspend fun getBiggestExpense(
            range: DateRange,
            accountIds: Set<AccountId>?,
            zone: ZoneId,
        ): ExtremeTxnRow? {
            callCount++
            return null
        }

        override suspend fun getBiggestIncome(
            range: DateRange,
            accountIds: Set<AccountId>?,
            zone: ZoneId,
        ): ExtremeTxnRow? {
            callCount++
            return null
        }

        override suspend fun getExpenseMedianMiddleValues(
            range: DateRange,
            accountIds: Set<AccountId>?,
            zone: ZoneId,
        ): List<Long> {
            callCount++
            return listOf(40_000L)
        }

        override suspend fun getDailyExpenses(
            range: DateRange,
            accountIds: Set<AccountId>?,
            zone: ZoneId,
        ): List<DailyExpenseRow> {
            callCount++
            return emptyList()
        }

        override suspend fun getHourlyExpensesWithRealTimes(
            range: DateRange,
            accountIds: Set<AccountId>?,
            zone: ZoneId,
        ): List<HourExpenseRow> {
            callCount++
            return emptyList()
        }

        override suspend fun getMonthlyTotals(
            range: DateRange,
            accountIds: Set<AccountId>?,
            zone: ZoneId,
        ): List<MonthlyTotalRow> {
            callCount++
            return emptyList()
        }

        override suspend fun getRecurringCandidates(accountIds: Set<AccountId>?): List<RecurringCandidate> {
            callCount++
            return emptyList()
        }
    }
}
