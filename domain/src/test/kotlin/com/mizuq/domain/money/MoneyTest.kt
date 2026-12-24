package com.mizuq.domain.money

import io.kotest.property.Arb
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class MoneyTest {
    @ParameterizedTest
    @CsvSource(
        "'0', 0",
        "'0.00', 0",
        "'12', 1200",
        "'12.5', 1250",
        "'12.05', 1205",
        "'1,234.56', 123456",
        "'1,23,456.78', 12345678",
        "'Rs. 450.00', 45000",
        "'Rs.450', 45000",
        "'INR 1,00,000.99', 10000099",
        "'₹ 99.5', 9950",
        "'  12,34,567  ', 123456700",
        "'1,234,567.89', 123456789",
    )
    fun `parsePaise parses valid rupee strings accurately`(
        input: String,
        expected: Long,
    ) {
        assertEquals(expected, Money.parsePaise(input))
    }

    @ParameterizedTest
    @CsvSource(
        "''",
        "'   '",
        "'-100'",
        "'+100'",
        "'12.345'",
        "'12..34'",
        "'12,34'",
        "'1,,234'",
        "',123'",
        "'123,'",
        "'123.4,5'",
        "'Rs. abc'",
        "'99999999999999999999'",
    )
    fun `parsePaise rejects invalid or overflowing inputs`(input: String) {
        assertNull(Money.parsePaise(input))
    }

    @ParameterizedTest
    @CsvSource(
        "0, '₹0.00'",
        "5, '₹0.05'",
        "99900, '₹999.00'",
        "100000, '₹1,000.00'",
        "12345678, '₹1,23,456.78'",
        "12345678905, '₹12,34,56,789.05'",
        "-12345678, '-₹1,23,456.78'",
        "-5, '-₹0.05'",
    )
    fun `formatInr applies Indian digit grouping`(
        paise: Long,
        expected: String,
    ) {
        assertEquals(expected, Money.formatInr(paise))
    }

    @Test
    fun `formatInr supports stripping symbol and trailing zero paise`() {
        assertEquals("1,23,456", Money.formatInr(12345600L, includeSymbol = false, showTrailingZeroPaise = false))
        assertEquals("1,23,456.50", Money.formatInr(12345650L, includeSymbol = false, showTrailingZeroPaise = false))
        assertEquals("-₹92,23,37,20,36,85,47,758.08", Money.formatInr(Long.MIN_VALUE))
    }

    @Test
    fun `computeAccountBalance follows exact formula and detects overflow`() {
        val balance =
            Money.computeAccountBalance(
                openingBalancePaise = 100_000L,
                incomePaise = 50_000L,
                expensePaise = 20_000L,
                transfersInPaise = 10_000L,
                transfersOutPaise = 15_000L,
            )
        assertEquals(125_000L, balance)

        assertThrows(ArithmeticException::class.java) {
            Money.computeAccountBalance(
                openingBalancePaise = Long.MAX_VALUE,
                incomePaise = 1L,
                expensePaise = 0L,
                transfersInPaise = 0L,
                transfersOutPaise = 0L,
            )
        }
    }

    @Test
    fun `formatInr round trips through parsePaise for all non-negative amounts`() =
        runTest {
            checkAll(iterations = 1000, Arb.long(0L..100_000_000_000_00L)) { paise ->
                val formatted = Money.formatInr(paise)
                assertEquals(paise, Money.parsePaise(formatted))
            }
        }
}
