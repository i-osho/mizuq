package com.mizuq.app.ui.backup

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mizuq.app.ui.components.formatFullDate
import com.mizuq.app.ui.settings.CsvExportWarningDialog
import com.mizuq.app.ui.stats.ProportionalBar
import com.mizuq.app.ui.theme.LocalMizuqLedgerColors
import com.mizuq.app.ui.theme.mizuqSwitchColors
import com.mizuq.domain.backup.BackupPassphrase
import com.mizuq.domain.backup.BackupPreview
import com.mizuq.domain.backup.PassphraseStrength
import com.mizuq.domain.backup.RestoreMode
import java.time.LocalDate
import java.time.ZoneId

private val reminderOptions = listOf(15 to "15d", 30 to "30d", 90 to "90d", 0 to "Never")

@Composable
fun BackupScreen(viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val zone = remember { ZoneId.systemDefault() }
    var pass1 by remember { mutableStateOf("") }
    var pass2 by remember { mutableStateOf("") }
    var restorePass by remember { mutableStateOf("") }
    var showReplaceConfirm by remember { mutableStateOf(false) }
    var showCsvWarning by remember { mutableStateOf(false) }

    val csvLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            if (uri != null) viewModel.exportCsvToUri(uri)
        }

    val createLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/octet-stream"),
        ) { uri ->
            if (uri != null && pass1.length >= BackupPassphrase.MIN_LENGTH && pass1 == pass2) {
                val chars = pass1.toCharArray()
                viewModel.createBackupToUri(uri, chars) {
                    pass1 = ""
                    pass2 = ""
                }
            }
        }
    val openLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                restorePass = ""
                viewModel.stageRestoreFile(uri)
            }
        }

    BackupScreenList(
        state = state,
        zone = zone,
        pass1 = pass1,
        pass2 = pass2,
        restorePass = restorePass,
        actions =
            BackupListActions(
                onReminderChange = viewModel::setReminderDays,
                onPass1Change = { pass1 = it },
                onPass2Change = { pass2 = it },
                onIncludePendingChange = viewModel::setIncludePending,
                onSaveClick = { createLauncher.launch("mizuq-backup-${LocalDate.now(zone)}.mizuqbak") },
                onRestorePassChange = { restorePass = it },
                onPickFile = { openLauncher.launch(arrayOf("*/*")) },
                onDecrypt = { viewModel.decryptRestorePreview(restorePass.toCharArray()) { restorePass = "" } },
                onMerge = { viewModel.applyRestore(RestoreMode.MERGE) },
                onReplaceClick = { showReplaceConfirm = true },
                onCancel = {
                    restorePass = ""
                    viewModel.cancelRestore()
                },
                onExportCsvClick = { showCsvWarning = true },
            ),
    )

    BackupDialogs(
        showCsvWarning = showCsvWarning,
        showReplaceConfirm = showReplaceConfirm,
        zone = zone,
        onDismissCsv = { showCsvWarning = false },
        onConfirmCsv = { fileName ->
            showCsvWarning = false
            csvLauncher.launch(fileName)
        },
        onDismissReplace = { showReplaceConfirm = false },
        onConfirmReplace = {
            showReplaceConfirm = false
            viewModel.applyRestore(RestoreMode.REPLACE)
        },
    )
}

private class BackupListActions(
    val onReminderChange: (Int) -> Unit,
    val onPass1Change: (String) -> Unit,
    val onPass2Change: (String) -> Unit,
    val onIncludePendingChange: (Boolean) -> Unit,
    val onSaveClick: () -> Unit,
    val onRestorePassChange: (String) -> Unit,
    val onPickFile: () -> Unit,
    val onDecrypt: () -> Unit,
    val onMerge: () -> Unit,
    val onReplaceClick: () -> Unit,
    val onCancel: () -> Unit,
    val onExportCsvClick: () -> Unit,
)

