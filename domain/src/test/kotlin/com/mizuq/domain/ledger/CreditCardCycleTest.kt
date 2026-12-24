package com.mizuq.domain.ledger

import com.mizuq.domain.model.Account
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.AccountKind
import com.mizuq.domain.model.CategorySource
import com.mizuq.domain.model.Source
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxId
import com.mizuq.domain.model.TxKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.ZoneId

class CreditCardCycleTest {
    private val ist = ZoneId.of("Asia/Kolkata")

    private fun card(
        startDay: Int = 21,
        dueDays: Int = 15,
        reminderEnabled: Boolean = true,
        daysBefore: Int = 5,
    ) = Account(
        id = AccountId("cc1"),
        name = "slice CC",
        kind = AccountKind.CREDIT_CARD,
        openingBalancePaise = 0L,
        bank = "slice",
        accountTail = "1234",
        color = null,
        icon = null,
        sortOrder = 0,
        archived = false,
        createdAt = 1L,
        updatedAt = 1L,
        billingCycleStartDay = startDay,
        dueDaysAfterCycleEnd = dueDays,
        repaymentReminderEnabled = reminderEnabled,
        repaymentReminderDaysBefore = daysBefore,
    )

    private fun tx(
        id: String,
        account: String,
        kind: TxKind,
        amount: Long,
        date: LocalDate,
        transferTo: String? = null,
    ) = Transaction(
        id = TxId(id),
        accountId = AccountId(account),
        kind = kind,
        amountPaise = amount,
        occurredAt =
            date
                .atStartOfDay(ist)
                .plusHours(12)
                .toInstant()
                .toEpochMilli(),
        transferAccountId = transferTo?.let(::AccountId),
        dedupeKey = null,
        merchantRaw = null,
        merchant = null,
        categoryId = null,
        categorySource = CategorySource.MANUAL,
        source = Source.MANUAL,
        rawTextHash = null,
        note = null,
        userEdited = false,
        possibleDuplicateOf = null,
        createdAt = 1L,
        updatedAt = 1L,
    )

    @Test
    fun cycleBoundsRollOverOn21stAndDueDateIs15DaysAfterCycleEnd() {
        val dec22 = CreditCardCycle.boundsFor(LocalDate.of(2026, 12, 22), cycleStartDay = 21, dueDaysAfterCycleEnd = 15)
        assertEquals(LocalDate.of(2026, 12, 21), dec22.cycleStart)
        assertEquals(LocalDate.of(2027, 1, 20), dec22.cycleEnd)
        assertEquals(LocalDate.of(2026, 11, 21), dec22.prevCycleStart)
        assertEquals(LocalDate.of(2026, 12, 20), dec22.prevCycleEnd)
        assertEquals(LocalDate.of(2027, 1, 4), dec22.prevDueDate)

        val dec10 = CreditCardCycle.boundsFor(LocalDate.of(2026, 12, 10), cycleStartDay = 21, dueDaysAfterCycleEnd = 15)
        assertEquals(LocalDate.of(2026, 11, 21), dec10.cycleStart)
        assertEquals(LocalDate.of(2026, 12, 20), dec10.cycleEnd)
    }

    @Test
    fun resetsDisplayedCycleSpendWithoutDeletingHistoryAndSettlesStatementByTransfer() {
        val cc = card(startDay = 21, dueDays = 15, reminderEnabled = true, daysBefore = 5)
        val txns =
            listOf(
                tx("p1", "cc1", TxKind.EXPENSE, 500_000L, LocalDate.of(2026, 11, 25)),
                tx("p2", "cc1", TxKind.EXPENSE, 200_000L, LocalDate.of(2026, 12, 10)),
                tx("c1", "cc1", TxKind.EXPENSE, 150_000L, LocalDate.of(2026, 12, 22)),
            )

        // Dec 22 -> due date Jan 4 (13 days away): not reminded yet (leadDays=5).
        val unpaid = CreditCardCycle.computeStatus(cc, txns, LocalDate.of(2026, 12, 22), ist)
        assertNotNull(unpaid)
        assertEquals(700_000L, unpaid?.previousStatementPaise)
        assertEquals(700_000L, unpaid?.pendingRepaymentPaise)
        assertEquals(150_000L, unpaid?.currentCycleSpendPaise)
        assertFalse(unpaid?.shouldRemind == true)

        // Dec 31 -> 4 days before Jan 4: reminder fires!
        val reminded = CreditCardCycle.computeStatus(cc, txns, LocalDate.of(2026, 12, 31), ist)
        assertTrue(reminded?.shouldRemind == true)
        assertFalse(reminded?.isOverdue == true)

        // Transfer of Rs 7,000 from bank -> cc1 settles previous statement, leaves current cycle spend untouched.
        val paidTxns = txns + tx("pay1", "bank1", TxKind.TRANSFER, 700_000L, LocalDate.of(2027, 1, 2), "cc1")
        val settled = CreditCardCycle.computeStatus(cc, paidTxns, LocalDate.of(2027, 1, 2), ist)
        assertEquals(0L, settled?.pendingRepaymentPaise)
        assertEquals(150_000L, settled?.currentCycleSpendPaise)
        assertFalse(settled?.shouldRemind == true)

        // Jan 6 unpaid -> overdue!
        val overdue = CreditCardCycle.computeStatus(cc, txns, LocalDate.of(2027, 1, 6), ist)
        assertTrue(overdue?.isOverdue == true)
        assertTrue(overdue?.shouldRemind == true)

        // Repayment made during the previous cycle (for an older statement) must not erase the newly closed bill.
        val olderPay = txns + tx("oldpay", "bank1", TxKind.TRANSFER, 700_000L, LocalDate.of(2026, 12, 1), "cc1")
        val stillDue = CreditCardCycle.computeStatus(cc, olderPay, LocalDate.of(2026, 12, 22), ist)
        assertEquals(700_000L, stillDue?.pendingRepaymentPaise)
        assertEquals(150_000L, stillDue?.currentCycleSpendPaise)
    }
}
