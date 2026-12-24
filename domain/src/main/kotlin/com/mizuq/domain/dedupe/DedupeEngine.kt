/*
 * Pure deduplication and conservative merge rules for automatic and manual transactions.
 */
package com.mizuq.domain.dedupe

import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.Source
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxKind
import kotlin.math.abs

/** Incoming automatic candidate metadata used during deduplication checks. */
public data class IncomingCandidate(
    public val accountId: String?,
    public val kind: TxKind,
    public val amountPaise: Long,
    public val occurredAt: Long,
    public val dedupeKey: String?,
    public val rawTextHash: String?,
    public val merchantRaw: String?,
    public val merchant: String?,
    public val categoryId: String?,
)

/** Outcome of comparing an incoming automatic message against existing ledger records. */
public sealed interface DedupeMatch {
    /** Exact duplicate (`rawTextHash` already exists); skip without modifying anything. */
    public data class ExactDuplicate(
        public val existing: Transaction,
    ) : DedupeMatch

    /** Matches an automatic transaction by reference or fallback window; merge safely. */
    public data class MergeInto(
        public val existing: Transaction,
    ) : DedupeMatch

    /** Resembles a manual entry; store with `possibleDuplicateOf` rather than silently merging. */
    public data class PossibleDuplicateOfManual(
        public val manual: Transaction,
    ) : DedupeMatch

    /** No duplicate detected; safe to insert as a new transaction. */
    public data object InsertNew : DedupeMatch
}

/**
 * Pure deduplication engine implementing the rules from AGENTS.md Section 8.
 */
public object DedupeEngine {
    /** Fallback match window when no reference (`dedupeKey`) is present: 5 minutes. */
    public const val FALLBACK_WINDOW_MILLIS: Long = 5L * 60L * 1000L

    /** Manual duplicate detection window: 24 hours. */
    public const val MANUAL_DUPLICATE_WINDOW_MILLIS: Long = 24L * 60L * 60L * 1000L

    /** Minimum Jaccard token similarity required for reference-less fallback merges. */
    public const val MIN_MERCHANT_SIMILARITY: Double = 0.6

    private val tokenSplitRegex = Regex("""[^a-z0-9]+""")

    /**
     * Returns true if either [rawTextHash] or [dedupeKey] appears in [suppressedKeys].
     */
    public fun isSuppressed(
        rawTextHash: String?,
        dedupeKey: String?,
        suppressedKeys: Set<String>,
    ): Boolean =
        (!rawTextHash.isNullOrBlank() && rawTextHash in suppressedKeys) ||
            (!dedupeKey.isNullOrBlank() && dedupeKey in suppressedKeys)

    /**
     * Evaluates [incoming] against candidate existing [Transaction]s in priority order:
     * 1. Exact `rawTextHash` match.
     * 2. Matching `dedupeKey` (never silently merges into a `MANUAL` transaction).
     * 3. Fallback (no shared reference): same amount, kind, account, within 5 min, similar merchant.
     * 4. Resembles a `MANUAL` transaction (same account, kind, amount, within 24 hours).
     */
    public fun findMatch(
        incoming: IncomingCandidate,
        candidates: List<Transaction>,
    ): DedupeMatch {
        val exact = findExactHash(incoming, candidates)
        val byRef = findByDedupeKey(incoming, candidates)
        val byFallback = findByFallbackWindow(incoming, candidates)
        val nearManual = findNearManual(incoming, candidates)
        return exact ?: byRef ?: byFallback ?: nearManual ?: DedupeMatch.InsertNew
    }

    /**
     * Merges an automatic [incoming] candidate into an existing non-manual [existing] transaction.
     *
     * Rules:
     * - Keeps the earliest [Transaction.occurredAt].
     * - Fills empty fields only (`dedupeKey`, `merchantRaw`, `merchant`, `categoryId`, `rawTextHash`).
     * - Never overwrites already-populated fields or user-edited fields.
     */
    public fun mergeIntoExisting(
        existing: Transaction,
        incoming: IncomingCandidate,
        nowEpochMillis: Long,
    ): Transaction {
        require(existing.source != Source.MANUAL) {
            "Manual transactions must never be silently merged."
        }
        val earliestOccurredAt = minOf(existing.occurredAt, incoming.occurredAt)
        val newDedupeKey = existing.dedupeKey ?: incoming.dedupeKey?.takeIf { it.isNotBlank() }
        val newRawHash = existing.rawTextHash ?: incoming.rawTextHash?.takeIf { it.isNotBlank() }

        val newMerchantRaw: String?
        val newMerchant: String?
        val newCategoryId: CategoryId?
        if (existing.userEdited) {
            newMerchantRaw = existing.merchantRaw
            newMerchant = existing.merchant
            newCategoryId = existing.categoryId
        } else {
            newMerchantRaw = existing.merchantRaw ?: incoming.merchantRaw?.takeIf { it.isNotBlank() }
            newMerchant = existing.merchant ?: incoming.merchant?.takeIf { it.isNotBlank() }
            newCategoryId = existing.categoryId ?: incoming.categoryId?.let(::CategoryId)
        }

        return existing.copy(
            occurredAt = earliestOccurredAt,
            dedupeKey = newDedupeKey,
            rawTextHash = newRawHash,
            merchantRaw = newMerchantRaw,
            merchant = newMerchant,
            categoryId = newCategoryId,
            updatedAt = maxOf(existing.updatedAt, nowEpochMillis),
        )
    }

