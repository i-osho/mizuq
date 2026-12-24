package com.mizuq.sms

import android.content.Context
import android.provider.Telephony
import android.util.Log
import com.mizuq.domain.model.MetaKeys
import com.mizuq.domain.model.SettingsKeys
import com.mizuq.domain.sms.SmsAllowlist
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.time.ZoneId

/** Privacy-safe integer counts per bundled bank ID (or `"custom"` for user-added headers). */
data class BankScanCounts(
    val matched: Int = 0,
    val addedOrMerged: Int = 0,
    val pending: Int = 0,
    val ignored: Int = 0,
    val unrecognized: Int = 0,
    val duplicates: Int = 0,
)

/** Progress and summary counts for an SMS inbox scan (never contains message text or sender names). */
data class SmsScanProgress(
    val scanned: Int = 0,
    val allowlisted: Int = 0,
    val inserted: Int = 0,
    val merged: Int = 0,
    val pending: Int = 0,
    val ignored: Int = 0,
    val unrecognized: Int = 0,
    val duplicates: Int = 0,
    val byBank: Map<String, BankScanCounts> = emptyMap(),
    val isComplete: Boolean = false,
) {
    val skipped: Int get() = ignored + unrecognized + duplicates
}

/**
 * Batched, idempotent SMS inbox importer and reconciler.
 * Checks the sender allowlist on `ADDRESS` before reading `BODY` so personal messages are never read.
 */
