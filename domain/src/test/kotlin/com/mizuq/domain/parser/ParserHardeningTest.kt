package com.mizuq.domain.parser

import com.mizuq.domain.model.ParseChannel
import com.mizuq.domain.model.ParseResult
import io.kotest.property.Arb
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Path
import java.time.ZoneId

class ParserHardeningTest {
    private val ist = ZoneId.of("Asia/Kolkata")
    private val parser =
        MessageParser(
            RuleLoader.loadFromDirectory(Path.of(requireNotNull(System.getProperty("mizuq.rulesDir")))),
        )

    @Test
    fun `parser never throws on arbitrary unicode strings and timestamps`() =
        runTest {
            checkAll(
                iterations = 500,
                Arb.string(0..40),
                Arb.string(0..300),
                Arb.long(0L..4_102_444_800_000L),
            ) { sender, body, ts ->
                val result = parser.parse(sender, body, ts, ParseChannel.SMS, ist)
                if (result is ParseResult.Parsed) {
                    assertTrue(result.transaction.amountPaise > 0L)
                    val tail = result.transaction.accountTail
                    assertTrue(tail == null || (tail.length == 4 && tail.all { it in '0'..'9' }))
                }
            }
        }

    @Test
    fun `parser stays linear and bounded on adversarial long inputs`() {
        val adversarial =
            listOf(
                "a".repeat(50_000),
                "Rs. " + "1,".repeat(20_000) + "99",
                "Sent Rs.1 From HDFC Bank A/C *1234 To " + "x ".repeat(15_000),
                "Your A/c XX1234 is debited by Rs. 10.00 on 15Dec26 towards " + "A".repeat(40_000),
                "\u0000\u200B\u202E\uD83D\uDCB8".repeat(5_000),
                "OTP ".repeat(10_000),
            )

        val startNanos = System.nanoTime()
        for (input in adversarial) {
            val result = parser.parse("AD-HDFCBK", input, 1_765_000_000_000L, ParseChannel.SMS, ist)
            assertTrue(
                result is ParseResult.Unrecognized ||
                    result is ParseResult.Ignored ||
                    result is ParseResult.Parsed,
            )
        }
        val elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000L
        assertTrue(elapsedMillis < 5_000L, "Adversarial parsing took ${elapsedMillis}ms (expected < 5000ms)")
    }
}
