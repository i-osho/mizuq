/*
 * Statistics query, aggregate row, and structured result types (Basic and Advanced tiers).
 * All money fields use Long paise; ratios and percentages use Double. No generated prose lives here.
 */
package com.mizuq.domain.stats

import com.mizuq.domain.model.AccountBalance
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.TxId
import com.mizuq.domain.model.TxKind
import com.mizuq.domain.recurring.RecurringSubscription
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Error returned by advanced statistics use cases when `advanced_stats_enabled` is false. */
public class FeatureDisabledException(
    public val featureKey: String,
) : IllegalStateException("Feature '$featureKey' is disabled.")

/**
 * Half-open local-date range `[startInclusive, endExclusive)`.
 */
public data class DateRange(
    public val startInclusive: LocalDate,
    public val endExclusive: LocalDate,
) {
    init {
        require(endExclusive.isAfter(startInclusive)) {
            "endExclusive ($endExclusive) must be after startInclusive ($startInclusive)."
        }
    }

    /** Total calendar days spanned by this range. */
    public val totalDays: Long
        get() = ChronoUnit.DAYS.between(startInclusive, endExclusive)

    /** Inclusive UTC epoch millisecond start boundary in [zone]. */
    public fun startEpochMillis(zone: ZoneId): Long = startInclusive.atStartOfDay(zone).toInstant().toEpochMilli()

    /** Exclusive UTC epoch millisecond end boundary in [zone]. */
    public fun endEpochMillis(zone: ZoneId): Long = endExclusive.atStartOfDay(zone).toInstant().toEpochMilli()

    /**
     * Effective day count for daily averages: when [today] falls inside this range, counts
     * elapsed days through [today] inclusive (at least 1).
     */
    public fun elapsedDays(today: LocalDate): Long =
        when {
            !today.isBefore(endExclusive) -> totalDays
            today.isBefore(startInclusive) -> totalDays
            else -> ChronoUnit.DAYS.between(startInclusive, today.plusDays(1))
        }

    public companion object {
        /** Current calendar month preset for [today]. */
        public fun thisMonth(today: LocalDate): DateRange {
            val ym = YearMonth.from(today)
            return DateRange(ym.atDay(1), ym.plusMonths(1).atDay(1))
        }

        /** Previous calendar month preset for [today]. */
        public fun lastMonth(today: LocalDate): DateRange {
            val ym = YearMonth.from(today).minusMonths(1)
            return DateRange(ym.atDay(1), ym.plusMonths(1).atDay(1))
        }

        /** Trailing [months] full-plus-current months ending after the current month. */
        public fun lastMonths(
            today: LocalDate,
            months: Long,
        ): DateRange {
            require(months >= 1L) { "months must be >= 1." }
            val current = YearMonth.from(today)
            val start = current.minusMonths(months - 1L).atDay(1)
            return DateRange(start, current.plusMonths(1).atDay(1))
        }

        /** Full current calendar year preset. */
        public fun thisYear(today: LocalDate): DateRange =
            DateRange(LocalDate.of(today.year, 1, 1), LocalDate.of(today.year + 1, 1, 1))

        /** Wide range preset for all-time analytics. */
        public fun allTime(today: LocalDate): DateRange = DateRange(LocalDate.of(1970, 1, 1), today.plusDays(1))
    }
}

/** Query specification for all Basic and Advanced statistics. */
public data class StatsQuery(
    public val range: DateRange,
    public val accountIds: Set<AccountId>?,
    public val zone: ZoneId,
    public val today: LocalDate,
)

/** Comparison mode for month-over-month deltas. */
public enum class MomMode {
    FULL_MONTH,
    MONTH_TO_DATE,
}

// --- Small SQL aggregate rows returned by Room DAOs ---

/** Sum and count grouped by [TxKind] (transfers excluded by DAO query). */
public data class KindTotalRow(
    public val kind: TxKind,
    public val totalPaise: Long,
    public val count: Long,
)

/** Sum and count grouped by category and kind. */
public data class CategoryTotalRow(
    public val categoryId: CategoryId?,
    public val categoryName: String,
    public val kind: TxKind,
    public val totalPaise: Long,
    public val count: Long,
)

/** Expense sum and visit count grouped by normalized merchant. */
public data class MerchantAggregateRow(
    public val merchant: String,
    public val totalPaise: Long,
    public val count: Long,
)

/** Single extreme transaction projection. */
public data class ExtremeTxnRow(
    public val id: TxId,
    public val amountPaise: Long,
    public val occurredAt: Long,
    public val merchant: String?,
)

/** Monthly income and expense aggregate bucket (`YYYY-MM` in query zone). */
public data class MonthlyTotalRow(
    public val yearMonth: YearMonth,
    public val incomePaise: Long,
    public val expensePaise: Long,
)

