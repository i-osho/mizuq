/*
 * Pure recurring payment and subscription detection (Advanced statistics tier).
 */
package com.mizuq.domain.recurring

import com.mizuq.domain.model.TxKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/** Supported recurrence cadences detected from transaction history. */
public enum class Cadence {
    WEEKLY,
    MONTHLY,
    YEARLY,
}

/** Minimal transaction projection required for recurring payment detection. */
public data class RecurringCandidate(
    public val merchant: String?,
    public val kind: TxKind,
    public val amountPaise: Long,
    public val occurredAt: Long,
)

/** Detected recurring expense or subscription series. */
public data class RecurringSubscription(
    public val merchant: String,
    public val typicalAmountPaise: Long,
    public val cadence: Cadence,
    public val occurrences: Int,
    public val lastOccurredDate: LocalDate,
    public val nextExpectedDate: LocalDate,
)

/**
 * Detects recurring subscriptions per AGENTS.md Section 8:
 * - Groups expense transactions by normalized merchant (excluding blank merchants).
 * - Requires at least 3 occurrences.
 * - Intervals near 7 days (6..8), 30 days (28..31), or 365 days (360..370).
 * - Amount tolerance of +/-10% around the median amount (exact integer arithmetic).
 */
public object RecurringDetector {
    /** Minimum occurrences required before a merchant series counts as recurring. */
    public const val MIN_OCCURRENCES: Int = 3

    private const val WEEKLY_MIN_DAYS = 6L
    private const val WEEKLY_MAX_DAYS = 8L
    private const val MONTHLY_MIN_DAYS = 28L
    private const val MONTHLY_MAX_DAYS = 31L
    private const val YEARLY_MIN_DAYS = 360L
    private const val YEARLY_MAX_DAYS = 370L
    private const val TOLERANCE_DENOMINATOR = 10L // 10%
    private const val WEEKS_PER_YEAR = 52L
    private const val MONTHS_PER_YEAR = 12L

    /**
     * Detects recurring expenses from [transactions] using [zone] for calendar-day intervals.
     * Results are sorted descending by [RecurringSubscription.typicalAmountPaise].
     */
    public fun detect(
        transactions: List<RecurringCandidate>,
        zone: ZoneId,
    ): List<RecurringSubscription> {
        val grouped =
            transactions
                .asSequence()
                .filter { it.kind == TxKind.EXPENSE && it.amountPaise > 0L && !it.merchant.isNullOrBlank() }
                .groupBy { requireNotNull(it.merchant).trim().lowercase(Locale.ROOT) }

        return grouped.values
            .mapNotNull { items -> detectForGroup(items, zone) }
            .sortedWith(compareByDescending<RecurringSubscription> { it.typicalAmountPaise }.thenBy { it.merchant })
    }

    /**
     * Estimates total monthly commitment in paise across [subscriptions] using rounded integer math.
     */
    public fun estimatedMonthlyCommitmentPaise(subscriptions: List<RecurringSubscription>): Long =
        subscriptions.fold(0L) { acc, sub ->
            val monthly =
                when (sub.cadence) {
                    Cadence.WEEKLY -> roundDiv(sub.typicalAmountPaise * WEEKS_PER_YEAR, MONTHS_PER_YEAR)
                    Cadence.MONTHLY -> sub.typicalAmountPaise
                    Cadence.YEARLY -> roundDiv(sub.typicalAmountPaise, MONTHS_PER_YEAR)
                }
            Math.addExact(acc, monthly)
        }

    private fun detectForGroup(
        group: List<RecurringCandidate>,
        zone: ZoneId,
    ): RecurringSubscription? {
        if (group.size < MIN_OCCURRENCES) return null

        val sorted = group.sortedBy { it.occurredAt }
        val canonicalMerchant = requireNotNull(sorted.last().merchant).trim()
        val typicalAmount = median(sorted.map { it.amountPaise })
        val allWithinTolerance =
            sorted.all { item ->
                abs(item.amountPaise - typicalAmount) * TOLERANCE_DENOMINATOR <= typicalAmount
            }
        if (!allWithinTolerance) return null

        val dates = sorted.map { Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() }
        val intervals = dates.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b) }
        val cadence = classifyCadence(intervals) ?: return null
        val lastDate = dates.last()
        val nextExpected =
            when (cadence) {
                Cadence.WEEKLY -> lastDate.plusWeeks(1)
                Cadence.MONTHLY -> lastDate.plusMonths(1)
                Cadence.YEARLY -> lastDate.plusYears(1)
            }

        return RecurringSubscription(
            merchant = canonicalMerchant,
            typicalAmountPaise = typicalAmount,
            cadence = cadence,
            occurrences = sorted.size,
            lastOccurredDate = lastDate,
            nextExpectedDate = nextExpected,
        )
    }

    private fun classifyCadence(intervals: List<Long>): Cadence? {
        if (intervals.isEmpty()) return null
        return when {
            intervals.all { it in WEEKLY_MIN_DAYS..WEEKLY_MAX_DAYS } -> Cadence.WEEKLY
            intervals.all { it in MONTHLY_MIN_DAYS..MONTHLY_MAX_DAYS } -> Cadence.MONTHLY
            intervals.all { it in YEARLY_MIN_DAYS..YEARLY_MAX_DAYS } -> Cadence.YEARLY
            else -> null
        }
    }

    private fun median(values: List<Long>): Long {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            val sum = Math.addExact(sorted[mid - 1], sorted[mid])
            sum / 2L
        }
    }

    private fun roundDiv(
        numerator: Long,
        denominator: Long,
    ): Long = (numerator + (denominator / 2L)) / denominator
}
