package com.mizuq.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mizuq.domain.ledger.ManualEntryDraft
import com.mizuq.domain.ledger.ManualEntryError
import com.mizuq.domain.ledger.ManualEntryWarning
import com.mizuq.domain.model.Account
import com.mizuq.domain.model.Category
import com.mizuq.domain.model.Source
import com.mizuq.domain.model.TxKind
import com.mizuq.domain.money.Money
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** Shared manual quick-add / edit / repeat / transfer bottom sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntrySheet(
    state: EntrySheetState,
    onDismiss: () -> Unit,
    onUpdateDraft: ((ManualEntryDraft) -> ManualEntryDraft) -> Unit,
    onSave: () -> Unit,
    onRepeat: () -> Unit,
    onDelete: () -> Unit,
) {
    if (!state.isOpen) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val zone = remember { ZoneId.systemDefault() }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        EntrySheetForm(
            state = state,
            zone = zone,
            onDismiss = onDismiss,
            onUpdateDraft = onUpdateDraft,
            onSave = onSave,
            onRepeat = onRepeat,
            onDelete = onDelete,
            onPickDate = { showDatePicker = true },
            onPickTime = { showTimePicker = true },
        )
    }

    if (showDatePicker) {
        EntryDatePickerDialog(
            currentMillis = state.draft.occurredAtMillis,
            zone = zone,
            onDismiss = { showDatePicker = false },
            onConfirm = { newMillis ->
                showDatePicker = false
                onUpdateDraft { it.copy(occurredAtMillis = newMillis) }
            },
        )
    }
    if (showTimePicker) {
        EntryTimePickerDialog(
            currentMillis = state.draft.occurredAtMillis,
            zone = zone,
            onDismiss = { showTimePicker = false },
            onConfirm = { newMillis ->
                showTimePicker = false
                onUpdateDraft { it.copy(occurredAtMillis = newMillis) }
            },
        )
    }
}

@Composable
private fun EntrySheetForm(
    state: EntrySheetState,
    zone: ZoneId,
    onDismiss: () -> Unit,
    onUpdateDraft: ((ManualEntryDraft) -> ManualEntryDraft) -> Unit,
    onSave: () -> Unit,
    onRepeat: () -> Unit,
    onDelete: () -> Unit,
    onPickDate: () -> Unit,
    onPickTime: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        EntrySheetHeader(
            isEditing = state.editingTransaction != null,
            onRepeat = onRepeat,
            onDelete = onDelete,
            onDismiss = onDismiss,
        )
        KindToggleRow(
            selected = state.draft.kind,
            onSelect = { kind -> onUpdateDraft { it.copy(kind = kind) } },
        )
        AmountInputSection(state = state, onUpdateDraft = onUpdateDraft)
        AccountPickerSection(
            title = if (state.draft.kind == TxKind.TRANSFER) "From account" else "Account",
            accounts = state.accounts,
            selectedId = state.draft.accountId,
            onSelect = { id -> onUpdateDraft { it.copy(accountId = id) } },
        )
        if (state.draft.kind == TxKind.TRANSFER) {
            TransferDestinationSection(state = state, onUpdateDraft = onUpdateDraft)
        } else {
            MerchantAndCategorySection(state = state, onUpdateDraft = onUpdateDraft)
        }
        DateTimeSection(
            occurredAtMillis = state.draft.occurredAtMillis,
            zone = zone,
            hasFutureWarning = ManualEntryWarning.FarFutureDate in state.validation.warnings,
            onPickDate = onPickDate,
            onPickTime = onPickTime,
        )
        OutlinedTextField(
            value = state.draft.noteInput,
            onValueChange = { text -> onUpdateDraft { it.copy(noteInput = text) } },
            label = { Text("Note (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        val editing = state.editingTransaction
        if (editing != null && editing.source != Source.MANUAL) {
            Text(
                text =
                    "Imported via ${sourceLabel(editing.source)}. " +
                        "Saving marks it edited so sync won't overwrite.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Button(
            onClick = onSave,
            enabled = state.validation.isValid && !state.isSaving,
            modifier = Modifier.fillMaxWidth().height(50.dp),
        ) {
            Text(text = if (state.editingTransaction == null) "Save" else "Save changes")
        }
    }
}

@Composable
private fun EntrySheetHeader(
    isEditing: Boolean,
    onRepeat: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (isEditing) "Edit transaction" else "New transaction",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.weight(1f),
        )
        if (isEditing) {
            IconButton(onClick = onRepeat) {
                Icon(MizuqIcons.Repeat, contentDescription = "Repeat transaction")
            }
            IconButton(onClick = onDelete) {
                Icon(MizuqIcons.Delete, contentDescription = "Delete transaction")
            }
        }
        IconButton(onClick = onDismiss) {
            Icon(MizuqIcons.Close, contentDescription = "Close")
        }
    }
}

@Composable
private fun KindToggleRow(
    selected: TxKind,
    onSelect: (TxKind) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TxKind.entries.forEach { kind ->
            val isActive = kind == selected
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (isActive) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        ).clickable { onSelect(kind) }
                        .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = txKindLabel(kind),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                    color =
                        if (isActive) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
            }
        }
    }
}