    /**
     * Computes deterministic Jaccard token similarity between two merchant strings in `[0.0, 1.0]`.
     */
    public fun merchantSimilarity(
        first: String?,
        second: String?,
    ): Double {
        val a = tokenize(first)
        val b = tokenize(second)
        return when {
            a.isEmpty() && b.isEmpty() -> {
                1.0
            }

            a.isEmpty() || b.isEmpty() -> {
                0.0
            }

            else -> {
                val intersection = a.intersect(b).size
                val union = a.union(b).size
                intersection.toDouble() / union.toDouble()
            }
        }
    }

    private fun findExactHash(
        incoming: IncomingCandidate,
        candidates: List<Transaction>,
    ): DedupeMatch? {
        val hash = incoming.rawTextHash?.takeIf { it.isNotBlank() } ?: return null
        return candidates.firstOrNull { it.rawTextHash == hash }?.let(DedupeMatch::ExactDuplicate)
    }

    private fun findByDedupeKey(
        incoming: IncomingCandidate,
        candidates: List<Transaction>,
    ): DedupeMatch? {
        val key = incoming.dedupeKey?.takeIf { it.isNotBlank() } ?: return null
        val match = candidates.firstOrNull { it.dedupeKey == key } ?: return null
        return if (match.source == Source.MANUAL) {
            DedupeMatch.PossibleDuplicateOfManual(match)
        } else {
            DedupeMatch.MergeInto(match)
        }
    }

    private fun findByFallbackWindow(
        incoming: IncomingCandidate,
        candidates: List<Transaction>,
    ): DedupeMatch? {
        val match =
            candidates.firstOrNull { existing ->
                val sameAccount = incoming.accountId == null || existing.accountId.value == incoming.accountId
                val withinWindow = abs(existing.occurredAt - incoming.occurredAt) <= FALLBACK_WINDOW_MILLIS
                val differentRefs =
                    !incoming.dedupeKey.isNullOrBlank() &&
                        !existing.dedupeKey.isNullOrBlank() &&
                        incoming.dedupeKey != existing.dedupeKey
                val similarMerchant =
                    merchantSimilarity(
                        existing.merchant ?: existing.merchantRaw,
                        incoming.merchant ?: incoming.merchantRaw,
                    ) >= MIN_MERCHANT_SIMILARITY
                sameAccount &&
                    !differentRefs &&
                    existing.kind == incoming.kind &&
                    existing.amountPaise == incoming.amountPaise &&
                    withinWindow &&
                    similarMerchant
            } ?: return null
        return if (match.source == Source.MANUAL) {
            DedupeMatch.PossibleDuplicateOfManual(match)
        } else {
            DedupeMatch.MergeInto(match)
        }
    }

    private fun findNearManual(
        incoming: IncomingCandidate,
        candidates: List<Transaction>,
    ): DedupeMatch? {
        val acctId = incoming.accountId ?: return null
        return candidates
            .firstOrNull { existing ->
                existing.source == Source.MANUAL &&
                    existing.accountId.value == acctId &&
                    existing.kind == incoming.kind &&
                    existing.amountPaise == incoming.amountPaise &&
                    abs(existing.occurredAt - incoming.occurredAt) <= MANUAL_DUPLICATE_WINDOW_MILLIS
            }?.let(DedupeMatch::PossibleDuplicateOfManual)
    }

    private fun tokenize(value: String?): Set<String> {
        if (value.isNullOrBlank()) return emptySet()
        return value
            .lowercase(java.util.Locale.ROOT)
            .split(tokenSplitRegex)
            .filter { it.isNotEmpty() }
            .toSet()
    }
}
