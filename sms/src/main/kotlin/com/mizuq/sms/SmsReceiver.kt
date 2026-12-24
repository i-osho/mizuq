package com.mizuq.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.ZoneId

/**
 * Handles incoming `SMS_RECEIVED` broadcasts using `goAsync()` within a short timeout.
 * Reassembles multipart messages in memory and never persists or logs message content or senders.
 */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent?,
    ) {
        if (intent?.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val provider = context.applicationContext as? SmsRuntimeProvider ?: return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (parts.isEmpty()) return

        val reassembled = reassembleMultipart(parts)
        if (reassembled.isEmpty()) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(MAX_RECEIVE_MILLIS) {
                    val runtime = provider.provideSmsRuntime()
                    val coordinator = SmsIngestionCoordinator(runtime)
                    val zone = ZoneId.systemDefault()
                    var storedCount = 0
                    reassembled.forEach { msg ->
                        val outcome = coordinator.ingestMessage(msg.sender, msg.body, msg.timestampMillis, zone)
                        if (outcome in storedOutcomes) storedCount++
                    }
                    Log.d(TAG, "sms_receive batches=${reassembled.size} stored=$storedCount")
                    SmsReconcileJobService.schedulePeriodic(appContext)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun reassembleMultipart(parts: Array<android.telephony.SmsMessage>): List<ReassembledMessage> {
        val grouped = linkedMapOf<String, Pair<Long, StringBuilder>>()
        for (part in parts) {
            val sender = part.originatingAddress
            val bodyPart = part.messageBody
            if (sender != null && bodyPart != null) {
                val timestamp = part.timestampMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
                val existing = grouped[sender]
                if (existing == null) {
                    grouped[sender] = timestamp to StringBuilder(bodyPart)
                } else {
                    grouped[sender] = minOf(existing.first, timestamp) to existing.second.append(bodyPart)
                }
            }
        }
        return grouped.map { (sender, pair) ->
            ReassembledMessage(sender = sender, timestampMillis = pair.first, body = pair.second.toString())
        }
    }

    private data class ReassembledMessage(
        val sender: String,
        val timestampMillis: Long,
        val body: String,
    )

    private companion object {
        const val TAG = "MizuqSms"
        const val MAX_RECEIVE_MILLIS = 8_000L
        val storedOutcomes =
            setOf(
                SmsIngestOutcome.INSERTED,
                SmsIngestOutcome.MERGED,
                SmsIngestOutcome.FLAGGED_DUPLICATE,
                SmsIngestOutcome.QUEUED_PENDING,
            )
    }
}
