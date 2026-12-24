package com.mizuq.app.ui.sms

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mizuq.domain.model.ParseChannel
import com.mizuq.domain.parser.SampleAnonymizer

/**
 * In-memory tool letting the user paste an unparsed SMS or email alert, automatically redact
 * sensitive values, review/edit the sample, and share it manually via Android's share sheet.
 * Nothing entered here is persisted, logged, or uploaded.
 */
@Composable
fun ReportUnparsedScreen() {
    val context = LocalContext.current
    var channel by remember { mutableStateOf(ParseChannel.SMS) }
    var rawSender by remember { mutableStateOf("") }
    var rawBody by remember { mutableStateOf("") }
    var anonymizedDraft by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Local-only anonymizer", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Input stays strictly in memory and is never saved. Amounts, dates, masked digits, " +
                            "references, phone numbers, emails, and UPI handles are replaced with placeholders. " +
                            "Always review and replace real merchant or person names before sharing.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            RawSampleInputSection(
                channel = channel,
                rawSender = rawSender,
                rawBody = rawBody,
                onSelectChannel = { channel = it },
                onSenderChange = { rawSender = it },
                onBodyChange = { rawBody = it },
                onGenerate = {
                    anonymizedDraft = SampleAnonymizer.anonymize(rawSender, rawBody, channel)
                    rawBody = ""
                },
            )
        }
        if (anonymizedDraft.isNotBlank()) {
            item {
                ReviewAndShareSection(
                    draft = anonymizedDraft,
                    onDraftChange = { anonymizedDraft = it },
                    onShare = {
                        val sendIntent =
                            Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "mizuq anonymized bank template sample")
                                putExtra(Intent.EXTRA_TEXT, anonymizedDraft)
                            }
                        runCatching {
                            context.startActivity(Intent.createChooser(sendIntent, "Share anonymized sample"))
                        }
                    },
                    onClear = {
                        rawSender = ""
                        rawBody = ""
                        anonymizedDraft = ""
                    },
                )
            }
        }
    }
}

@Composable
private fun RawSampleInputSection(
    channel: ParseChannel,
    rawSender: String,
    rawBody: String,
    onSelectChannel: (ParseChannel) -> Unit,
    onSenderChange: (String) -> Unit,
    onBodyChange: (String) -> Unit,
    onGenerate: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = channel == ParseChannel.SMS,
                onClick = { onSelectChannel(ParseChannel.SMS) },
                label = { Text("SMS") },
            )
            FilterChip(
                selected = channel == ParseChannel.EMAIL,
                onClick = { onSelectChannel(ParseChannel.EMAIL) },
                label = { Text("Email") },
            )
        }
        OutlinedTextField(
            value = rawSender,
            onValueChange = onSenderChange,
            label = { Text(if (channel == ParseChannel.SMS) "Sender header" else "From address") },
            placeholder = { Text(if (channel == ParseChannel.SMS) "e.g. AD-SLICESFB-S" else "e.g. alerts@bank.com") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = rawBody,
            onValueChange = onBodyChange,
            label = { Text("Paste unparsed message (cleared after anonymizing)") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = onGenerate,
            enabled = rawBody.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Generate anonymized sample")
        }
    }
}

@Composable
private fun ReviewAndShareSection(
    draft: String,
    onDraftChange: (String) -> Unit,
    onShare: () -> Unit,
    onClear: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Review & edit before sharing", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = draft,
            onValueChange = onDraftChange,
            minLines = 5,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = onShare, modifier = Modifier.fillMaxWidth()) {
            Text("Share via share sheet")
        }
        OutlinedButton(onClick = onClear, modifier = Modifier.fillMaxWidth()) {
            Text("Clear")
        }
    }
}
