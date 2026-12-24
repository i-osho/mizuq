package com.mizuq.addon.gmail

import com.mizuq.domain.parser.RuleBundle
import java.util.Locale

/**
 * Builds strict Gmail search queries restricted to allowlisted bank `email_senders`,
 * excluding spam and trash, with a 1-day overlap on the checkpoint epoch.
 */
object GmailQueryBuilder {
    const val BANK_IN_DOMAIN = "bank.in"
    private const val ONE_DAY_SECONDS = 86_400L

    fun collectAllowlistedSenders(bundle: RuleBundle): List<String> =
        (bundle.banks.flatMap { it.emailSenders } + BANK_IN_DOMAIN)
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() && !it.contains(' ') && !it.contains(')') }
            .distinct()
            .sorted()

    fun buildQuery(
        allowlistedSenders: List<String>,
        checkpointEpochSeconds: Long?,
    ): String? {
        if (allowlistedSenders.isEmpty()) return null
        val fromClause = allowlistedSenders.joinToString(separator = " OR ")
        val afterClause =
            checkpointEpochSeconds
                ?.takeIf { it > 0L }
                ?.let { " after:${(it - ONE_DAY_SECONDS).coerceAtLeast(0L)}" }
                .orEmpty()
        return "from:($fromClause)$afterClause -in:spam -in:trash"
    }
}
