package com.mizuq.sms

import com.mizuq.domain.model.ParseChannel
import com.mizuq.domain.model.ParseResult
import com.mizuq.domain.model.SettingsKeys
import com.mizuq.domain.repository.IngestResult
import com.mizuq.domain.sms.SmsAllowlist
import java.time.ZoneId

/** Result classification returned by [SmsIngestionCoordinator] without carrying raw message text. */
enum class SmsIngestOutcome {
    PAUSED,
    NOT_ALLOWLISTED,
    IGNORED,
    UNRECOGNIZED,
    INSERTED,
    MERGED,
    FLAGGED_DUPLICATE,
    QUEUED_PENDING,
    SKIPPED,
}

/**
 * In-memory SMS ingestion pipeline enforcing pause state and sender allowlist before parsing.
 * Raw SMS text is never persisted, queued, or logged.
 */
class SmsIngestionCoordinator(
    private val runtime: SmsRuntimeDependencies,
) {
    suspend fun ingestMessage(
        sender: String,
        body: String,
        receivedAtMillis: Long,
        zone: ZoneId,
    ): SmsIngestOutcome {
        val paused = runtime.dataStore.settings.getBoolean(SettingsKeys.SMS_CAPTURE_PAUSED, defaultValue = false)
        if (paused) return SmsIngestOutcome.PAUSED

        val extraRaw = runtime.dataStore.settings.getString(SettingsKeys.SMS_ALLOWLIST_EXTRA)
        val extraSenders = SmsAllowlist.parseStoredExtras(extraRaw)
        if (!SmsAllowlist.isAllowed(sender, runtime.ruleBundle, extraSenders)) {
            return SmsIngestOutcome.NOT_ALLOWLISTED
        }

        val isBundled = SmsAllowlist.isBundledBankSender(sender, runtime.ruleBundle)
        return parseAndStore(sender, body, receivedAtMillis, zone, matchAllBanks = !isBundled)
    }

    internal suspend fun parseAndStoreAllowlisted(
        sender: String,
        body: String,
        receivedAtMillis: Long,
        zone: ZoneId,
        overrides: Map<String, com.mizuq.domain.model.CategoryId>,
        matchAllBanks: Boolean = false,
    ): SmsIngestOutcome = parseWithOverrides(sender, body, receivedAtMillis, zone, overrides, matchAllBanks)

    private suspend fun parseAndStore(
        sender: String,
        body: String,
        receivedAtMillis: Long,
        zone: ZoneId,
        matchAllBanks: Boolean,
    ): SmsIngestOutcome {
        val overrides =
            runtime.dataStore.categories
                .getAllOverrides()
                .associate { it.merchant to it.categoryId }
        return parseWithOverrides(sender, body, receivedAtMillis, zone, overrides, matchAllBanks)
    }

    private suspend fun parseWithOverrides(
        sender: String,
        body: String,
        receivedAtMillis: Long,
        zone: ZoneId,
        overrides: Map<String, com.mizuq.domain.model.CategoryId>,
        matchAllBanks: Boolean,
    ): SmsIngestOutcome {
        val parsed =
            when (
                val result =
                    runtime.parser.parse(
                        body = body,
                        sender = sender,
                        receivedAtEpochMillis = receivedAtMillis,
                        channel = ParseChannel.SMS,
                        zone = zone,
                        matchAllBanks = matchAllBanks,
                    )
            ) {
                is ParseResult.Parsed -> result.transaction
                is ParseResult.Ignored -> return SmsIngestOutcome.IGNORED
                ParseResult.Unrecognized -> return SmsIngestOutcome.UNRECOGNIZED
            }

        val normalizedMerchant = runtime.normalizer.normalize(parsed.merchantRaw)
        val category = runtime.categorizer.categorize(normalizedMerchant, parsed.merchantRaw, overrides)
        val ingestResult =
            runtime.dataStore.transactions.ingestParsed(
                parsed = parsed,
                normalizedMerchant = normalizedMerchant,
                resolvedCategoryId = category.categoryId,
                forceInbox = false,
                nowEpochMillis = System.currentTimeMillis(),
            )
        return when (ingestResult) {
            is IngestResult.Inserted -> SmsIngestOutcome.INSERTED
            is IngestResult.Merged -> SmsIngestOutcome.MERGED
            is IngestResult.FlaggedPossibleDuplicate -> SmsIngestOutcome.FLAGGED_DUPLICATE
            is IngestResult.QueuedPending -> SmsIngestOutcome.QUEUED_PENDING
            IngestResult.DuplicateSkipped, IngestResult.SuppressedSkipped -> SmsIngestOutcome.SKIPPED
        }
    }
}
