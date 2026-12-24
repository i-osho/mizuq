package com.mizuq.tools

import com.mizuq.domain.model.Direction
import kotlinx.serialization.Serializable

/** Single anonymized SMS sample loaded from `testdata/sms/<suite>.txt`. */
data class CorpusSample(
    val id: String,
    val suite: String,
    val sender: String,
    val receivedAtEpochMillis: Long,
    val body: String,
)

/** Expected parser outcome loaded from `testdata/sms/<suite>.expected.json`. */
@Serializable
data class ExpectedOutcome(
    val id: String,
    val outcome: String,
    val direction: Direction? = null,
    val amountPaise: Long? = null,
    val bank: String? = null,
    val accountTail: String? = null,
    val merchantRaw: String? = null,
    val reference: String? = null,
    val balancePaise: Long? = null,
    val categoryHint: String? = null,
)

/** Paired corpus entry ready for evaluation. */
data class CorpusCase(
    val sample: CorpusSample,
    val expected: ExpectedOutcome,
)

/** Details of a single mismatched corpus sample. */
data class CaseMismatch(
    val suite: String,
    val sampleId: String,
    val reason: String,
)

/** Per-suite evaluation summary. */
data class SuiteStats(
    val suite: String,
    val total: Int,
    val correct: Int,
    val otpPromoFalsePositives: Int,
) {
    val accuracyPct: Double
        get() = if (total == 0) 100.0 else (correct.toDouble() / total.toDouble()) * 100.0
}

/** Complete corpus evaluation report across all suites. */
data class EvalReport(
    val suiteStats: List<SuiteStats>,
    val mismatches: List<CaseMismatch>,
) {
    val total: Int get() = suiteStats.sumOf { it.total }
    val correct: Int get() = suiteStats.sumOf { it.correct }
    val otpPromoFalsePositives: Int get() = suiteStats.sumOf { it.otpPromoFalsePositives }
    val accuracyPct: Double
        get() = if (total == 0) 0.0 else (correct.toDouble() / total.toDouble()) * 100.0
}
