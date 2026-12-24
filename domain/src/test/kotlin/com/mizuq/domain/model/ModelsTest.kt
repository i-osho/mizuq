package com.mizuq.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class ModelsTest {
    @Test
    fun `value classes reject blank ids`() {
        assertThrows(IllegalArgumentException::class.java) { AccountId("") }
        assertThrows(IllegalArgumentException::class.java) { AccountId("   ") }
        assertThrows(IllegalArgumentException::class.java) { TxId("") }
        assertThrows(IllegalArgumentException::class.java) { CategoryId(" ") }
    }

    @Test
    fun `account validates optional 4 digit tail`() {
        val ok =
            Account(
                id = AccountId("acc-1"),
                name = "Primary Bank",
                kind = AccountKind.BANK,
                openingBalancePaise = 0L,
                bank = "hdfc",
                accountTail = "1234",
                color = null,
                icon = null,
                sortOrder = 0,
                archived = false,
                createdAt = 1L,
                updatedAt = 1L,
            )
        assertEquals("1234", ok.accountTail)
        assertEquals("INR", ok.currency)

        assertThrows(IllegalArgumentException::class.java) {
            ok.copy(accountTail = "12345")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ok.copy(accountTail = "12a4")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ok.copy(accountTail = "12")
        }
    }

    @Test
    fun `transaction enforces amount and transfer invariants`() {
        val base =
            Transaction(
                id = TxId("tx-1"),
                accountId = AccountId("acc-1"),
                kind = TxKind.EXPENSE,
                amountPaise = 5000L,
                occurredAt = 1000L,
                transferAccountId = null,
                dedupeKey = null,
                merchantRaw = "CAFE",
                merchant = "Cafe",
                categoryId = null,
                categorySource = CategorySource.RULE,
                source = Source.MANUAL,
                rawTextHash = null,
                note = null,
                userEdited = false,
                possibleDuplicateOf = null,
                createdAt = 1000L,
                updatedAt = 1000L,
            )

        assertThrows(IllegalArgumentException::class.java) {
            base.copy(amountPaise = -1L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            base.copy(transferAccountId = AccountId("acc-2"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            base.copy(kind = TxKind.TRANSFER, transferAccountId = null)
        }
        assertThrows(IllegalArgumentException::class.java) {
            base.copy(kind = TxKind.TRANSFER, transferAccountId = AccountId("acc-1"))
        }

        val transfer = base.copy(kind = TxKind.TRANSFER, transferAccountId = AccountId("acc-2"))
        assertEquals(AccountId("acc-2"), transfer.transferAccountId)
    }

    @Test
    fun `parsed txn requires sms or email source and valid tail`() {
        val parsed =
            ParsedTxn(
                direction = Direction.DEBIT,
                amountPaise = 100L,
                occurredAt = 1000L,
                bank = "hdfc",
                accountTail = "9999",
                merchantRaw = "TEST SHOP",
                reference = "123456789012",
                balancePaise = null,
                rawTextHash = "abc123",
                source = Source.SMS,
            )
        assertEquals(TxKind.EXPENSE, parsed.direction.toTxKind())
        assertEquals(TxKind.INCOME, Direction.CREDIT.toTxKind())
        assertEquals(Source.EMAIL, ParseChannel.EMAIL.toSource())

        assertThrows(IllegalArgumentException::class.java) {
            parsed.copy(source = Source.MANUAL)
        }
        assertThrows(IllegalArgumentException::class.java) {
            parsed.copy(source = Source.CSV_IMPORT)
        }
        assertThrows(IllegalArgumentException::class.java) {
            parsed.copy(amountPaise = -5L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            parsed.copy(rawTextHash = " ")
        }
    }
}