@Composable
private fun BackupScreenList(
    state: BackupUiState,
    zone: ZoneId,
    pass1: String,
    pass2: String,
    restorePass: String,
    actions: BackupListActions,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { BackupStatusCard(state = state, zone = zone, onReminderChange = actions.onReminderChange) }
        item {
            CreateBackupCard(
                pass1 = pass1,
                pass2 = pass2,
                includePending = state.includePending,
                isWorking = state.isWorking,
                onPass1Change = actions.onPass1Change,
                onPass2Change = actions.onPass2Change,
                onIncludePendingChange = actions.onIncludePendingChange,
                onSaveClick = actions.onSaveClick,
            )
        }
        item {
            RestoreCard(
                state = state,
                restorePass = restorePass,
                zone = zone,
                onRestorePassChange = actions.onRestorePassChange,
                onPickFile = actions.onPickFile,
                onDecrypt = actions.onDecrypt,
                onMerge = actions.onMerge,
                onReplaceClick = actions.onReplaceClick,
                onCancel = actions.onCancel,
            )
        }
        item { CsvExportCard(isWorking = state.isWorking, onExportClick = actions.onExportCsvClick) }
    }
}

@Composable
private fun BackupDialogs(
    showCsvWarning: Boolean,
    showReplaceConfirm: Boolean,
    zone: ZoneId,
    onDismissCsv: () -> Unit,
    onConfirmCsv: (String) -> Unit,
    onDismissReplace: () -> Unit,
    onConfirmReplace: () -> Unit,
) {
    if (showCsvWarning) {
        CsvExportWarningDialog(
            onDismiss = onDismissCsv,
            onConfirmedExport = { onConfirmCsv("mizuq-export-${LocalDate.now(zone)}.csv") },
        )
    }
    if (showReplaceConfirm) {
        ReplaceConfirmDialog(onDismiss = onDismissReplace, onConfirm = onConfirmReplace)
    }
}

@Composable
private fun CsvExportCard(
    isWorking: Boolean,
    onExportClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Unencrypted CSV export", style = MaterialTheme.typography.titleMedium)
            Text(
                "Plain-text spreadsheet export with mandatory 10s safety warning every time.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = onExportClick,
                enabled = !isWorking,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Export CSV")
            }
        }
    }
}