class SmsInboxImporter(
    private val context: Context,
    private val runtime: SmsRuntimeDependencies,
) {
    suspend fun scanInbox(
        fullImport: Boolean,
        batchSize: Int = DEFAULT_BATCH_SIZE,
        onProgress: (SmsScanProgress) -> Unit = {},
    ): SmsScanProgress {
        if (!SmsPermissionHelper.hasReadSmsPermission(context)) {
            return SmsScanProgress(isComplete = true)
        }
        val paused = runtime.dataStore.settings.getBoolean(SettingsKeys.SMS_CAPTURE_PAUSED, defaultValue = false)
        if (paused) return SmsScanProgress(isComplete = true)

        val extraRaw = runtime.dataStore.settings.getString(SettingsKeys.SMS_ALLOWLIST_EXTRA)
        val extraSenders = SmsAllowlist.parseStoredExtras(extraRaw)
        val overrides =
            runtime.dataStore.categories
                .getAllOverrides()
                .associate { it.merchant to it.categoryId }
        val checkpointMillis =
            if (fullImport) {
                0L
            } else {
                val saved =
                    runtime.dataStore.meta
                        .getValue(MetaKeys.LAST_SMS_SCAN_CHECKPOINT)
                        ?.toLongOrNull() ?: 0L
                (saved - CHECKPOINT_OVERLAP_MILLIS).coerceAtLeast(0L)
            }

        val coordinator = SmsIngestionCoordinator(runtime)
        val zone = ZoneId.systemDefault()
        val counters = ScanCounters(maxSeenDate = checkpointMillis)

        queryAndProcess(
            sinceMillis = checkpointMillis,
            extraSenders = extraSenders,
            overrides = overrides,
            coordinator = coordinator,
            zone = zone,
            batchSize = batchSize,
            counters = counters,
            onProgress = onProgress,
        )

        if (counters.maxSeenDate > 0L) {
            runtime.dataStore.meta.setValue(MetaKeys.LAST_SMS_SCAN_CHECKPOINT, counters.maxSeenDate.toString())
        }
        val finalProgress = counters.snapshot(isComplete = true)
        Log.d(
            TAG,
            "sms_scan full=$fullImport scanned=${finalProgress.scanned} allowlisted=${finalProgress.allowlisted}",
        )
        onProgress(finalProgress)
        return finalProgress
    }

    private suspend fun queryAndProcess(
        sinceMillis: Long,
        extraSenders: Set<String>,
        overrides: Map<String, com.mizuq.domain.model.CategoryId>,
        coordinator: SmsIngestionCoordinator,
        zone: ZoneId,
        batchSize: Int,
        counters: ScanCounters,
        onProgress: (SmsScanProgress) -> Unit,
    ) {
        val projection =
            arrayOf(
                Telephony.Sms.Inbox._ID,
                Telephony.Sms.Inbox.ADDRESS,
                Telephony.Sms.Inbox.DATE,
                Telephony.Sms.Inbox.BODY,
            )
        val selection = if (sinceMillis > 0L) "${Telephony.Sms.Inbox.DATE} >= ?" else null
        val selectionArgs = if (sinceMillis > 0L) arrayOf(sinceMillis.toString()) else null
        context.contentResolver
            .query(
                Telephony.Sms.Inbox.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${Telephony.Sms.Inbox.DATE} ASC",
            )?.use { cursor ->
                val addressIdx = cursor.getColumnIndex(Telephony.Sms.Inbox.ADDRESS)
                val dateIdx = cursor.getColumnIndex(Telephony.Sms.Inbox.DATE)
                val bodyIdx = cursor.getColumnIndex(Telephony.Sms.Inbox.BODY)
                while (cursor.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    counters.scanned++
                    val dateMillis = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                    if (dateMillis > counters.maxSeenDate) counters.maxSeenDate = dateMillis

                    val sender = if (addressIdx >= 0) cursor.getString(addressIdx) else null
                    if (SmsAllowlist.isAllowed(sender, runtime.ruleBundle, extraSenders)) {
                        counters.allowlisted++
                        val bankId = SmsAllowlist.matchingBankId(sender, runtime.ruleBundle)
                        val body = if (bodyIdx >= 0) cursor.getString(bodyIdx).orEmpty() else ""
                        val outcome =
                            coordinator.parseAndStoreAllowlisted(
                                sender = sender.orEmpty(),
                                body = body,
                                receivedAtMillis = dateMillis,
                                zone = zone,
                                overrides = overrides,
                                matchAllBanks = bankId == null,
                            )
                        counters.record(bankId ?: "custom", outcome)
                    }
                    if (counters.scanned % batchSize == 0) {
                        onProgress(counters.snapshot(isComplete = false))
                    }
                }
            }
    }

    private class ScanCounters(
        var maxSeenDate: Long,
        var scanned: Int = 0,
        var allowlisted: Int = 0,
        var inserted: Int = 0,
        var merged: Int = 0,
        var pending: Int = 0,
        var ignored: Int = 0,
        var unrecognized: Int = 0,
        var duplicates: Int = 0,
        private val bankMap: MutableMap<String, BankScanCounts> = sortedMapOf(),
    ) {
        fun record(
            bankKey: String,
            outcome: SmsIngestOutcome,
        ) {
            val prev = bankMap[bankKey] ?: BankScanCounts()
            val updated =
                when (outcome) {
                    SmsIngestOutcome.INSERTED, SmsIngestOutcome.FLAGGED_DUPLICATE -> {
                        inserted++
                        prev.copy(matched = prev.matched + 1, addedOrMerged = prev.addedOrMerged + 1)
                    }

                    SmsIngestOutcome.MERGED -> {
                        merged++
                        prev.copy(matched = prev.matched + 1, addedOrMerged = prev.addedOrMerged + 1)
                    }

                    SmsIngestOutcome.QUEUED_PENDING -> {
                        pending++
                        prev.copy(matched = prev.matched + 1, pending = prev.pending + 1)
                    }

                    SmsIngestOutcome.IGNORED -> {
                        ignored++
                        prev.copy(matched = prev.matched + 1, ignored = prev.ignored + 1)
                    }

                    SmsIngestOutcome.UNRECOGNIZED -> {
                        unrecognized++
                        prev.copy(matched = prev.matched + 1, unrecognized = prev.unrecognized + 1)
                    }

                    SmsIngestOutcome.SKIPPED -> {
                        duplicates++
                        prev.copy(matched = prev.matched + 1, duplicates = prev.duplicates + 1)
                    }

                    SmsIngestOutcome.PAUSED, SmsIngestOutcome.NOT_ALLOWLISTED -> {
                        prev
                    }
                }
            bankMap[bankKey] = updated
        }

        fun snapshot(isComplete: Boolean): SmsScanProgress =
            SmsScanProgress(
                scanned = scanned,
                allowlisted = allowlisted,
                inserted = inserted,
                merged = merged,
                pending = pending,
                ignored = ignored,
                unrecognized = unrecognized,
                duplicates = duplicates,
                byBank = bankMap.toMap(),
                isComplete = isComplete,
            )
    }

    private companion object {
        const val TAG = "MizuqSms"
        const val DEFAULT_BATCH_SIZE = 200
        const val CHECKPOINT_OVERLAP_MILLIS = 5 * 60 * 1000L
    }
}
