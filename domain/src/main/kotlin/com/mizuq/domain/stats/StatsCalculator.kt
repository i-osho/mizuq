/*
 * Pure statistics calculation and aggregation assembly functions (no Android or DB imports).
 */
package com.mizuq.domain.stats

import com.mizuq.domain.model.AccountBalance
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.TxKind
import com.mizuq.domain.recurring.RecurringCandidate
import com.mizuq.domain.recurring.RecurringDetector
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Pure statistical formulas implementing AGENTS.md Section 9.
 * Transfers are always excluded upstream and defensively ignored here.
 */
public object StatsCalculator {
    private const val MAX_TREND_MONTHS = 12
    private const val DEFAULT_TOP_MERCHANTS = 10

    /** Computes Basic overview totals and elapsed daily average expense. */
    public fun computeBasicOverview(
        kindTotals: List<KindTotalRow>,
        range: DateRange,
        today: LocalDate,
    ): BasicOverview {
        var income = 0L
        var expense = 0L
        var count = 0L
        for (row in kindTotals) {
            when (row.kind) {
                TxKind.INCOME -> {
                    income = Math.addExact(income, row.totalPaise)
                    count = Math.addExact(count, row.count)
                }

                TxKind.EXPENSE -> {
                    expense = Math.addExact(expense, row.totalPaise)
                    count = Math.addExact(count, row.count)
                }

                TxKind.TRANSFER -> {}
            }
        }
        val days = range.elapsedDays(today).coerceAtLeast(1L)
        return BasicOverview(
            totalIncomePaise = income,
            totalExpensePaise = expense,
            netPaise = Math.subtractExact(income, expense),
            txnCount = count,
            dailyAvgExpensePaise = expense / days,
            daysInRange = days,
        )
    }

    /** Computes `savingsRate = net / income` when `income > 0`, else `null`. */
    public fun computeSavingsRate(
        incomePaise: Long,
        expensePaise: Long,
    ): Double? =
        if (incomePaise > 0L) {
            (incomePaise - expensePaise).toDouble() / incomePaise.toDouble()
        } else {
            null
        }

    /** Computes percentage change `(current - previous) / previous * 100.0`, or `null` when previous == 0. */
    public fun computeChangePct(
        currentPaise: Long,
        previousPaise: Long,
    ): Double? =
        if (previousPaise > 0L) {
            ((currentPaise - previousPaise).toDouble() / previousPaise.toDouble()) * 100.0
        } else {
            null
        }

    /**
     * Resolves the comparison period and mode for month-over-month deltas.
     * Uses [MomMode.MONTH_TO_DATE] when [today] falls in the current month range, clamping to the
     * previous month's length when shorter (e.g. March 31 -> February 1..28/29).
     */
    public fun resolveMomPeriod(
        range: DateRange,
        today: LocalDate,
    ): Pair<MomMode, DateRange> {
        val startMonth = YearMonth.from(range.startInclusive)
        val prevMonth = startMonth.minusMonths(1)
        val isCurrentMonth =
            range == DateRange.thisMonth(today) &&
                !today.isBefore(range.startInclusive) &&
                today.isBefore(range.endExclusive)

        return if (isCurrentMonth) {
            val daysElapsed = today.dayOfMonth
            val prevEndDay = minOf(daysElapsed, prevMonth.lengthOfMonth())
            val prevRange = DateRange(prevMonth.atDay(1), prevMonth.atDay(prevEndDay).plusDays(1))
            MomMode.MONTH_TO_DATE to prevRange
        } else {
            val prevRange = DateRange(prevMonth.atDay(1), prevMonth.plusMonths(1).atDay(1))
            MomMode.FULL_MONTH to prevRange
        }
    }

