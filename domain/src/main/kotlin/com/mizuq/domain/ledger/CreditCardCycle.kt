/*
 * Pure billing-cycle, statement reset, repayment allocation, and reminder math for CREDIT_CARD accounts.
 */
package com.mizuq.domain.ledger

import com.mizuq.domain.model.Account
import com.mizuq.domain.model.AccountKind
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Default billing cycle start day when none is set (1st of month). */
public const val DEFAULT_CYCLE_START_DAY: Int = 1

/** Default grace period between cycle end and payment due date (15 days). */
public const val DEFAULT_DUE_DAYS_AFTER_END: Int = 15

/** Default reminder lead time before the due date (3 days). */
public const val DEFAULT_REMINDER_DAYS_BEFORE: Int = 3

/** Computed billing-cycle snapshot for a single [AccountKind.CREDIT_CARD] account. */
public data class CreditCardStatementStatus(
    public val cycleStart: LocalDate,
    public val cycleEnd: LocalDate,
    public val prevCycleStart: LocalDate,
    public val prevCycleEnd: LocalDate,
    public val prevDueDate: LocalDate,
    public val currentCycleSpendPaise: Long,
    public val previousStatementPaise: Long,
    public val pendingRepaymentPaise: Long,
    public val daysUntilDue: Long,
    public val shouldRemind: Boolean,
    public val isOverdue: Boolean,
)

/**
 * Pure billing-cycle calculations.
 *
 * - Current-cycle spend resets automatically on `cycleStart` without deleting any transactions.
 * - Repayments are modeled as [TxKind.TRANSFER] into the credit card account, so paying a bill
 *   never double-counts total spending in income/expense statistics.
 * - Repayments made after the previous statement closes (from `cycleStart` onward) settle the
 *   previous closed statement first; any excess reduces the current cycle balance.
 */
public object CreditCardCycle {
    /** Returns the active and previous billing cycle bounds covering [today]. */
    public fun boundsFor(
        today: LocalDate,
        cycleStartDay: Int,
        dueDaysAfterCycleEnd: Int = DEFAULT_DUE_DAYS_AFTER_END,
    ): CycleBounds {
        val safeStart = cycleStartDay.coerceIn(1, 28)
        val safeDueDays = dueDaysAfterCycleEnd.coerceIn(1, 45)
        val currentStart =
            if (today.dayOfMonth >= safeStart) {
                today.withDayOfMonth(safeStart)
            } else {
                today.minusMonths(1).withDayOfMonth(safeStart)
            }
        val currentEnd = currentStart.plusMonths(1).minusDays(1)
        val prevStart = currentStart.minusMonths(1)
        val prevEnd = currentStart.minusDays(1)
        val prevDueDate = prevEnd.plusDays(safeDueDays.toLong())
        return CycleBounds(
            cycleStart = currentStart,
            cycleEnd = currentEnd,
            prevCycleStart = prevStart,
            prevCycleEnd = prevEnd,
            prevDueDate = prevDueDate,
        )
    }

    /**
     * Computes statement due, current cycle spend (reset per cycle), and reminder flags for [account].
     * Returns `null` if [account] is not [AccountKind.CREDIT_CARD].
     */
    public fun computeStatus(
        account: Account,
        transactions: List<Transaction>,
        today: LocalDate,
        zone: ZoneId,
    ): CreditCardStatementStatus? {
        if (account.kind != AccountKind.CREDIT_CARD) return null
        val bounds =
            boundsFor(
                today = today,
                cycleStartDay = account.billingCycleStartDay ?: DEFAULT_CYCLE_START_DAY,
                dueDaysAfterCycleEnd = account.dueDaysAfterCycleEnd ?: DEFAULT_DUE_DAYS_AFTER_END,
            )

        var prevExpenses = 0L
        var prevRefunds = 0L
        var currExpenses = 0L
        var currRefunds = 0L
        var repayments = 0L

        for (tx in transactions) {
            val localDate = Instant.ofEpochMilli(tx.occurredAt).atZone(zone).toLocalDate()
            if (tx.accountId == account.id) {
                when (tx.kind) {
                    TxKind.EXPENSE -> {
                        if (localDate in bounds.prevCycleStart..bounds.prevCycleEnd) prevExpenses += tx.amountPaise
                        if (localDate in bounds.cycleStart..bounds.cycleEnd) currExpenses += tx.amountPaise
                    }

                    TxKind.INCOME -> {
                        if (localDate in bounds.prevCycleStart..bounds.prevCycleEnd) prevRefunds += tx.amountPaise
                        if (localDate in bounds.cycleStart..bounds.cycleEnd) currRefunds += tx.amountPaise
                    }

                    TxKind.TRANSFER -> {}
                }
            }
            if (isRepaymentInWindow(tx, account, localDate, bounds)) {
                repayments += tx.amountPaise
            }
        }

        val prevStatement = (prevExpenses - prevRefunds).coerceAtLeast(0L)
        val pendingRepayment = (prevStatement - repayments).coerceAtLeast(0L)
        val excessRepayment = (repayments - prevStatement).coerceAtLeast(0L)
        val currentSpend = (currExpenses - currRefunds - excessRepayment).coerceAtLeast(0L)
        val daysUntilDue = ChronoUnit.DAYS.between(today, bounds.prevDueDate)
        val leadDays = (account.repaymentReminderDaysBefore ?: DEFAULT_REMINDER_DAYS_BEFORE).toLong()
        val isOverdue = pendingRepayment > 0L && daysUntilDue < 0L
        val shouldRemind = account.repaymentReminderEnabled && pendingRepayment > 0L && daysUntilDue <= leadDays

        return CreditCardStatementStatus(
            cycleStart = bounds.cycleStart,
            cycleEnd = bounds.cycleEnd,
            prevCycleStart = bounds.prevCycleStart,
            prevCycleEnd = bounds.prevCycleEnd,
            prevDueDate = bounds.prevDueDate,
            currentCycleSpendPaise = currentSpend,
            previousStatementPaise = prevStatement,
            pendingRepaymentPaise = pendingRepayment,
            daysUntilDue = daysUntilDue,
            shouldRemind = shouldRemind,
            isOverdue = isOverdue,
        )
    }

    private fun isRepaymentInWindow(
        tx: Transaction,
        account: Account,
        localDate: LocalDate,
        bounds: CycleBounds,
    ): Boolean =
        tx.kind == TxKind.TRANSFER &&
            tx.transferAccountId == account.id &&
            localDate in bounds.cycleStart..bounds.cycleEnd

    public data class CycleBounds(
        public val cycleStart: LocalDate,
        public val cycleEnd: LocalDate,
        public val prevCycleStart: LocalDate,
        public val prevCycleEnd: LocalDate,
        public val prevDueDate: LocalDate,
    )
}
