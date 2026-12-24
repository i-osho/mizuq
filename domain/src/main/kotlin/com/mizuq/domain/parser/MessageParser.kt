/*
 * Deterministic, ReDoS-safe transaction message parser for SMS and email channels.
 */
package com.mizuq.domain.parser

import com.google.re2j.Matcher
import com.mizuq.domain.model.ParseChannel
import com.mizuq.domain.model.ParseResult
import com.mizuq.domain.model.ParsedTxn
import com.mizuq.domain.money.Money
import com.mizuq.domain.util.Hashing
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/**
 * Parses bank/UPI SMS and plain-text email messages against a compiled [RuleBundle].
 *
 * Pipeline:
 * 1. Reject layer (`_reject.toml`)
 * 2. Sender match (`sender_patterns` for SMS, literal `email_senders` for email)
 * 3. Template match (channel-filtered, in file order; first match wins)
 * 4. Field extraction and normalization (amount in paise, last-4 tail, merchant, reference, date, balance)
 * 5. Emit [ParseResult.Parsed], [ParseResult.Ignored], or [ParseResult.Unrecognized]
 *
 * Guaranteed never to throw on arbitrary input and never to guess on partial matches.
 */
public class MessageParser(
    private val bundle: RuleBundle,
) {
    /**
     * Parses a single message using the caller-provided [zone] for date normalization.
     */
    public fun parse(
        sender: String,
        body: String,
        receivedAtEpochMillis: Long,
        channel: ParseChannel,
        zone: ZoneId,
        matchAllBanks: Boolean = false,
    ): ParseResult {
        val normalizedBody = body.replace("\r\n", "\n").replace('\r', '\n').trim()
        val normalizedSender = sender.trim()
        if (normalizedBody.isEmpty() || normalizedSender.isEmpty()) return ParseResult.Unrecognized

        val rawTextHash = Hashing.sha256Hex(normalizedBody)

        // 1. Reject layer runs before sender matching so OTPs and promos never slip through.
        val rejectHit =
            bundle.rejectRules.firstOrNull { rule ->
                (rule.channel == null || rule.channel == channel) &&
                    rule.pattern.matcher(normalizedBody).find()
            }
        if (rejectHit != null) {
            return ParseResult.Ignored(rejectHit.reason)
        }

        // 2. Candidate banks selected strictly by sender ID pattern, literal email allowlist,
        //    or official Indian `.bank.in` domain (unless caller opted in for custom SMS header).
        val emailInfo =
            if (channel == ParseChannel.EMAIL) resolveEmailCandidates(normalizedSender) else null
        val candidates =
            when {
                matchAllBanks && channel == ParseChannel.SMS -> bundle.banks
                emailInfo != null -> emailInfo.banks
                else -> findMatchingBanks(normalizedSender, channel)
            }
        if (candidates.isEmpty()) {
            return ParseResult.Unrecognized
        }

        // 3 & 4. Try templates matching channel in file order; first valid extraction wins.
        val matched =
            candidates.firstNotNullOfOrNull { bank ->
                matchBankTemplates(
                    bank = bank,
                    overrideBankId = emailInfo?.overrideBankId,
                    normalizedBody = normalizedBody,
                    receivedAtEpochMillis = receivedAtEpochMillis,
                    channel = channel,
                    zone = zone,
                    rawTextHash = rawTextHash,
                )
            }
        return if (matched != null) ParseResult.Parsed(matched) else ParseResult.Unrecognized
    }

    private fun matchBankTemplates(
        bank: BankRuleSet,
        overrideBankId: String?,
        normalizedBody: String,
        receivedAtEpochMillis: Long,
        channel: ParseChannel,
        zone: ZoneId,
        rawTextHash: String,
    ): ParsedTxn? {
        val orderedTemplates =
            if (channel == ParseChannel.EMAIL) {
                bank.templates.filter { it.channel == ParseChannel.EMAIL } +
                    bank.templates.filter { it.channel == ParseChannel.SMS }
            } else {
                bank.templates.filter { it.channel == channel }
            }
        return orderedTemplates
            .asSequence()
            .firstNotNullOfOrNull { template ->
                val matcher = template.pattern.matcher(normalizedBody)
                if (matcher.find()) {
                    extractTransaction(
                        bankId = overrideBankId ?: bank.id,
                        template = template,
                        matcher = matcher,
                        normalizedBody = normalizedBody,
                        receivedAtEpochMillis = receivedAtEpochMillis,
                        channel = channel,
                        zone = zone,
                        rawTextHash = rawTextHash,
                    )
                } else {
                    null
                }
            }
    }

    /**
     * Checks whether [sender] matches any configured bank allowlist rule for [channel].
     */
    public fun isAllowlistedSender(
        sender: String,
        channel: ParseChannel,
    ): Boolean {
        val trimmed = sender.trim()
        if (trimmed.isEmpty()) return false
        return findMatchingBanks(trimmed, channel).isNotEmpty()
    }

    private fun findMatchingBanks(
        sender: String,
        channel: ParseChannel,
    ): List<BankRuleSet> =
        when (channel) {
            ParseChannel.SMS -> {
                val upper = sender.uppercase(Locale.ROOT)
                bundle.banks.filter { bank ->
                    bank.senderPatterns.any { pattern -> pattern.matcher(upper).matches() }
                }
            }

            ParseChannel.EMAIL -> {
                resolveEmailCandidates(sender)?.banks.orEmpty()
            }
        }

    private fun resolveEmailCandidates(sender: String): EmailCandidates? {
        val emailAddress = extractEmailAddress(sender) ?: return null
        val domain = emailAddress.substringAfter('@', missingDelimiterValue = "")
        val exact =
            bundle.banks.filter { bank ->
                emailAddress in bank.emailSenders || (domain.isNotEmpty() && domain in bank.emailSenders)
            }
        if (exact.isNotEmpty()) return EmailCandidates(banks = exact, overrideBankId = null)
        if (!isBankInDomain(domain)) return null

        val prefix = domain.removeSuffix(".bank.in").removeSuffix("bank.in")
        val byId = bundle.banks.filter { bank -> prefix.contains(bank.id, ignoreCase = true) }
        if (byId.isNotEmpty()) return EmailCandidates(banks = byId, overrideBankId = null)

        val derivedLabel =
            prefix
                .substringAfterLast('.')
                .removeSuffix("bank")
                .trim()
                .lowercase(Locale.ROOT)
                .takeIf { it.isNotEmpty() }
        return EmailCandidates(banks = bundle.banks, overrideBankId = derivedLabel)
    }

    private fun isBankInDomain(domain: String): Boolean = domain == "bank.in" || domain.endsWith(".bank.in")

    private data class EmailCandidates(
        val banks: List<BankRuleSet>,
        val overrideBankId: String?,
    )

    private fun extractTransaction(
        bankId: String,
        template: BankTemplate,
        matcher: Matcher,
        normalizedBody: String,
        receivedAtEpochMillis: Long,
        channel: ParseChannel,
        zone: ZoneId,
        rawTextHash: String,
    ): ParsedTxn? {
        val amountRaw = matcher.safeGroup(template.captureGroups, "amount") ?: return null
        val amountPaise = Money.parsePaise(amountRaw) ?: return null
        if (amountPaise <= 0L) return null

        val accountRaw = matcher.safeGroup(template.captureGroups, "account")
        val accountTail = extractAccountTail(accountRaw)

        val merchantRaw = matcher.safeGroup(template.captureGroups, "merchant")?.let(::cleanMerchantRaw)
        val reference = matcher.safeGroup(template.captureGroups, "ref")?.trim()?.takeIf { it.isNotEmpty() }
        val balancePaise = matcher.safeGroup(template.captureGroups, "balance")?.let(Money::parsePaise)

        val dateRaw = matcher.safeGroup(template.captureGroups, "date")?.trim()
        val occurredAt =
            resolveOccurredAt(
                dateRaw = dateRaw,
                formatters = template.dateFormatters,
                receivedAtEpochMillis = receivedAtEpochMillis,
                zone = zone,
            )

        val isCreditCard =
            normalizedBody.contains("credit card", ignoreCase = true) ||
                normalizedBody.contains("creditcard", ignoreCase = true) ||
                normalizedBody.contains("credit-card", ignoreCase = true)
        return ParsedTxn(
            direction = template.direction,
            amountPaise = amountPaise,
            occurredAt = occurredAt,
            bank = bankId,
            accountTail = accountTail,
            merchantRaw = merchantRaw,
            reference = reference,
            balancePaise = balancePaise,
            rawTextHash = rawTextHash,
            source = channel.toSource(),
            isCreditCard = isCreditCard,
        )
    }

    private fun resolveOccurredAt(
        dateRaw: String?,
        formatters: List<DateTimeFormatter>,
        receivedAtEpochMillis: Long,
        zone: ZoneId,
    ): Long {
        if (dateRaw.isNullOrBlank() || formatters.isEmpty()) return receivedAtEpochMillis
        val candidate = normalizeDateText(dateRaw)
        val receivedLocalDate = Instant.ofEpochMilli(receivedAtEpochMillis).atZone(zone).toLocalDate()

        for (formatter in formatters) {
            val parsedDateTime = tryParseLocalDateTime(candidate, formatter)
            if (parsedDateTime != null) {
                return parsedDateTime.atZone(zone).toInstant().toEpochMilli()
            }
            val parsedDate = tryParseLocalDate(candidate, formatter)
            if (parsedDate != null) {
                // Keep the actual message time when the message date matches today's received date.
                return if (parsedDate == receivedLocalDate) {
                    receivedAtEpochMillis
                } else {
                    parsedDate.atStartOfDay(zone).toInstant().toEpochMilli()
                }
            }
        }
        return receivedAtEpochMillis
    }

    private fun normalizeDateText(raw: String): String {
        // Title-case alphabetic month tokens so e.g. "20DEC26" or "20-dec-26" parse with Locale.ENGLISH.
        val out = StringBuilder(raw.length)
        var prevWasLetter = false
        for (ch in raw.trim()) {
            val mapped =
                if (ch.isLetter()) {
                    if (prevWasLetter) ch.lowercaseChar() else ch.uppercaseChar()
                } else {
                    ch
                }
            prevWasLetter = ch.isLetter()
            out.append(mapped)
        }
        return out.toString()
    }

    private fun tryParseLocalDateTime(
        text: String,
        formatter: DateTimeFormatter,
    ): LocalDateTime? =
        try {
            LocalDateTime.parse(text, formatter)
        } catch (_: DateTimeParseException) {
            null
        }

    private fun tryParseLocalDate(
        text: String,
        formatter: DateTimeFormatter,
    ): LocalDate? =
        try {
            LocalDate.parse(text, formatter)
        } catch (_: DateTimeParseException) {
            null
        }

    private fun extractAccountTail(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val digits = raw.filter { it in '0'..'9' }
        return if (digits.length >= 4) digits.takeLast(4) else null
    }

    private fun cleanMerchantRaw(raw: String): String? {
        val collapsed = raw.trim().replace(whitespaceCollapseRegex, " ")
        val trimmed = collapsed.trimEnd('.', ',', ';', ':', '-', ' ')
        return trimmed.takeIf { it.isNotEmpty() }
    }

    private fun extractEmailAddress(fromHeader: String): String? {
        val trimmed = fromHeader.trim()
        val angleStart = trimmed.lastIndexOf('<')
        val angleEnd = trimmed.lastIndexOf('>')
        val candidate =
            if (angleStart != -1 && angleEnd > angleStart) {
                trimmed.substring(angleStart + 1, angleEnd).trim()
            } else {
                trimmed
            }
        val lower = candidate.lowercase(Locale.ROOT)
        return lower.takeIf { it.contains('@') && !it.contains(' ') }
    }

    private fun Matcher.safeGroup(
        declaredGroups: Set<String>,
        name: String,
    ): String? =
        if (name in declaredGroups) {
            try {
                group(name)
            } catch (_: IllegalArgumentException) {
                null
            }
        } else {
            null
        }

    private companion object {
        val whitespaceCollapseRegex = Regex("""\s+""")
    }
}
