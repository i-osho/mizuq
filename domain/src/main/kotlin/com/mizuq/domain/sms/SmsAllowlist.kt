/*
 * Pure sender allowlist matching for automatic SMS capture.
 * Personal senders are never allowed, parsed, logged, or stored.
 */
package com.mizuq.domain.sms

import com.mizuq.domain.parser.RuleBundle
import java.util.Locale

/** Matches incoming SMS sender IDs against bundled bank patterns and user-added literal headers. */
public object SmsAllowlist {
    private val customSenderRegex = Regex("^[A-Za-z0-9-]{3,16}$")
    private val dltHeaderRegex = Regex("^[A-Z]{2}-([A-Z0-9]{3,10})(?:-[A-Z0-9]+)?$")

    /**
     * Returns `true` if [sender] matches any bundled bank pattern in [bundle] or any custom header
     * in [extraSenders]. Always returns `false` for blank senders or non-matching personal numbers.
     */
    public fun isAllowed(
        sender: String?,
        bundle: RuleBundle,
        extraSenders: Set<String> = emptySet(),
    ): Boolean {
        if (isBundledBankSender(sender, bundle)) return true
        val cleaned = sender?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return false
        if (extraSenders.isEmpty()) return false

        val normalizedExtras = extraSenders.mapNotNull(::normalizeCustomSender).toSet()
        if (cleaned in normalizedExtras) return true
        val coreHeader = dltHeaderRegex.matchEntire(cleaned)?.groupValues?.getOrNull(1)
        return coreHeader != null && coreHeader in normalizedExtras
    }

    /**
     * Returns `true` only if [sender] matches one of the bundled bank patterns in [bundle].
     */
    public fun isBundledBankSender(
        sender: String?,
        bundle: RuleBundle,
    ): Boolean = matchingBankId(sender, bundle) != null

    /**
     * Returns the first bundled bank rule ID matching [sender], or `null` if none matches.
     */
    public fun matchingBankId(
        sender: String?,
        bundle: RuleBundle,
    ): String? {
        val cleaned = sender?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        return bundle.banks
            .firstOrNull { bank -> bank.senderPatterns.any { pattern -> pattern.matcher(cleaned).matches() } }
            ?.id
    }

    /**
     * Parses a persisted comma/newline-delimited custom allowlist string into normalized sender headers.
     */
    public fun parseStoredExtras(raw: String?): Set<String> =
        raw
            ?.split(',', '\n', ';')
            ?.mapNotNull(::normalizeCustomSender)
            ?.toSet()
            .orEmpty()

    /** Serializes custom sender headers deterministically for `settings` storage. */
    public fun serializeExtras(senders: Set<String>): String =
        senders
            .mapNotNull(::normalizeCustomSender)
            .distinct()
            .sorted()
            .joinToString(",")

    /**
     * Normalizes a user-supplied custom SMS sender header (3–16 alphanumeric/hyphen chars containing
     * at least one letter, preventing accidental entry of raw personal phone numbers).
     */
    public fun normalizeCustomSender(raw: String): String? {
        val upper = raw.trim().uppercase(Locale.ROOT)
        val valid = customSenderRegex.matches(upper) && upper.any { it in 'A'..'Z' }
        return if (valid) upper else null
    }
}
