package com.mizuq.addon.gmail

import com.mizuq.domain.model.ParseChannel
import com.mizuq.domain.model.ParseResult
import com.mizuq.domain.model.ParsedTxn
import com.mizuq.domain.parser.MessageParser
import com.mizuq.domain.parser.RuleBundle
import java.time.ZoneId

/** Sink receiving ONLY structured [ParsedTxn] fields — never raw bodies, headers, or credentials. */
fun interface ParsedEmailSink {
    fun ingest(
        txn: ParsedTxn,
        authVerified: Boolean,
    ): String
}

/** Counts-only sync result safe to display and log. */
data class AddonSyncReport(
    val scanned: Int = 0,
    val queuedOrInserted: Int = 0,
    val merged: Int = 0,
    val skipped: Int = 0,
    val rejectedSpoof: Int = 0,
    val maxInternalDateEpochSeconds: Long? = null,
)

/**
 * Orchestrates read-only bank email fetching, anti-spoofing checks, in-memory parsing,
 * and forwarding structured candidates to `com.mizuq.app`.
 */
class GmailSyncRunner(
    private val client: GmailApiClient,
    private val ruleBundle: RuleBundle,
    private val parser: MessageParser,
    private val sink: ParsedEmailSink,
) {
    fun sync(
        accessToken: String,
        checkpointEpochSeconds: Long?,
        zone: ZoneId,
    ): AddonSyncReport {
        val allowlisted = GmailQueryBuilder.collectAllowlistedSenders(ruleBundle)
        val query = GmailQueryBuilder.buildQuery(allowlisted, checkpointEpochSeconds) ?: return AddonSyncReport()
        val ids = client.listMessageIds(accessToken, query)
        var queued = 0
        var merged = 0
        var skipped = 0
        var rejectedSpoof = 0
        var maxDateSec = checkpointEpochSeconds ?: 0L

        for (id in ids) {
            val msg = client.getMessage(accessToken, id)
            val dateSec = msg.internalDateMillis / 1_000L
            if (dateSec > maxDateSec) maxDateSec = dateSec
            when (processMessage(msg, zone)) {
                MsgOutcome.QUEUED -> queued++
                MsgOutcome.MERGED -> merged++
                MsgOutcome.SKIPPED -> skipped++
                MsgOutcome.REJECTED_SPOOF -> rejectedSpoof++
            }
        }
        return AddonSyncReport(
            scanned = ids.size,
            queuedOrInserted = queued,
            merged = merged,
            skipped = skipped,
            rejectedSpoof = rejectedSpoof,
            maxInternalDateEpochSeconds = maxDateSec.takeIf { it > 0L },
        )
    }

    private fun processMessage(
        msg: GmailMessageData,
        zone: ZoneId,
    ): MsgOutcome {
        val isSpoofOrSpam =
            "SPAM" in msg.labelIds ||
                "TRASH" in msg.labelIds ||
                !parser.isAllowlistedSender(msg.fromHeader, ParseChannel.EMAIL) ||
                !GmailAuthHeaderChecker.isAcceptable(msg.authResultsHeaders)
        if (isSpoofOrSpam) return MsgOutcome.REJECTED_SPOOF

        val authVerified = GmailAuthHeaderChecker.hasExplicitPass(msg.authResultsHeaders)
        return when (
            val parsed =
                parser.parse(
                    sender = msg.fromHeader,
                    body = msg.plainTextBody,
                    receivedAtEpochMillis = msg.internalDateMillis,
                    channel = ParseChannel.EMAIL,
                    zone = zone,
                )
        ) {
            is ParseResult.Parsed -> {
                when (sink.ingest(parsed.transaction, authVerified)) {
                    "inserted", "pending", "flagged" -> MsgOutcome.QUEUED
                    "merged" -> MsgOutcome.MERGED
                    else -> MsgOutcome.SKIPPED
                }
            }

            is ParseResult.Ignored, ParseResult.Unrecognized -> {
                MsgOutcome.SKIPPED
            }
        }
    }

    private enum class MsgOutcome {
        QUEUED,
        MERGED,
        SKIPPED,
        REJECTED_SPOOF,
    }
}
