package com.mizuq.data.repo

import com.mizuq.data.db.MizuqDatabase
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.TxId
import com.mizuq.domain.recurring.RecurringCandidate
import com.mizuq.domain.stats.AccountSpendRow
import com.mizuq.domain.stats.CategoryTotalRow
import com.mizuq.domain.stats.DailyExpenseRow
import com.mizuq.domain.stats.DateRange
import com.mizuq.domain.stats.ExtremeTxnRow
import com.mizuq.domain.stats.HourExpenseRow
import com.mizuq.domain.stats.KindTotalRow
import com.mizuq.domain.stats.MerchantAggregateRow
import com.mizuq.domain.stats.MonthlyTotalRow
import com.mizuq.domain.stats.StatsRepository
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Room/SQLite implementation of [StatsRepository].
 * Resolves active account IDs first so queries seek cleanly on `idx_tx_time(occurred_at)`.
 */
class StatsRepositoryImpl(
    db: MizuqDatabase,
) : StatsRepository {
    private val dao = db.statsDao()
    private val accountDao = db.accountDao()

    override suspend fun getKindTotals(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): List<KindTotalRow> {
        val ids = resolveAccountIds(accountIds) ?: return emptyList()
        return dao
            .getKindTotals(range.startEpochMillis(zone), range.endEpochMillis(zone), ids)
            .map { KindTotalRow(kind = it.kind.toTxKind(), totalPaise = it.totalPaise, count = it.count) }
    }

    override suspend fun getCategoryTotals(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): List<CategoryTotalRow> {
        val ids = resolveAccountIds(accountIds) ?: return emptyList()
        return dao
            .getCategoryTotals(range.startEpochMillis(zone), range.endEpochMillis(zone), ids)
            .map {
                CategoryTotalRow(
                    categoryId = it.categoryId?.let(::CategoryId),
                    categoryName = it.categoryName,
                    kind = it.kind.toTxKind(),
                    totalPaise = it.totalPaise,
                    count = it.count,
                )
            }
    }

    override suspend fun getAccountSpend(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): List<AccountSpendRow> {
        val ids = resolveAccountIds(accountIds) ?: return emptyList()
        return dao
            .getAccountSpend(range.startEpochMillis(zone), range.endEpochMillis(zone), ids)
            .map { AccountSpendRow(accountId = AccountId(it.accountId), expensePaise = it.expensePaise) }
    }

    override suspend fun getMerchantAggregates(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): List<MerchantAggregateRow> {
        val ids = resolveAccountIds(accountIds) ?: return emptyList()
        return dao
            .getMerchantAggregates(range.startEpochMillis(zone), range.endEpochMillis(zone), ids)
            .map { MerchantAggregateRow(merchant = it.merchant, totalPaise = it.totalPaise, count = it.count) }
    }

    override suspend fun getBiggestExpense(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): ExtremeTxnRow? = getExtreme(range, accountIds, zone, "expense")

    override suspend fun getBiggestIncome(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): ExtremeTxnRow? = getExtreme(range, accountIds, zone, "income")

    override suspend fun getExpenseMedianMiddleValues(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): List<Long> {
        val ids = resolveAccountIds(accountIds) ?: return emptyList()
        val start = range.startEpochMillis(zone)
        val end = range.endEpochMillis(zone)
        val count = dao.countExpenses(start, end, ids)
        return when {
            count <= 0L -> emptyList()
            count % 2L == 1L -> dao.getExpenseAmountsSlice(start, end, ids, limit = 1, offset = count / 2L)
            else -> dao.getExpenseAmountsSlice(start, end, ids, limit = 2, offset = (count / 2L) - 1L)
        }
    }

    override suspend fun getDailyExpenses(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): List<DailyExpenseRow> {
        val ids = resolveAccountIds(accountIds) ?: return emptyList()
        val start = range.startEpochMillis(zone)
        val offsetMs = zoneOffsetMillisAt(zone, start)
        return dao
            .getDailyExpenses(start, range.endEpochMillis(zone), offsetMs, ids)
            .map { DailyExpenseRow(date = LocalDate.parse(it.localDate), totalPaise = it.totalPaise) }
    }

    override suspend fun getHourlyExpensesWithRealTimes(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): List<HourExpenseRow> {
        val ids = resolveAccountIds(accountIds) ?: return emptyList()
        val start = range.startEpochMillis(zone)
        val offsetMs = zoneOffsetMillisAt(zone, start)
        return dao
            .getHourlyExpensesWithRealTimes(start, range.endEpochMillis(zone), offsetMs, ids)
            .map { HourExpenseRow(hour = it.localHour, totalPaise = it.totalPaise) }
    }

    override suspend fun getMonthlyTotals(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
    ): List<MonthlyTotalRow> {
        val ids = resolveAccountIds(accountIds) ?: return emptyList()
        val endMonth = YearMonth.from(range.endExclusive.minusDays(1))
        val rawStartMonth = YearMonth.from(range.startInclusive)
        val startMonth = maxOf(rawStartMonth, endMonth.minusMonths(11L))
        val months =
            (0..11)
                .map { offset -> startMonth.plusMonths(offset.toLong()) }
                .takeWhile { !it.isAfter(endMonth) }
        if (months.isEmpty()) return emptyList()

        val firstMonthStartMs =
            months
                .first()
                .atDay(1)
                .atStartOfDay(zone)
                .toInstant()
                .toEpochMilli()
        val startMs = maxOf(range.startEpochMillis(zone), firstMonthStartMs)
        val endMs = range.endEpochMillis(zone)
        // Unused trailing buckets receive Long.MAX_VALUE so they never capture real rows.
        val boundaries =
            LongArray(11) { idx ->
                val monthIdx = idx + 1
                if (monthIdx < months.size) {
                    months[monthIdx]
                        .atDay(1)
                        .atStartOfDay(zone)
                        .toInstant()
                        .toEpochMilli()
                } else {
                    Long.MAX_VALUE
                }
            }

        val buckets =
            dao.getMonthlyTrendBuckets(
                startMs = startMs,
                endMs = endMs,
                b1 = boundaries[0],
                b2 = boundaries[1],
                b3 = boundaries[2],
                b4 = boundaries[3],
                b5 = boundaries[4],
                b6 = boundaries[5],
                b7 = boundaries[6],
                b8 = boundaries[7],
                b9 = boundaries[8],
                b10 = boundaries[9],
                b11 = boundaries[10],
                accountIds = ids,
            )
        val incomeByBucket = LongArray(12)
        val expenseByBucket = LongArray(12)
        for (row in buckets) {
            if (row.bucket !in 0..11) continue
            incomeByBucket[row.bucket] = row.incomePaise
            expenseByBucket[row.bucket] = row.expensePaise
        }
        return months.mapIndexedNotNull { idx, ym ->
            val inc = incomeByBucket[idx]
            val exp = expenseByBucket[idx]
            if (inc == 0L && exp == 0L) {
                null
            } else {
                MonthlyTotalRow(yearMonth = ym, incomePaise = inc, expensePaise = exp)
            }
        }
    }

    override suspend fun getRecurringCandidates(accountIds: Set<AccountId>?): List<RecurringCandidate> {
        val ids = resolveAccountIds(accountIds) ?: return emptyList()
        return dao
            .getRecurringCandidates(ids)
            .map {
                RecurringCandidate(
                    merchant = it.merchant,
                    kind = it.kind.toTxKind(),
                    amountPaise = it.amountPaise,
                    occurredAt = it.occurredAt,
                )
            }
    }

    private suspend fun getExtreme(
        range: DateRange,
        accountIds: Set<AccountId>?,
        zone: ZoneId,
        kind: String,
    ): ExtremeTxnRow? {
        val ids = resolveAccountIds(accountIds) ?: return null
        return dao
            .getExtremeByKind(range.startEpochMillis(zone), range.endEpochMillis(zone), kind, ids)
            ?.let {
                ExtremeTxnRow(
                    id = TxId(it.id),
                    amountPaise = it.amountPaise,
                    occurredAt = it.occurredAt,
                    merchant = it.merchant,
                )
            }
    }

    private suspend fun resolveAccountIds(accountIds: Set<AccountId>?): List<String>? =
        if (accountIds == null) {
            accountDao.getAll(includeArchived = 0).map { it.id }.takeIf { it.isNotEmpty() }
        } else {
            accountIds.map { it.value }.takeIf { it.isNotEmpty() }
        }

    private fun zoneOffsetMillisAt(
        zone: ZoneId,
        epochMillis: Long,
    ): Long =
        zone.rules
            .getOffset(Instant.ofEpochMilli(epochMillis))
            .totalSeconds
            .toLong() * 1000L
}
