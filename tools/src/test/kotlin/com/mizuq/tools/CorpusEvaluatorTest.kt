package com.mizuq.tools

import com.mizuq.domain.model.Direction
import com.mizuq.domain.parser.MessageParser
import com.mizuq.domain.parser.RuleLoader
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CorpusEvaluatorTest {
    private val rejectToml =
        """
        [[rules]]
        name = "otp"
        reason = "otp"
        pattern = '''(?i)\byour otp\b'''
        """.trimIndent()

    private val bankToml =
        """
        id = "demo"
        sender_patterns = ["^[A-Z]{2}-DEMOBK$"]
        [[templates]]
        name = "debit"
        direction = "debit"
        pattern = '''Paid Rs\.(?P<amount>[\d,]+\.?\d*) to (?P<merchant>.+?) Ref (?P<ref>\d+)'''
        """.trimIndent()

    @Test
    fun `parses multiline sample files and detects exact matches and OTP false positives`() {
        val raw =
            """
            === sample: s1 ===
            sender: AD-DEMOBK
            received_at: 2026-12-15T10:00:00+05:30
            Paid Rs.125.50 to DEMO CAFE Ref 123456789012

            === sample: s2 ===
            sender: AD-DEMOBK
            received_at: 2026-12-15T10:05:00+05:30
            Your OTP is 111222
            """.trimIndent()

        val samples = CorpusLoader.parseSamplesFile("demo", raw)
        assertEquals(2, samples.size)

        val cases =
            listOf(
                CorpusCase(
                    sample = samples[0],
                    expected =
                        ExpectedOutcome(
                            id = "s1",
                            outcome = "PARSED",
                            direction = Direction.DEBIT,
                            amountPaise = 12550L,
                            bank = "demo",
                            merchantRaw = "DEMO CAFE",
                            reference = "123456789012",
                        ),
                ),
                CorpusCase(
                    sample = samples[1],
                    expected =
                        ExpectedOutcome(
                            id = "s2",
                            outcome = "IGNORED",
                            categoryHint = "otp",
                        ),
                ),
            )

        val parser = MessageParser(RuleLoader.load(rejectToml, mapOf("demo.toml" to bankToml)))
        val report = CorpusEvaluator.evaluate(parser, cases)
        assertEquals(2, report.total)
        assertEquals(2, report.correct)
        assertEquals(0, report.otpPromoFalsePositives)
        assertTrue(report.mismatches.isEmpty())

        // Verify OTP false positive is counted when reject rules miss it.
        val weakParser =
            MessageParser(
                RuleLoader.load(
                    rejectToml =
                        """
                        [[rules]]
                        name = "none"
                        reason = "none"
                        pattern = '''^NEVER_MATCH$'''
                        """.trimIndent(),
                    bankTomls =
                        mapOf(
                            "demo.toml" to
                                """
                                id = "demo"
                                sender_patterns = ["^[A-Z]{2}-DEMOBK$"]
                                [[templates]]
                                name = "too_broad"
                                direction = "debit"
                                pattern = '''(?P<amount>\d+)'''
                                """.trimIndent(),
                        ),
                ),
            )
        val badReport = CorpusEvaluator.evaluate(weakParser, listOf(cases[1]))
        assertEquals(1, badReport.otpPromoFalsePositives)
    }
}