@Composable
private fun ReplaceConfirmDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Replace existing data?") },
        text = {
            Text(
                "Replace wipes all current accounts, categories, transactions, and settings, " +
                    "then loads this backup in one atomic transaction.",
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Replace") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun BackupStatusCard(
    state: BackupUiState,
    zone: ZoneId,
    onReminderChange: (Int) -> Unit,
) {
    val lastText =
        state.lastBackupAtMillis?.let { "Last backup: ${formatFullDate(it, zone)}" } ?: "Never backed up yet"
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = lastText, style = MaterialTheme.typography.titleMedium)
            state.statusMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalMizuqLedgerColors.current.income,
                )
            }
            state.errorMessage?.let { err ->
                Text(text = err, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            Text(
                text = "Reminder interval",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                reminderOptions.forEach { (days, label) ->
                    FilterChip(
                        selected = state.reminderDays == days,
                        onClick = { onReminderChange(days) },
                        label = { Text(label) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CreateBackupCard(
    pass1: String,
    pass2: String,
    includePending: Boolean,
    isWorking: Boolean,
    onPass1Change: (String) -> Unit,
    onPass2Change: (String) -> Unit,
    onIncludePendingChange: (Boolean) -> Unit,
    onSaveClick: () -> Unit,
) {
    var reveal by remember { mutableStateOf(false) }
    val strength = remember(pass1) { BackupPassphrase.evaluateStrength(pass1.toCharArray()) }
    val mismatch = pass2.isNotEmpty() && pass1 != pass2
    val canSave = !isWorking && pass1.length >= BackupPassphrase.MIN_LENGTH && pass1 == pass2

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Create encrypted backup", style = MaterialTheme.typography.titleMedium)
            Text(
                "Encrypted with Argon2id (64 MiB) + XChaCha20-Poly1305. " +
                    "There is no passphrase recovery — store it safely.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PassphraseField(
                value = pass1,
                label = "Passphrase (min 8, 12+ recommended)",
                reveal = reveal,
                onValueChange = onPass1Change,
                onToggleReveal = { reveal = !reveal },
            )
            if (pass1.isNotEmpty()) {
                StrengthIndicator(strength = strength)
            }
            PassphraseField(
                value = pass2,
                label = "Confirm passphrase",
                reveal = reveal,
                onValueChange = onPass2Change,
                onToggleReveal = { reveal = !reveal },
                isError = mismatch,
            )
            if (mismatch) {
                Text(
                    "Passphrases do not match.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Include pending inbox",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = includePending,
                    onCheckedChange = onIncludePendingChange,
                    colors = mizuqSwitchColors(),
                )
            }
            Button(onClick = onSaveClick, enabled = canSave, modifier = Modifier.fillMaxWidth()) {
                Text(if (isWorking) "Encrypting…" else "Save backup file")
            }
        }
    }
}

@Composable
private fun RestoreCard(
    state: BackupUiState,
    restorePass: String,
    zone: ZoneId,
    onRestorePassChange: (String) -> Unit,
    onPickFile: () -> Unit,
    onDecrypt: () -> Unit,
    onMerge: () -> Unit,
    onReplaceClick: () -> Unit,
    onCancel: () -> Unit,
) {
    var reveal by remember { mutableStateOf(false) }
    val preview = state.restorePreview
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Restore from backup", style = MaterialTheme.typography.titleMedium)
            when {
                preview != null -> {
                    RestorePreviewSection(
                        preview = preview,
                        zone = zone,
                        isWorking = state.isWorking,
                        onMerge = onMerge,
                        onReplaceClick = onReplaceClick,
                        onCancel = onCancel,
                    )
                }

                state.pendingRestoreBytes != null -> {
                    Text(
                        "File loaded (${state.pendingRestoreBytes.size / 1024} KiB). Enter passphrase to preview.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PassphraseField(
                        value = restorePass,
                        label = "Backup passphrase",
                        reveal = reveal,
                        onValueChange = onRestorePassChange,
                        onToggleReveal = { reveal = !reveal },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Cancel") }
                        Button(
                            onClick = onDecrypt,
                            enabled = restorePass.isNotEmpty() && !state.isWorking,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(if (state.isWorking) "Unlocking…" else "Unlock")
                        }
                    }
                }

                else -> {
                    OutlinedButton(
                        onClick = onPickFile,
                        enabled = !state.isWorking,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Pick .mizuqbak file")
                    }
                }
            }
        }
    }
}

@Composable
private fun RestorePreviewSection(
    preview: BackupPreview,
    zone: ZoneId,
    isWorking: Boolean,
    onMerge: () -> Unit,
    onReplaceClick: () -> Unit,
    onCancel: () -> Unit,
) {
    val rangeText =
        if (preview.earliestOccurredAt != null && preview.latestOccurredAt != null) {
            "${formatFullDate(preview.earliestOccurredAt ?: 0L, zone)} – " +
                formatFullDate(preview.latestOccurredAt ?: 0L, zone)
        } else {
            "No transactions"
        }
    Text(
        "Found ${preview.accountCount} account(s), ${preview.transactionCount} transaction(s) ($rangeText).",
        style = MaterialTheme.typography.bodyMedium,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Button(onClick = onMerge, enabled = !isWorking, modifier = Modifier.weight(1f)) { Text("Merge") }
        OutlinedButton(onClick = onReplaceClick, enabled = !isWorking, modifier = Modifier.weight(1f)) {
            Text("Replace")
        }
    }
    TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
}

@Composable
private fun PassphraseField(
    value: String,
    label: String,
    reveal: Boolean,
    onValueChange: (String) -> Unit,
    onToggleReveal: () -> Unit,
    isError: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            TextButton(onClick = onToggleReveal) { Text(if (reveal) "Hide" else "Show") }
        },
        singleLine = true,
        isError = isError,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun StrengthIndicator(strength: PassphraseStrength) {
    val ledgerColors = LocalMizuqLedgerColors.current
    val (label, fraction, color) =
        when (strength) {
            PassphraseStrength.TOO_SHORT -> Triple("Too short (min 8)", 0.2f, MaterialTheme.colorScheme.error)
            PassphraseStrength.WEAK -> Triple("Weak", 0.4f, ledgerColors.expense)
            PassphraseStrength.FAIR -> Triple("Fair", 0.7f, MaterialTheme.colorScheme.secondary)
            PassphraseStrength.STRONG -> Triple("Strong", 1f, ledgerColors.income)
        }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "Strength: $label",
            style = MaterialTheme.typography.bodyMedium,
            color = color,
        )
        ProportionalBar(
            fraction = fraction,
            color = color,
            trackColor = MaterialTheme.colorScheme.surface,
        )
    }
}
