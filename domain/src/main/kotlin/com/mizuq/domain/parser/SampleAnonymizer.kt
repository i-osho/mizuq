/*
 * Pure in-memory message anonymizer for user-reviewed "report unparsed message" samples.
 * Never persists, logs, or transmits input text.
 */
package com.mizuq.domain.parser

import com.mizuq.domain.model.ParseChannel

/**
 * Redacts sensitive values (amounts, dates, account/card digits, references, phone numbers,
 * email addresses, and UPI handles) from a raw transaction alert so the user can review and
 * manually share an anonymized template sample.
 */
public object SampleAnonymizer {
    private val amountWithCurrencyRegex =
        Regex("""(?i)\b(Rs\.?|INR|₹)\s*[\d,]+(?:\.\d{1,2})?""")
    private val rupeeSymbolAmountRegex =
        Regex("""₹\s*[\d,]+(?:\.\d{1,2})?""")
    private val maskedAccountRegex =
        Regex("""(?i)\b(a/c|acct|account|card)(\s+(?:no\.?|ending|number))?(\s+)(?:X+|\*+)?(\d{3,16})\b""")
    private val standaloneMaskedRegex =
        Regex("""(?:\bX{2,}|[*]{2,})\d{3,10}\b""")
    private val emailRegex =
        Regex("""\b[A-Za-z0-9._%+\-]+@([A-Za-z0-9.\-]+\.[A-Za-z]{2,})\b""")
    private val upiHandleRegex =
        Regex("""\b[A-Za-z0-9._\-]{2,}@[A-Za-z]{2,}(?![A-Za-z]*\.)\b""")
    private val dateNumericRegex =
        Regex("""\b\d{1,4}[-/]\d{1,2}[-/]\d{2,4}\b""")
    private val dateAlphaRegex =
        Regex("""(?i)\b\d{1,2}[- ]?(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[- ]?\d{2,4}\b""")
    private val timeRegex =
        Regex("""\b\d{2}:\d{2}(?::\d{2})?\b""")
    private val longRefOrPhoneRegex =
        Regex("""\b\+?\d{6,18}\b""")
    private val otpWordRegex =
        Regex("""(?i)\b(otp|pin|mpin|cvv|code)(\s+(?:is|:)?\s*)\d{4,8}\b""")

    /**
     * Produces an anonymized, editable sample formatted like `testdata/sms/<bank>.txt`.
     * Callers must display the output to the user to review and scrub merchant/person names
     * before sharing.
     */
    public fun anonymize(
        sender: String,
        body: String,
        channel: ParseChannel,
    ): String {
        val cleanSender = sanitizeSender(sender, channel)
        val redacted = redactBody(body)
        return """
            === sample: anonymized_${channel.name.lowercase()}_01 ===
            sender: $cleanSender
            received_at: 2026-01-01T10:00:00+05:30
            $redacted
            """.trimIndent()
    }

    /** Redacts sensitive tokens inside [body] without altering structural template words. */
    public fun redactBody(body: String): String {
        var text = body.replace("\r\n", "\n").replace('\r', '\n').trim()
        text = emailRegex.replace(text) { m -> "redacted@${m.groupValues[1].lowercase()}" }
        text = upiHandleRegex.replace(text, "merchant@upi")
        text =
            maskedAccountRegex.replace(text) { m ->
                "${m.groupValues[1]}${m.groupValues[2]}${m.groupValues[3]}XX1234"
            }
        text = standaloneMaskedRegex.replace(text, "XX1234")
        text = amountWithCurrencyRegex.replace(text) { m -> "${m.groupValues[1]} 100.00" }
        text = rupeeSymbolAmountRegex.replace(text, "₹100.00")
        text = dateNumericRegex.replace(text, "01-01-26")
        text = dateAlphaRegex.replace(text, "01-Jan-26")
        text = timeRegex.replace(text, "10:00")
        text = otpWordRegex.replace(text) { m -> "${m.groupValues[1]}${m.groupValues[2]}0000" }
        text = longRefOrPhoneRegex.replace(text, "400000000001")
        return text
    }

    private fun sanitizeSender(
        sender: String,
        channel: ParseChannel,
    ): String {
        val trimmed = sender.trim()
        if (trimmed.isEmpty()) return "UNKNOWN"
        return when (channel) {
            ParseChannel.SMS -> {
                if (trimmed.all { it.isDigit() || it in "+ -" }) {
                    "REDACTED_SENDER"
                } else {
                    trimmed.uppercase()
                }
            }

            ParseChannel.EMAIL -> {
                emailRegex.replace(trimmed) { m -> "alerts@${m.groupValues[1].lowercase()}" }
            }
        }
    }
}
