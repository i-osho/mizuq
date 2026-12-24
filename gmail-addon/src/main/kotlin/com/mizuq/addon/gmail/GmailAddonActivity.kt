package com.mizuq.addon.gmail

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mizuq.domain.model.Direction
import com.mizuq.domain.model.ParsedTxn
import com.mizuq.domain.parser.MessageParser
import com.mizuq.domain.parser.RuleBundle
import com.mizuq.domain.parser.RuleLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * Companion addon Activity for opt-in read-only Gmail sync (`gmail.readonly` only).
 * Requests consent via Google Identity Services, syncs in memory, and sends only structured
 * transaction fields over signature-protected IPC to `com.mizuq.app`.
 */
class GmailAddonActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = AddonPrefs(applicationContext)
        setContent {
            MaterialTheme(
                colorScheme =
                    darkColorScheme(
                        background = Color(0xFF000000),
                        surface = Color(0xFF0B0B0D),
                        surfaceVariant = Color(0xFF141418),
                        primary = Color(0xFFFFFFFF),
                        onPrimary = Color(0xFF000000),
                        onBackground = Color(0xFFFFFFFF),
                        onSurface = Color(0xFFFFFFFF),
                    ),
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    GmailAddonContent(activity = this, prefs = prefs)
                }
            }
        }
    }
}

@Composable
private fun GmailAddonContent(
    activity: Activity,
    prefs: AddonPrefs,
) {
    val scope = rememberCoroutineScope()
    var connected by remember { mutableStateOf(prefs.connected) }
    var busy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("Ready. Requests gmail.readonly only.") }
    val bundle = remember { loadRuleBundle(activity) }

    val startSync: (String) -> Unit = { token ->
        busy = true
        statusText = "Syncing allowlisted bank emails…"
        scope.launch {
            statusText =
                runSyncAndPersist(activity, prefs, bundle, token) {
                    connected = true
                }
            busy = false
        }
    }

    val authLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
            when (val outcome = GmailAuthHelper.extractTokenOutcome(activity, res.data)) {
                is AuthTokenOutcome.Success -> startSync(outcome.accessToken)
                is AuthTokenOutcome.Failure -> statusText = outcome.message
            }
        }
    val sha1 = remember { GmailAuthHelper.signingSha1Hex(activity) }

    AddonScaffoldColumn(
        display =
            AddonDisplayState(
                connected = connected,
                busy = busy,
                statusText = statusText,
                packageName = activity.packageName,
                sha1Fingerprint = sha1,
            ),
        onConnectAndSync = {
            busy = true
            scope.launch {
                val (pendingIntent, token, errorText) = requestAuthResolution(activity)
                when {
                    pendingIntent != null -> {
                        busy = false
                        authLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
                    }

                    !token.isNullOrBlank() -> {
                        startSync(token)
                    }

                    else -> {
                        busy = false
                        statusText = errorText ?: "No access token returned."
                    }
                }
            }
        },
        onDisconnect = {
            prefs.clearAll()
            connected = false
            statusText = "Disconnected. Local checkpoint cleared."
        },
        onManageGoogleAccess = {
            runCatching {
                activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GmailConstants.GOOGLE_PERMISSIONS_URL)))
            }
        },
    )
}

private suspend fun runSyncAndPersist(
    activity: Activity,
    prefs: AddonPrefs,
    bundle: RuleBundle,
    token: String,
    onConnected: () -> Unit,
): String =
    runCatching {
        val report =
            withContext(Dispatchers.IO) {
                val runner =
                    GmailSyncRunner(
                        client = GmailApiClient(),
                        ruleBundle = bundle,
                        parser = MessageParser(bundle),
                        sink = { txn, authVerified -> sendParsedToMainApp(activity, txn, authVerified) },
                    )
                runner.sync(token, prefs.checkpointEpochSeconds, ZoneId.systemDefault())
            }
        prefs.connected = true
        prefs.reconnectRequired = false
        prefs.lastSyncAtEpochMillis = System.currentTimeMillis()
        report.maxInternalDateEpochSeconds?.let { prefs.checkpointEpochSeconds = it }
        onConnected()
        Log.d("MizuqGmailAddon", "sync scanned=${report.scanned} queued=${report.queuedOrInserted}")
        "Scanned ${report.scanned} · +${report.queuedOrInserted} queued/new · " +
            "${report.merged} merged · ${report.rejectedSpoof} rejected · ${report.skipped} skipped"
    }.getOrElse { err ->
        if (err is GmailApiError.Unauthorized) prefs.reconnectRequired = true
        err.message ?: "Sync failed."
    }

