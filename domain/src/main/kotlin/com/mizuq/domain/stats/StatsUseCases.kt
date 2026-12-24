/*
 * Domain use cases for Basic and gated Advanced statistics.
 */
package com.mizuq.domain.stats

import com.mizuq.domain.model.SettingsKeys
import com.mizuq.domain.model.TxKind
import com.mizuq.domain.repository.AccountRepository
import com.mizuq.domain.repository.SettingsRepository

/**
 * Computes Basic-tier statistics. Always available regardless of `advanced_stats_enabled`.
 */
public class GetBasicStatsUseCase(
    private val statsRepository: StatsRepository,
    private val accountRepository: AccountRepository,
) {
    /** Executes the Basic statistics query. */
    public suspend operator fun invoke(query: StatsQuery): BasicStats {
        val kindTotals = statsRepository.getKindTotals(query.range, query.accountIds, query.zone)
        val categoryRows = statsRepository.getCategoryTotals(query.range, query.accountIds, query.zone)
        val accountSpend = statsRepository.getAccountSpend(query.range, query.accountIds, query.zone)
        val balances = accountRepository.computeBalances(includeArchived = false)

        return BasicStats(
            overview = StatsCalculator.computeBasicOverview(kindTotals, query.range, query.today),
            expenseByCategory = StatsCalculator.computeCategoryBreakdown(categoryRows, TxKind.EXPENSE),
            incomeByCategory = StatsCalculator.computeCategoryBreakdown(categoryRows, TxKind.INCOME),
            accounts = StatsCalculator.computeAccountsSummary(balances, accountSpend),
        )
    }
}

/**
 * Computes Advanced-tier statistics behind domain-enforced opt-in gating.
 *
 * Queries execute sequentially so Room + SQLCipher never contend across concurrent connections.
 * When `advanced_stats_enabled` is `false`, immediately returns
 * `Result.failure(FeatureDisabledException)` without executing any advanced query
 * or recurring payment detection.
 */
public class GetAdvancedStatsUseCase(
    private val settingsRepository: SettingsRepository,
    private val statsRepository: StatsRepository,
) {
    /** Executes the Advanced statistics query if and only if the user has opted in. */
    public suspend operator fun invoke(query: StatsQuery): Result<AdvancedStats> {
        val enabled = settingsRepository.getBoolean(SettingsKeys.ADVANCED_STATS_ENABLED, defaultValue = false)
        if (!enabled) {
            return Result.failure(FeatureDisabledException(SettingsKeys.ADVANCED_STATS_ENABLED))
        }

        val currentKindTotals = statsRepository.getKindTotals(query.range, query.accountIds, query.zone)
        val currentOverview = StatsCalculator.computeBasicOverview(currentKindTotals, query.range, query.today)
        val currentCategories = statsRepository.getCategoryTotals(query.range, query.accountIds, query.zone)
        val mom = computeMom(query, currentOverview, currentCategories)

        val merchants = statsRepository.getMerchantAggregates(query.range, query.accountIds, query.zone)
        val extremes = computeExtremes(query, currentKindTotals, currentOverview.totalExpensePaise)
        val dailyExpenses = statsRepository.getDailyExpenses(query.range, query.accountIds, query.zone)
        val hourExpenses = statsRepository.getHourlyExpensesWithRealTimes(query.range, query.accountIds, query.zone)
        val trendRange = DateRange.lastMonths(query.today, 12L)
        val monthlyTotals = statsRepository.getMonthlyTotals(trendRange, query.accountIds, query.zone)
        val recurringCandidates = statsRepository.getRecurringCandidates(query.accountIds)

        return Result.success(
            AdvancedStats(
                savingsRate =
                    StatsCalculator.computeSavingsRate(
                        currentOverview.totalIncomePaise,
                        currentOverview.totalExpensePaise,
                    ),
                momComparison = mom,
                expenseByCategoryWithMom =
                    StatsCalculator.computeCategoryBreakdown(
                        currentCategories,
                        TxKind.EXPENSE,
                        mom.expenseCategoryChangePct,
                    ),
                incomeByCategoryWithMom =
                    StatsCalculator.computeCategoryBreakdown(
                        currentCategories,
                        TxKind.INCOME,
                        mom.incomeCategoryChangePct,
                    ),
                topPlaces = StatsCalculator.computeTopPlaces(merchants),
                extremes = extremes,
                timePatterns =
                    StatsCalculator.computeTimePatterns(
                        dailyExpenses,
                        hourExpenses,
                        query.range,
                        query.today,
                    ),
                monthlyTrend = StatsCalculator.computeMonthlyTrend(monthlyTotals),
                recurring = StatsCalculator.computeRecurringStats(recurringCandidates, query.zone),
            ),
        )
    }

    private suspend fun computeMom(
        query: StatsQuery,
        currentOverview: BasicOverview,
        currentCategories: List<CategoryTotalRow>,
    ): MomComparison {
        val (momMode, prevRange) = StatsCalculator.resolveMomPeriod(query.range, query.today)
        val prevOverview =
            StatsCalculator.computeBasicOverview(
                statsRepository.getKindTotals(prevRange, query.accountIds, query.zone),
                prevRange,
                query.today,
            )
        val prevCategories = statsRepository.getCategoryTotals(prevRange, query.accountIds, query.zone)
        return MomComparison(
            mode = momMode,
            previousRange = prevRange,
            incomeChangePct =
                StatsCalculator.computeChangePct(
                    currentOverview.totalIncomePaise,
                    prevOverview.totalIncomePaise,
                ),
            expenseChangePct =
                StatsCalculator.computeChangePct(
                    currentOverview.totalExpensePaise,
                    prevOverview.totalExpensePaise,
                ),
            expenseCategoryChangePct =
                StatsCalculator.computeCategoryMomMap(currentCategories, prevCategories, TxKind.EXPENSE),
            incomeCategoryChangePct =
                StatsCalculator.computeCategoryMomMap(currentCategories, prevCategories, TxKind.INCOME),
        )
    }

    private suspend fun computeExtremes(
        query: StatsQuery,
        currentKindTotals: List<KindTotalRow>,
        totalExpensePaise: Long,
    ): ExtremesAndAverages {
        val biggestExpense = statsRepository.getBiggestExpense(query.range, query.accountIds, query.zone)
        val biggestIncome = statsRepository.getBiggestIncome(query.range, query.accountIds, query.zone)
        val medianValues = statsRepository.getExpenseMedianMiddleValues(query.range, query.accountIds, query.zone)
        val expenseCount = currentKindTotals.filter { it.kind == TxKind.EXPENSE }.sumOf { it.count }
        val avgExpense = if (expenseCount > 0L) totalExpensePaise / expenseCount else 0L
        return ExtremesAndAverages(
            biggestExpense = biggestExpense,
            biggestIncome = biggestIncome,
            averageExpensePaise = avgExpense,
            medianExpensePaise = StatsCalculator.computeMedianFromMiddleValues(medianValues),
        )
    }
}
