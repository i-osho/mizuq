package com.mizuq.tools

import com.mizuq.domain.model.ParseChannel
import com.mizuq.domain.model.ParseResult
import com.mizuq.domain.model.ParsedTxn
import com.mizuq.domain.parser.MessageParser
import java.time.ZoneId
import java.util.Locale

/**
 * Evaluates a [MessageParser] against a list of [CorpusCase]s and reports accuracy metrics.
 */
object CorpusEvaluator {
    private val otpPromoHints = setOf("otp", "promo")

    fun evaluate(
        parser: MessageParser,
        cases: List<CorpusCase>,
        zone: ZoneId = ZoneId.of("Asia/Kolkata"),
    ): EvalReport {
        val grouped = cases.groupBy { it.sample.suite }.toSortedMap()
        val suiteStats = mutableListOf<SuiteStats>()
        val mismatches = mutableListOf<CaseMismatch>()

        for ((suite, suiteCases) in grouped) {
            var correct = 0
            var otpPromoFp = 0

            for (case in suiteCases) {
                val actual =
                    parser.parse(
                        sender = case.sample.sender,
                        body = case.sample.body,
                        receivedAtEpochMillis = case.sample.receivedAtEpochMillis,
                        channel = ParseChannel.SMS,
                        zone = zone,
                    )
                val mismatch = compareOutcome(case.expected, actual)
                if (mismatch == null) {
                    correct++
                } else {
                    mismatches += CaseMismatch(suite = suite, sampleId = case.sample.id, reason = mismatch)
                    if (actual is ParseResult.Parsed && case.expected.categoryHint in otpPromoHints) {
                        otpPromoFp++
                    }
                }
            }
            suiteStats +=
                SuiteStats(
                    suite = suite,
                    total = suiteCases.size,
                    correct = correct,
                    otpPromoFalsePositives = otpPromoFp,
                )
        }

        return EvalReport(suiteStats = suiteStats, mismatches = mismatches)
    }

    fun formatReport(report: EvalReport): String =
        buildString {
            appendLine("Parser Corpus Evaluation")
            appendLine("========================")
            appendLine(
                String.format(
                    Locale.ROOT,
                    "%-14s %6s %8s %9s %8s",
                    "Suite",
                    "Total",
                    "Correct",
                    "Accuracy",
                    "OTP/P FP",
                ),
            )
            for (stat in report.suiteStats) {
                appendLine(
                    String.format(
                        Locale.ROOT,
                        "%-14s %6d %8d %8.1f%% %8d",
                        stat.suite,
                        stat.total,
                        stat.correct,
                        stat.accuracyPct,
                        stat.otpPromoFalsePositives,
                    ),
                )
            }
            appendLine("------------------------")
            appendLine(
                String.format(
                    Locale.ROOT,
                    "%-14s %6d %8d %8.1f%% %8d",
                    "OVERALL",
                    report.total,
                    report.correct,
                    report.accuracyPct,
                    report.otpPromoFalsePositives,
                ),
            )
            if (report.mismatches.isNotEmpty()) {
                appendLine()
                appendLine("Mismatches:")
                for (m in report.mismatches) {
                    appendLine("  [${m.suite}/${m.sampleId}] ${m.reason}")
                }
            }
        }

    private fun compareOutcome(
        expected: ExpectedOutcome,
        actual: ParseResult,
    ): String? =
        when (expected.outcome.uppercase(Locale.ROOT)) {
            "PARSED" -> {
                if (actual !is ParseResult.Parsed) {
                    "expected PARSED, got $actual"
                } else {
                    compareParsedFields(expected, actual.transaction)
                }
            }

            "IGNORED" -> {
                if (actual is ParseResult.Ignored) {
                    null
                } else {
                    "expected IGNORED (${expected.categoryHint ?: "any"}), got $actual"
                }
            }

            "UNRECOGNIZED" -> {
                if (actual is ParseResult.Unrecognized) {
                    null
                } else {
                    "expected UNRECOGNIZED, got $actual"
                }
            }

            else -> {
                "unknown expected outcome '${expected.outcome}'"
            }
        }

    private fun compareParsedFields(
        expected: ExpectedOutcome,
        actual: ParsedTxn,
    ): String? {
        val diffs = mutableListOf<String>()
        if (expected.direction != actual.direction) {
            diffs += "direction expected=${expected.direction} actual=${actual.direction}"
        }
        if (expected.amountPaise != actual.amountPaise) {
            diffs += "amountPaise expected=${expected.amountPaise} actual=${actual.amountPaise}"
        }
        if (expected.bank != actual.bank) {
            diffs += "bank expected=${expected.bank} actual=${actual.bank}"
        }
        if (expected.accountTail != actual.accountTail) {
            diffs += "accountTail expected=${expected.accountTail} actual=${actual.accountTail}"
        }
        if (expected.merchantRaw != actual.merchantRaw) {
            diffs += "merchantRaw expected='${expected.merchantRaw}' actual='${actual.merchantRaw}'"
        }
        if (expected.reference != actual.reference) {
            diffs += "reference expected=${expected.reference} actual=${actual.reference}"
        }
        if (expected.balancePaise != actual.balancePaise) {
            diffs += "balancePaise expected=${expected.balancePaise} actual=${actual.balancePaise}"
        }
        return if (diffs.isEmpty()) null else diffs.joinToString("; ")
    }
}