/** Total expense grouped by account for spending-share breakdown. */
public data class AccountSpendRow(
    public val accountId: AccountId,
    public val expensePaise: Long,
)

/** Calendar day expense total used for weekday, day-of-month, and no-spend streak stats. */
public data class DailyExpenseRow(
    public val date: LocalDate,
    public val totalPaise: Long,
)

/** Hourly expense total (excluding CSV imports without real timestamps). */
public data class HourExpenseRow(
    public val hour: Int,
    public val totalPaise: Long,
)

// --- Basic tier outputs ---

/** Overview metrics available from first launch (Basic tier). */
public data class BasicOverview(
    public val totalIncomePaise: Long,
    public val totalExpensePaise: Long,
    public val netPaise: Long,
    public val txnCount: Long,
    public val dailyAvgExpensePaise: Long,
    public val daysInRange: Long,
)

/** Single row in a category breakdown. [momChangePct] is populated only in Advanced stats. */
public data class CategoryBreakdownItem(
    public val categoryId: CategoryId?,
    public val categoryName: String,
    public val amountPaise: Long,
    public val sharePct: Double,
    public val txnCount: Long,
    public val momChangePct: Double? = null,
)

/** Spending share entry for a single account. */
public data class AccountSpendingItem(
    public val accountBalance: AccountBalance,
    public val rangeExpensePaise: Long,
    public val spendSharePct: Double,
)

/** Account balances and net worth summary (Basic tier). */
public data class AccountsSummary(
    public val accounts: List<AccountSpendingItem>,
    public val totalNetWorthPaise: Long,
)

/** Complete Basic-tier statistics payload. */
public data class BasicStats(
    public val overview: BasicOverview,
    public val expenseByCategory: List<CategoryBreakdownItem>,
    public val incomeByCategory: List<CategoryBreakdownItem>,
    public val accounts: AccountsSummary,
)

// --- Advanced tier outputs (opt-in via `advanced_stats_enabled`) ---

/** Month-over-month delta block. Percentages are `null` when previous period is 0. */
public data class MomComparison(
    public val mode: MomMode,
    public val previousRange: DateRange,
    public val incomeChangePct: Double?,
    public val expenseChangePct: Double?,
    public val expenseCategoryChangePct: Map<CategoryId?, Double?>,
    public val incomeCategoryChangePct: Map<CategoryId?, Double?>,
)

/** Merchant leaderboard entry. */
public data class TopMerchantItem(
    public val merchant: String,
    public val totalPaise: Long,
    public val txnCount: Long,
    public val avgSpendPerVisitPaise: Long,
)

/** Top-places summary (Advanced tier). */
public data class TopPlacesStats(
    public val byCount: List<TopMerchantItem>,
    public val byAmount: List<TopMerchantItem>,
    public val mostVisited: TopMerchantItem?,
)

/** Extremes and averages block (Advanced tier). */
public data class ExtremesAndAverages(
    public val biggestExpense: ExtremeTxnRow?,
    public val biggestIncome: ExtremeTxnRow?,
    public val averageExpensePaise: Long,
    public val medianExpensePaise: Long?,
)

/** Spend totals and average per occurrence for a single day of week. */
public data class WeekdaySpendItem(
    public val dayOfWeek: DayOfWeek,
    public val totalPaise: Long,
    public val occurrenceCount: Long,
    public val avgPerOccurrencePaise: Long,
)

/** Time pattern breakdown (Advanced tier). */
public data class TimePatternStats(
    public val byWeekday: List<WeekdaySpendItem>,
    public val byDayOfMonth: Map<Int, Long>,
    public val byHour: Map<Int, Long>,
    public val noSpendDays: Long,
    public val longestNoSpendStreak: Long,
)

/** Single point in a monthly trend series (up to 12 months). */
public data class MonthlyTrendPoint(
    public val yearMonth: YearMonth,
    public val incomePaise: Long,
    public val expensePaise: Long,
    public val netPaise: Long,
)

/** Recurring subscriptions block (Advanced tier). */
public data class RecurringStats(
    public val subscriptions: List<RecurringSubscription>,
    public val estimatedMonthlyCommitmentPaise: Long,
)

/** Complete Advanced-tier statistics payload. */
public data class AdvancedStats(
    public val savingsRate: Double?,
    public val momComparison: MomComparison,
    public val expenseByCategoryWithMom: List<CategoryBreakdownItem>,
    public val incomeByCategoryWithMom: List<CategoryBreakdownItem>,
    public val topPlaces: TopPlacesStats,
    public val extremes: ExtremesAndAverages,
    public val timePatterns: TimePatternStats,
    public val monthlyTrend: List<MonthlyTrendPoint>,
    public val recurring: RecurringStats,
)
