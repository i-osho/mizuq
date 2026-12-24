package com.mizuq.app.ui.settings

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val CSV_WAIT_SECONDS = 10

/**
 * Mandatory 10-second warning dialog displayed EVERY time the user requests an unencrypted CSV export.
 */
@Composable
fun CsvExportWarningDialog(
    onDismiss: () -> Unit,
    onConfirmedExport: () -> Unit,
) {
    var secondsLeft by remember { mutableIntStateOf(CSV_WAIT_SECONDS) }
    LaunchedEffect(Unit) {
        while (secondsLeft > 0) {
            delay(1_000L)
            secondsLeft--
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Unencrypted CSV export") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "NO UNENCRYPTED EXPORT recommended: a CSV file is plain text. " +
                        "Anyone with access to this file can read all your transactions.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(
                    "Use an encrypted .mizuqbak backup instead unless you explicitly need a spreadsheet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirmedExport, enabled = secondsLeft == 0) {
                Text(if (secondsLeft > 0) "Confirm (${secondsLeft}s)" else "Export CSV")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** OEM-specific battery optimization guide so background SMS receivers are not killed. */
@Composable
fun BatteryGuideDialog(
    context: Context,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Battery optimization guide") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "OnePlus / realme / OPPO: App info → Battery usage → Allow background activity & Auto-launch.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Xiaomi / Poco (HyperOS/MIUI): App info → Battery saver → No restrictions & Autostart.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Samsung (One UI): App info → Battery → Unrestricted.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Vivo / iQOO: Settings → Battery → High background power consumption → Allow mizuq.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Pixel / Stock Android: App info → App battery usage → Unrestricted.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    runCatching {
                        val intent =
                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                    }
                    onDismiss()
                },
            ) {
                Text("Open settings")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

/** Destructive confirmation requiring the user to type `DELETE` before wiping the entire database. */
@Composable
fun DeleteAllDataDialog(
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit,
) {
    var confirmText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete all data?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "This permanently erases all accounts, transactions, pending items, overrides, " +
                        "and settings from this device. Export a backup first if needed.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = confirmText,
                    onValueChange = { confirmText = it },
                    label = { Text("Type DELETE to confirm") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirmDelete, enabled = confirmText == "DELETE") {
                Text("Delete everything", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