@Composable
private fun AmountInputSection(
    state: EntrySheetState,
    onUpdateDraft: ((ManualEntryDraft) -> ManualEntryDraft) -> Unit,
) {
    val parsedPaise = state.validation.parsedAmountPaise
    val invalidAmount =
        state.draft.amountInput.isNotBlank() && ManualEntryError.InvalidAmount in state.validation.errors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = state.draft.amountInput,
            onValueChange = { raw -> onUpdateDraft { it.copy(amountInput = raw) } },
            label = { Text("Amount (INR)") },
            placeholder = { Text("0.00") },
            prefix = { Text("${Money.INR_SYMBOL} ") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            isError = invalidAmount,
            modifier = Modifier.fillMaxWidth(),
        )
        when {
            invalidAmount -> {
                Text(
                    text = "Enter an amount greater than zero (max 2 decimals).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            parsedPaise != null && parsedPaise > 0L -> {
                Text(
                    text = "Preview: ${Money.formatInr(parsedPaise)}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AccountPickerSection(
    title: String,
    accounts: List<Account>,
    selectedId: com.mizuq.domain.model.AccountId?,
    onSelect: (com.mizuq.domain.model.AccountId) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = title, style = MaterialTheme.typography.labelLarge)
        if (accounts.isEmpty()) {
            Text(
                text = "Create an account first to record transactions.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                accounts.forEach { account ->
                    FilterChip(
                        selected = account.id == selectedId,
                        onClick = { onSelect(account.id) },
                        label = {
                            val tailSuffix = account.accountTail?.let { " •$it" }.orEmpty()
                            Text("${account.name}$tailSuffix")
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TransferDestinationSection(
    state: EntrySheetState,
    onUpdateDraft: ((ManualEntryDraft) -> ManualEntryDraft) -> Unit,
) {
    AccountPickerSection(
        title = "To account",
        accounts = state.accounts,
        selectedId = state.draft.transferAccountId,
        onSelect = { id -> onUpdateDraft { it.copy(transferAccountId = id) } },
    )
    if (ManualEntryError.SameTransferAccount in state.validation.errors) {
        Text(
            text = "Choose two different accounts for a transfer.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
    } else if (ManualEntryError.MissingTransferDestination in state.validation.errors) {
        Text(
            text = "Add another account to create a transfer.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun MerchantAndCategorySection(
    state: EntrySheetState,
    onUpdateDraft: ((ManualEntryDraft) -> ManualEntryDraft) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = state.draft.merchantInput,
            onValueChange = { text -> onUpdateDraft { it.copy(merchantInput = text) } },
            label = { Text("Merchant / Payee (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.merchantSuggestions.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.merchantSuggestions.forEach { merchant ->
                    FilterChip(
                        selected = false,
                        onClick = { onUpdateDraft { it.copy(merchantInput = merchant) } },
                        label = { Text(merchant) },
                    )
                }
            }
        }
        CategoryChipPicker(
            categories = state.suggestedCategories,
            selectedId = state.draft.categoryId,
            onSelect = { id -> onUpdateDraft { it.copy(categoryId = id) } },
        )
        if (state.draft.merchantInput.isNotBlank() && state.draft.categoryId != null) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            onUpdateDraft {
                                it.copy(applyCategoryToAllFromMerchant = !it.applyCategoryToAllFromMerchant)
                            }
                        },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = state.draft.applyCategoryToAllFromMerchant,
                    onCheckedChange = { checked ->
                        onUpdateDraft { it.copy(applyCategoryToAllFromMerchant = checked) }
                    },
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Apply category to all from \"${state.draft.merchantInput.trim()}\"",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun CategoryChipPicker(
    categories: List<Category>,
    selectedId: com.mizuq.domain.model.CategoryId?,
    onSelect: (com.mizuq.domain.model.CategoryId?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = "Category", style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = selectedId == null,
                onClick = { onSelect(null) },
                label = { Text("Uncategorized") },
            )
            categories.forEach { category ->
                val dot = parseHexColor(category.color, MaterialTheme.colorScheme.onSurfaceVariant)
                FilterChip(
                    selected = category.id == selectedId,
                    onClick = { onSelect(category.id) },
                    leadingIcon = {
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dot))
                    },
                    label = { Text(category.name) },
                )
            }
        }
    }
}

@Composable
private fun DateTimeSection(
    occurredAtMillis: Long,
    zone: ZoneId,
    hasFutureWarning: Boolean,
    onPickDate: () -> Unit,
    onPickTime: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onPickDate, modifier = Modifier.weight(1f)) {
                Text(formatFullDate(occurredAtMillis, zone))
            }
            OutlinedButton(onClick = onPickTime, modifier = Modifier.weight(1f)) {
                Text(formatTime(occurredAtMillis, zone))
            }
        }
        if (hasFutureWarning) {
            Text(
                text = "Heads up: this date is more than a week in the future.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntryDatePickerDialog(
    currentMillis: Long,
    zone: ZoneId,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
    val currentDateTime = Instant.ofEpochMilli(currentMillis).atZone(zone)
    val initialUtcDate =
        currentDateTime
            .toLocalDate()
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcDate)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val pickedUtc = pickerState.selectedDateMillis ?: initialUtcDate
                    val pickedLocalDate = Instant.ofEpochMilli(pickedUtc).atZone(ZoneOffset.UTC).toLocalDate()
                    val merged =
                        pickedLocalDate
                            .atTime(currentDateTime.toLocalTime())
                            .atZone(zone)
                            .toInstant()
                            .toEpochMilli()
                    onConfirm(merged)
                },
            ) {
                Text("OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    ) {
        DatePicker(state = pickerState)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntryTimePickerDialog(
    currentMillis: Long,
    zone: ZoneId,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
    val currentDateTime = Instant.ofEpochMilli(currentMillis).atZone(zone)
    val timeState =
        rememberTimePickerState(
            initialHour = currentDateTime.hour,
            initialMinute = currentDateTime.minute,
            is24Hour = false,
        )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select time") },
        text = { TimePicker(state = timeState) },
        confirmButton = {
            TextButton(
                onClick = {
                    val merged =
                        currentDateTime
                            .toLocalDate()
                            .atTime(timeState.hour, timeState.minute)
                            .atZone(zone)
                            .toInstant()
                            .toEpochMilli()
                    onConfirm(merged)
                },
            ) {
                Text("OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
