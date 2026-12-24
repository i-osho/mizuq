package com.mizuq.domain.recurring

import com.mizuq.domain.model.TxKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.ZoneId

class RecurringDetectorTest {
    private val ist = ZoneId.of("Asia/Kolkata")

    private fun ms(date: String): Long =
        LocalDate
            .parse(date)
            .atStartOfDay(ist)
            .plusHours(10)
            .toInstant()
            .toEpochMilli()

    @Test
    fun `detects monthly weekly and yearly subscriptions and computes commitment`() {
        val txns =
            listOf(
                // Monthly within 10% tolerance (64900, 64900, 69900 -> median 64900, 5000/64900 <= 10%).
                RecurringCandidate("Netflix", TxKind.EXPENSE, 64900L, ms("2026-09-10")),
                RecurringCandidate("Netflix", TxKind.EXPENSE, 64900L, ms("2026-10-10")),
                RecurringCandidate("Netflix", TxKind.EXPENSE, 69900L, ms("2026-11-10")),
                // Weekly cadence (7-day spacing).
                RecurringCandidate("Tiffin Service", TxKind.EXPENSE, 50000L, ms("2026-11-01")),
                RecurringCandidate("Tiffin Service", TxKind.EXPENSE, 50000L, ms("2026-11-08")),
                RecurringCandidate("Tiffin Service", TxKind.EXPENSE, 50000L, ms("2026-11-15")),
                // Yearly cadence (365 days).
                RecurringCandidate("Cloud Plan", TxKind.EXPENSE, 120000L, ms("2024-06-01")),
                RecurringCandidate("Cloud Plan", TxKind.EXPENSE, 120000L, ms("2025-06-01")),
                RecurringCandidate("Cloud Plan", TxKind.EXPENSE, 120000L, ms("2026-06-01")),
                // Non-recurring: only 2 occurrences.
                RecurringCandidate("TwoTimer", TxKind.EXPENSE, 30000L, ms("2026-10-01")),
                RecurringCandidate("TwoTimer", TxKind.EXPENSE, 30000L, ms("2026-11-01")),
                // Non-recurring: amount varies > 10%.
                RecurringCandidate("Erratic Shop", TxKind.EXPENSE, 10000L, ms("2026-09-01")),
                RecurringCandidate("Erratic Shop", TxKind.EXPENSE, 20000L, ms("2026-10-01")),
                RecurringCandidate("Erratic Shop", TxKind.EXPENSE, 20000L, ms("2026-11-01")),
                // Transfers and income must be ignored.
                RecurringCandidate("Self", TxKind.TRANSFER, 50000L, ms("2026-09-01")),
                RecurringCandidate("Self", TxKind.TRANSFER, 50000L, ms("2026-10-01")),
                RecurringCandidate("Self", TxKind.TRANSFER, 50000L, ms("2026-11-01")),
                RecurringCandidate("Salary", TxKind.INCOME, 500000L, ms("2026-09-01")),
                RecurringCandidate("Salary", TxKind.INCOME, 500000L, ms("2026-10-01")),
                RecurringCandidate("Salary", TxKind.INCOME, 500000L, ms("2026-11-01")),
            )

        val detected = RecurringDetector.detect(txns, ist)
        assertEquals(3, detected.size)

        val byName = detected.associateBy { it.merchant }
        assertEquals(Cadence.MONTHLY, byName.getValue("Netflix").cadence)
        assertEquals(LocalDate.of(2026, 12, 10), byName.getValue("Netflix").nextExpectedDate)
        assertEquals(Cadence.WEEKLY, byName.getValue("Tiffin Service").cadence)
        assertEquals(LocalDate.of(2026, 11, 22), byName.getValue("Tiffin Service").nextExpectedDate)
        assertEquals(Cadence.YEARLY, byName.getValue("Cloud Plan").cadence)
        assertEquals(LocalDate.of(2027, 6, 1), byName.getValue("Cloud Plan").nextExpectedDate)

        val expectedMonthly = 64900L + ((50000L * 52L + 6L) / 12L) + 10000L
        assertEquals(expectedMonthly, RecurringDetector.estimatedMonthlyCommitmentPaise(detected))
    }

    @Test
    fun `ignores blank merchants and empty inputs`() {
        val result =
            RecurringDetector.detect(
                listOf(
                    RecurringCandidate(null, TxKind.EXPENSE, 1000L, ms("2026-09-01")),
                    RecurringCandidate("  ", TxKind.EXPENSE, 1000L, ms("2026-10-01")),
                    RecurringCandidate("", TxKind.EXPENSE, 1000L, ms("2026-11-01")),
                ),
                ist,
            )
        assertTrue(result.isEmpty())
    }
}