    /** Builds descending category breakdown rows with optional per-category MoM percentages. */
    public fun computeCategoryBreakdown(
        rows: List<CategoryTotalRow>,
        kind: TxKind,
        momByCategory: Map<CategoryId?, Double?> = emptyMap(),
    ): List<CategoryBreakdownItem> {
        val filtered = rows.filter { it.kind == kind && it.totalPaise > 0L }
        val total = filtered.fold(0L) { acc, row -> Math.addExact(acc, row.totalPaise) }
        return filtered
            .sortedWith(compareByDescending<CategoryTotalRow> { it.totalPaise }.thenBy { it.categoryName })
            .map { row ->
                val sharePct = if (total > 0L) (row.totalPaise.toDouble() / total.toDouble()) * 100.0 else 0.0
                CategoryBreakdownItem(
                    categoryId = row.categoryId,
                    categoryName = row.categoryName,
                    amountPaise = row.totalPaise,
                    sharePct = sharePct,
                    txnCount = row.count,
                    momChangePct = momByCategory[row.categoryId],
                )
            }
    }

    /** Computes category-level MoM percentages keyed by [CategoryId] (null = Uncategorized). */
    public fun computeCategoryMomMap(
        currentRows: List<CategoryTotalRow>,
        previousRows: List<CategoryTotalRow>,
        kind: TxKind,
    ): Map<CategoryId?, Double?> {
        val prevByCat = previousRows.filter { it.kind == kind }.associateBy({ it.categoryId }, { it.totalPaise })
        return currentRows
            .filter { it.kind == kind }
            .associate { row ->
                row.categoryId to computeChangePct(row.totalPaise, prevByCat[row.categoryId] ?: 0L)
            }
    }

    /** Computes non-archived net worth and per-account share of expenses within the range. */
    public fun computeAccountsSummary(
        balances: List<AccountBalance>,
        rangeSpendRows: List<AccountSpendRow>,
    ): AccountsSummary {
        val activeBalances = balances.filter { !it.account.archived }
        val netWorth = activeBalances.fold(0L) { acc, b -> Math.addExact(acc, b.balancePaise) }
        val spendByAccount = rangeSpendRows.associateBy({ it.accountId }, { it.expensePaise })
        val totalSpend = activeBalances.fold(0L) { acc, b -> Math.addExact(acc, spendByAccount[b.account.id] ?: 0L) }

        val items =
            activeBalances.map { bal ->
                val spent = spendByAccount[bal.account.id] ?: 0L
                val share = if (totalSpend > 0L) (spent.toDouble() / totalSpend.toDouble()) * 100.0 else 0.0
                AccountSpendingItem(accountBalance = bal, rangeExpensePaise = spent, spendSharePct = share)
            }
        return AccountsSummary(accounts = items, totalNetWorthPaise = netWorth)
    }

    /** Computes top merchants by visit count and total amount; breaks `mostVisited` ties by higher total. */
    public fun computeTopPlaces(
        rows: List<MerchantAggregateRow>,
        limit: Int = DEFAULT_TOP_MERCHANTS,
    ): TopPlacesStats {
        val items =
            rows
                .filter { it.merchant.isNotBlank() && it.count > 0L }
                .map { row ->
                    TopMerchantItem(
                        merchant = row.merchant,
                        totalPaise = row.totalPaise,
                        txnCount = row.count,
                        avgSpendPerVisitPaise = row.totalPaise / row.count,
                    )
                }
        val byCount =
            items
                .sortedWith(
                    compareByDescending<TopMerchantItem> { it.txnCount }
                        .thenByDescending { it.totalPaise }
                        .thenBy { it.merchant },
                ).take(limit)
        val byAmount =
            items
                .sortedWith(
                    compareByDescending<TopMerchantItem> { it.totalPaise }
                        .thenByDescending { it.txnCount }
                        .thenBy { it.merchant },
                ).take(limit)
        return TopPlacesStats(byCount = byCount, byAmount = byAmount, mostVisited = byCount.firstOrNull())
    }

    /** Computes median expense from the 1 or 2 middle sorted values queried in SQL. */
    public fun computeMedianFromMiddleValues(middleValues: List<Long>): Long? =
        when (middleValues.size) {
            0 -> null
            1 -> middleValues[0]
            else -> Math.addExact(middleValues[0], middleValues[1]) / 2L
        }

