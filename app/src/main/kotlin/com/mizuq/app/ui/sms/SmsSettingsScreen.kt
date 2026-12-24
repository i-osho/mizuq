package com.mizuq.app.ui.sms

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mizuq.app.ui.theme.mizuqSwitchColors
import com.mizuq.sms.SmsPermissionHelper
import java.util.Locale

@Composable
fun SmsSettingsScreen(
    onOpenReportUnparsed: () -> Unit,
    onOpenInbox: () -> Unit,
    viewModel: SmsSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            viewModel.refreshPermissions()
        }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SmsPermissionCard(
                state = state,
                onRequestPermissions = {
                    permissionLauncher.launch(SmsPermissionHelper.REQUIRED_PERMISSIONS)
                },
            )
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Pause SMS capture", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "While paused, incoming alerts and background scans are skipped.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = state.isPaused,
                        onCheckedChange = viewModel::setPaused,
                        colors = mizuqSwitchColors(),
                    )
                }
            }
        }
        item {
            SmsScanCard(
                state = state,
                onReconcile = { viewModel.startScan(fullImport = false) },
                onFullImport = { viewModel.startScan(fullImport = true) },
                onOpenInbox = onOpenInbox,
            )
        }
        item {
            AllowlistCard(
                state = state,
                onInputChange = viewModel::updateCustomInput,
                onAdd = viewModel::addCustomSender,
                onRemove = viewModel::removeCustomSender,
            )
        }
        item {
            ReportUnparsedCard(onOpenReportUnparsed = onOpenReportUnparsed)
        }
        item {
            BatteryNoteCard()
        }
    }
}

@Composable
private fun BatteryNoteCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Battery optimization note", style = MaterialTheme.typography.titleMedium)
            Text(
                "Some Android vendors aggressively stop background receivers. " +
                    "mizuq also reconciles from your last checkpoint on launch and every few hours.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ReportUnparsedCard(onOpenReportUnparsed: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Unparsed bank message?", style = MaterialTheme.typography.titleMedium)
            Text(
                "Create a redacted, reviewable sample locally and share it manually to request a template.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onOpenReportUnparsed, modifier = Modifier.fillMaxWidth()) {
                Text("Report unparsed message")
            }
        }
    }
}

@Composable
private fun SmsPermissionCard(
    state: SmsSettingsUiState,
    onRequestPermissions: () -> Unit,
) {
    val allGranted = state.hasReadPermission && state.hasReceivePermission
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("SMS permissions", style = MaterialTheme.typography.titleMedium)
            Text(
                text =
                    if (allGranted) {
                        "READ_SMS and RECEIVE_SMS granted. Only allowlisted bank headers are read; " +
                            "personal messages are never parsed or stored."
                    } else {
                        "READ_SMS and RECEIVE_SMS are required for automatic capture. " +
                            "Manual entry works offline even if declined."
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!allGranted) {
                Button(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth()) {
                    Text("Grant SMS permissions")
                }
            }
        }
    }
}

@Composable
private fun SmsScanCard(
    state: SmsSettingsUiState,
    onReconcile: () -> Unit,
    onFullImport: () -> Unit,
    onOpenInbox: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Inbox import & reconcile", style = MaterialTheme.typography.titleMedium)
            state.scanProgress?.let { p ->
                ScanProgressBreakdown(p = p, onOpenInbox = onOpenInbox)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onReconcile,
                    enabled = state.hasReadPermission && !state.isPaused && !state.isScanning,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (state.isScanning) "Scanning…" else "Scan new")
                }
                OutlinedButton(
                    onClick = onFullImport,
                    enabled = state.hasReadPermission && !state.isPaused && !state.isScanning,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Full import")
                }
            }
        }
    }
}

@Composable
private fun ScanProgressBreakdown(
    p: com.mizuq.sms.SmsScanProgress,
    onOpenInbox: () -> Unit,
) {
    Text(
        text =
            "Scanned ${p.scanned} · Allowlisted ${p.allowlisted} · " +
                "+${p.inserted} new · ${p.merged} merged · ${p.pending} pending · " +
                "${p.ignored} ignored · ${p.unrecognized} unrecognized · ${p.duplicates} dup",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val hint =
        when {
            p.pending > 0 -> {
                "Check the Inbox icon (top right) to link ${p.pending} pending item(s) to an account."
            }

            p.unrecognized > 0 -> {
                "Matched header(s), but ${p.unrecognized} alert format(s) did not match a bank template yet."
            }

            p.isComplete && p.scanned > 0 && p.allowlisted == 0 -> {
                "No bundled or custom bank sender headers matched. Add your bank's header ID below."
            }

            else -> {
                null
            }
        }
    hint?.let {
        Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }
    if (p.pending > 0) {
        OutlinedButton(onClick = onOpenInbox, modifier = Modifier.fillMaxWidth()) {
            Text("Link pending accounts (${p.pending})")
        }
    }
    if (p.byBank.isNotEmpty()) {
        val breakdown =
            p.byBank.entries.joinToString("\n") { (bank, c) ->
                "${bank.uppercase(Locale.ROOT)}: ${c.matched} " +
                    "(+${c.addedOrMerged} ok, ${c.pending} pend, " +
                    "${c.ignored} ign, ${c.unrecognized} unrec, ${c.duplicates} dup)"
            }
        Text(
            text = breakdown,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AllowlistCard(
    state: SmsSettingsUiState,
    onInputChange: (String) -> Unit,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Sender allowlist", style = MaterialTheme.typography.titleMedium)
            Text(
                "Bundled bank rules:",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.bundledBanks.forEach { bank ->
                    FilterChip(
                        selected = true,
                        onClick = {},
                        label = { Text(bank.uppercase(Locale.ROOT)) },
                    )
                }
            }
            if (state.customSenders.isNotEmpty()) {
                Text(
                    "Custom headers (tap to remove):",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.customSenders.sorted().forEach { header ->
                        FilterChip(
                            selected = false,
                            onClick = { onRemove(header) },
                            label = { Text("$header ×") },
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = state.customInput,
                    onValueChange = onInputChange,
                    label = { Text("Add sender ID") },
                    placeholder = { Text("e.g. HDFCBK") },
                    isError = state.customInputError != null,
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = onAdd) { Text("Add") }
            }
            state.customInputError?.let { err ->
                Text(err, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
