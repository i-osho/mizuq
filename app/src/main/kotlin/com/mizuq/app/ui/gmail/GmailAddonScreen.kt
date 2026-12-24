package com.mizuq.app.ui.gmail

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mizuq.app.gmail.AddonEmailTransactionSource
import com.mizuq.app.ui.components.formatFullDate
import com.mizuq.app.ui.components.formatTime
import com.mizuq.app.ui.theme.LocalMizuqLedgerColors
import com.mizuq.domain.email.EmailSourceState
import java.time.ZoneId

/** Opt-in companion addon management screen (keeps core `mizuq` APK free of `INTERNET`). */
@Composable
fun GmailAddonScreen(viewModel: GmailAddonViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showDisconnectDialog by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { AddonStatusCard(state) }
        item { AddonPrivacyCard() }
        item {
            AddonActionsCard(
                state = state,
                onGetAddon = {
                    runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(AddonEmailTransactionSource.RELEASES_URL))
                        context.startActivity(intent)
                    }
                },
                onOpenAddon = {
                    viewModel.launchAddonIntent()?.let { runCatching { context.startActivity(it) } }
                },
                onRefresh = viewModel::refresh,
                onRequestDisconnect = { showDisconnectDialog = true },
            )
        }
        state.statusMessage?.let { msg ->
            item {
                Text(msg, style = MaterialTheme.typography.bodyMedium, color = LocalMizuqLedgerColors.current.income)
            }
        }
    }

    if (showDisconnectDialog) {
        DisconnectAddonDialog(
            onDismiss = { showDisconnectDialog = false },
            onConfirm = { removeImported ->
                showDisconnectDialog = false
                viewModel.disconnect(removeImported)
            },
        )
    }
}

@Composable
private fun AddonStatusCard(state: GmailAddonUiState) {
    val zone = remember { ZoneId.systemDefault() }
    val (title, detail) =
        when (val s = state.sourceState) {
            EmailSourceState.NotInstalled -> {
                "Addon not installed" to
                    "mizuq itself declares zero INTERNET permission. Install the separate optional " +
                    "mizuq Gmail addon APK only if you want bank email capture."
            }

            EmailSourceState.SignatureMismatch -> {
                "Signature mismatch" to
                    "The installed addon is not signed with the same key as mizuq and cannot access your ledger."
            }

            EmailSourceState.Disconnected -> {
                "Addon installed · Not connected" to
                    "Open the Gmail addon (${state.addonVersion ?: "v?"}) to connect read-only access."
            }

            EmailSourceState.ReconnectRequired -> {
                "Reconnect required" to
                    "Your Google authorization expired or was revoked. Open the addon to reconnect."
            }

            is EmailSourceState.Connected -> {
                val syncLabel =
                    s.lastSyncAtEpochMillis?.let {
                        "Last sync: ${formatFullDate(it, zone)}, ${formatTime(it, zone)}"
                    } ?: "Never synced yet"
                "Connected (${state.addonVersion ?: "addon"})" to syncLabel
            }

            EmailSourceState.Unavailable -> {
                "Unavailable" to "Email addon integration is not enabled."
            }
        }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AddonPrivacyCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("How the addon protects you", style = MaterialTheme.typography.titleMedium)
            Text(
                """
                • Separate optional APK: the main mizuq app stays 100% offline.
                • Requests gmail.readonly ONLY — cannot send, modify, or delete emails.
                • Queries allowlisted bank senders only, skipping spam/trash.
                • Checks SPF/DKIM headers when present; new email items go to Inbox first.
                • Matching references merge with SMS automatically without overwriting edits.
                • Raw email text, subjects, sender addresses, and tokens are never stored.
                """.trimIndent(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AddonActionsCard(
    state: GmailAddonUiState,
    onGetAddon: () -> Unit,
    onOpenAddon: () -> Unit,
    onRefresh: () -> Unit,
    onRequestDisconnect: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (state.sourceState) {
            EmailSourceState.NotInstalled, EmailSourceState.SignatureMismatch, EmailSourceState.Unavailable -> {
                Button(onClick = onGetAddon, modifier = Modifier.fillMaxWidth()) {
                    Text("Get addon APK (GitHub Releases)")
                }
                OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
                    Text("Re-check installation")
                }
            }

            else -> {
                Button(onClick = onOpenAddon, modifier = Modifier.fillMaxWidth(), enabled = !state.isWorking) {
                    Text("Open Gmail addon")
                }
                OutlinedButton(
                    onClick = onRequestDisconnect,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isWorking,
                ) {
                    Text("Disconnect addon", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun DisconnectAddonDialog(
    onDismiss: () -> Unit,
    onConfirm: (Boolean) -> Unit,
) {
    var removeImported by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Disconnect Gmail addon?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Clears the addon sync checkpoint. You can also revoke Google access in your Google Account.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = removeImported, onCheckedChange = { removeImported = it })
                    Text("Also remove transactions imported from Gmail", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(removeImported) }) {
                Text("Disconnect", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
