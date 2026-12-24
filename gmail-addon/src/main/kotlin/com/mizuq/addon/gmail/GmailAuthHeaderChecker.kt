package com.mizuq.addon.gmail

import java.util.Locale

/**
 * Anti-spoofing check on the Gmail `Authentication-Results` header.
 * Rejects messages where SPF, DKIM, or DMARC explicitly failed. Messages without the header
 * are still routed Inbox-first by the main app.
 */
object GmailAuthHeaderChecker {
    private val failRegex = Regex("""\b(?:spf|dkim|dmarc)\s*=\s*(?:fail|softfail|permerror)\b""")
    private val passRegex = Regex("""\b(?:spf|dkim|dmarc)\s*=\s*pass\b""")

    fun isAcceptable(authResultsHeaders: List<String>): Boolean =
        authResultsHeaders.none { header ->
            failRegex.containsMatchIn(header.lowercase(Locale.ROOT))
        }

    /** True when authentication passed with no failures and at least one explicit SPF/DKIM/DMARC `pass`. */
    fun hasExplicitPass(authResultsHeaders: List<String>): Boolean =
        isAcceptable(authResultsHeaders) &&
            authResultsHeaders.any { header ->
                passRegex.containsMatchIn(header.lowercase(Locale.ROOT))
            }
}
