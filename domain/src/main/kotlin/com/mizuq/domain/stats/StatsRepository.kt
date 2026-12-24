/*
 * Repository interface for SQL-backed aggregate statistics queries, implemented by `:data`.
 */
package com.mizuq.domain.stats

import com.mizuq.domain.model.AccountId
import com.mizuq.domain.recurring.RecurringCandidate
import java.time.ZoneId

/**
 * Provides compact SQL `GROUP BY` aggregate rows to keep memory usage bounded even at 50k+ rows.
 */
public interface StatsRepository {
    public suspend fun getKindTotals(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): List<KindTotalRow>

    public suspend fun getCategoryTotals(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): List<CategoryTotalRow>

    public suspend fun getAccountSpend(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): List<AccountSpendRow>

    public suspend fun getMerchantAggregates(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): List<MerchantAggregateRow>

    public suspend fun getBiggestExpense(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): ExtremeTxnRow?

    public suspend fun getBiggestIncome(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): ExtremeTxnRow?

    /** Returns the 1 (odd count) or 2 (even count) middle sorted expense amounts for exact median. */
    public suspend fun getExpenseMedianMiddleValues(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): List<Long>

    public suspend fun getDailyExpenses(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): List<DailyExpenseRow>

    /** Returns hourly expense totals for SMS and manual transactions only (excludes CSV imports). */
    public suspend fun getHourlyExpensesWithRealTimes(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): List<HourExpenseRow>

    public suspend fun getMonthlyTotals(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): List<MonthlyTotalRow>

    public suspend fun getRecurringCandidates(accountIds: Set<AccountId>?): List<RecurringCandidate>
}