    /** Builds weekday, day-of-month, hour-bucket, no-spend day count, and longest no-spend streak stats. */
    public fun computeTimePatterns(
        dailyExpenses: List<DailyExpenseRow>,
        hourExpenses: List<HourExpenseRow>,
        range: DateRange,
        today: LocalDate,
    ): TimePatternStats {
        val endExclusive =
            if (!today.isBefore(range.startInclusive) && today.isBefore(range.endExclusive)) {
                today.plusDays(1)
            } else {
                range.endExclusive
            }

        val spendByDate =
            dailyExpenses
                .filter { it.totalPaise > 0L }
                .groupBy({ it.date }, { it.totalPaise })
                .mapValues { (_, totals) -> totals.fold(0L, Math::addExact) }

        val weekdayTotals = mutableMapOf<DayOfWeek, Long>()
        val weekdayOccurrences = mutableMapOf<DayOfWeek, Long>()
        val dayOfMonthTotals = mutableMapOf<Int, Long>()

        var noSpendDays = 0L
        var currentStreak = 0L
        var longestStreak = 0L

        var cursor = range.startInclusive
        while (cursor.isBefore(endExclusive)) {
            val dow = cursor.dayOfWeek
            weekdayOccurrences[dow] = (weekdayOccurrences[dow] ?: 0L) + 1L
            val dayTotal = spendByDate[cursor] ?: 0L
            weekdayTotals[dow] = Math.addExact(weekdayTotals[dow] ?: 0L, dayTotal)
            dayOfMonthTotals[cursor.dayOfMonth] = Math.addExact(dayOfMonthTotals[cursor.dayOfMonth] ?: 0L, dayTotal)

            if (dayTotal == 0L) {
                noSpendDays++
                currentStreak++
                if (currentStreak > longestStreak) longestStreak = currentStreak
            } else {
                currentStreak = 0L
            }
            cursor = cursor.plusDays(1)
        }

        val byWeekday =
            DayOfWeek.entries.map { dow ->
                val occ = weekdayOccurrences[dow] ?: 0L
                val total = weekdayTotals[dow] ?: 0L
                WeekdaySpendItem(
                    dayOfWeek = dow,
                    totalPaise = total,
                    occurrenceCount = occ,
                    avgPerOccurrencePaise = if (occ > 0L) total / occ else 0L,
                )
            }

        val byHour =
            hourExpenses
                .filter { it.hour in 0..23 }
                .groupBy({ it.hour }, { it.totalPaise })
                .mapValues { (_, totals) -> totals.fold(0L, Math::addExact) }
                .toSortedMap()

        return TimePatternStats(
            byWeekday = byWeekday,
            byDayOfMonth = dayOfMonthTotals.toSortedMap(),
            byHour = byHour,
            noSpendDays = noSpendDays,
            longestNoSpendStreak = longestStreak,
        )
    }

    /** Assembles up to the latest 12 monthly trend points. */
    public fun computeMonthlyTrend(rows: List<MonthlyTotalRow>): List<MonthlyTrendPoint> =
        rows
            .sortedBy { it.yearMonth }
            .takeLast(MAX_TREND_MONTHS)
            .map { row ->
                MonthlyTrendPoint(
                    yearMonth = row.yearMonth,
                    incomePaise = row.incomePaise,
                    expensePaise = row.expensePaise,
                    netPaise = Math.subtractExact(row.incomePaise, row.expensePaise),
                )
            }

    /** Detects recurring subscriptions and estimates monthly commitment. */
    public fun computeRecurringStats(
        candidates: List<RecurringCandidate>,
        zone: ZoneId,
    ): RecurringStats {
        val subs = RecurringDetector.detect(candidates, zone)
        return RecurringStats(
            subscriptions = subs,
            estimatedMonthlyCommitmentPaise = RecurringDetector.estimatedMonthlyCommitmentPaise(subs),
        )
    }
}