private data class AddonDisplayState(
    val connected: Boolean,
    val busy: Boolean,
    val statusText: String,
    val packageName: String,
    val sha1Fingerprint: String?,
)

private suspend fun requestAuthResolution(activity: Activity): Triple<android.app.PendingIntent?, String?, String?> =
    runCatching {
        val result = GmailAuthHelper.authorize(activity)
        if (result.hasResolution() && result.pendingIntent != null) {
            Triple(result.pendingIntent, null, null)
        } else {
            val token = result.accessToken
            if (token.isNullOrBlank()) {
                Triple(
                    null,
                    null,
                    "Google returned no token. Register ${activity.packageName} + SHA-1 in Google Cloud OAuth.",
                )
            } else {
                Triple(null, token, null)
            }
        }
    }.getOrElse { err ->
        val msg =
            if (err is com.google.android.gms.common.api.ApiException) {
                "Google error ${err.statusCode}: ${GmailAuthHelper.friendlyStatusHint(err.statusCode)}"
            } else {
                "Configure OAuth client SHA-1 in Google Cloud Console (${err::class.java.simpleName})."
            }
        Triple(null, null, msg)
    }

@Composable
private fun AddonScaffoldColumn(
    display: AddonDisplayState,
    onConnectAndSync: () -> Unit,
    onDisconnect: () -> Unit,
    onManageGoogleAccess: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().systemBarsPadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("mizuq gmail addon", style = MaterialTheme.typography.headlineSmall)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (display.connected) "Connected (read-only)" else "Not connected")
                Text(display.statusText, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("OAuth setup (required once in Google Cloud)", style = MaterialTheme.typography.titleSmall)
                Text("Package: ${display.packageName}", style = MaterialTheme.typography.bodySmall)
                Text("SHA-1: ${display.sha1Fingerprint ?: "unavailable"}", style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(
            "Reads bank alert emails from allowlisted senders only (gmail.readonly). " +
                "No send, modify, or delete permissions. Raw mail bodies and tokens are never saved.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(onClick = onConnectAndSync, enabled = !display.busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (display.connected) "Sync bank emails now" else "Connect Gmail (read-only)")
        }
        OutlinedButton(onClick = onManageGoogleAccess, modifier = Modifier.fillMaxWidth()) {
            Text("Manage Google permissions")
        }
        if (display.connected) {
            OutlinedButton(onClick = onDisconnect, enabled = !display.busy, modifier = Modifier.fillMaxWidth()) {
                Text("Disconnect addon", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun loadRuleBundle(activity: Activity): RuleBundle {
    val assets = activity.assets
    val rejectToml = assets.open("_reject.toml").bufferedReader(Charsets.UTF_8).use { it.readText() }
    val bankTomls = sortedMapOf<String, String>()
    assets
        .list("")
        .orEmpty()
        .filter { it.endsWith(".toml") && it != "_reject.toml" && it != "merchants.toml" }
        .forEach { fileName ->
            bankTomls[fileName] = assets.open(fileName).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
    return RuleLoader.load(rejectToml = rejectToml, bankTomls = bankTomls)
}

private fun sendParsedToMainApp(
    activity: Activity,
    txn: ParsedTxn,
    authVerified: Boolean,
): String {
    val extras =
        Bundle().apply {
            putString(GmailConstants.KEY_DIRECTION, if (txn.direction == Direction.DEBIT) "debit" else "credit")
            putLong(GmailConstants.KEY_AMOUNT_PAISE, txn.amountPaise)
            putLong(GmailConstants.KEY_OCCURRED_AT, txn.occurredAt)
            putString(GmailConstants.KEY_BANK, txn.bank)
            putString(GmailConstants.KEY_ACCOUNT_TAIL, txn.accountTail)
            putString(GmailConstants.KEY_MERCHANT_RAW, txn.merchantRaw)
            putString(GmailConstants.KEY_REFERENCE, txn.reference)
            txn.balancePaise?.let { putLong(GmailConstants.KEY_BALANCE_PAISE, it) }
            putString(GmailConstants.KEY_RAW_TEXT_HASH, txn.rawTextHash)
            putBoolean(GmailConstants.KEY_IS_CREDIT_CARD, txn.isCreditCard)
            putBoolean(GmailConstants.KEY_AUTH_VERIFIED, authVerified)
        }
    val reply =
        runCatching {
            activity.contentResolver.call(
                Uri.parse(GmailConstants.MAIN_BRIDGE_URI),
                GmailConstants.METHOD_INGEST_PARSED,
                null,
                extras,
            )
        }.getOrNull()
    return reply?.getString(GmailConstants.KEY_RESULT) ?: "error"
}
