package com.mizuq.app.ui.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mizuq.app.ui.components.MizuqIcons
import com.mizuq.app.ui.components.MizuqSwatches
import com.mizuq.app.ui.components.SplitRupeeAmount
import com.mizuq.app.ui.components.accountKindLabel
import com.mizuq.app.ui.components.parseHexColor
import com.mizuq.app.ui.theme.MizuqSpacing
import com.mizuq.app.ui.theme.mizuqSwitchColors
import com.mizuq.domain.ledger.AccountDraft
import com.mizuq.domain.ledger.AccountValidationError
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.AccountKind
import com.mizuq.domain.money.Money
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

private val cycleStartPresets = listOf("1", "5", "10", "15", "21")

@Composable
fun AccountsScreen(
    onOpenAccountHistory: (AccountId) -> Unit,
    onTransferFromAccount: (AccountId) -> Unit,
    onPayCreditCardBill: (AccountId, Long) -> Unit,
    viewModel: AccountsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val today = remember { LocalDate.now(ZoneId.systemDefault()) }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = MizuqSpacing.gutter,
                end = MizuqSpacing.gutter,
                top = MizuqSpacing.sm,
                bottom = MizuqSpacing.bottomClearance + navBottom,
            ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            AccountsSummaryHeader(
                netWorthPaise = state.totalNetWorthPaise,
                showArchived = state.showArchived,
                onToggleArchived = viewModel::toggleShowArchived,
                onAddAccount = viewModel::openNew,
            )
        }
        if (state.balances.isEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No accounts yet. Tap + New to add a bank, cash, or card.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(state.balances, key = { it.account.id.value }) { item ->
                val cardStatus = state.cardStatuses[item.account.id]
                WalletAccountCard(
                    balance = item,
                    cardStatus = cardStatus,
                    today = today,
                    onHistory = { onOpenAccountHistory(item.account.id) },
                    onTransfer = { onTransferFromAccount(item.account.id) },
                    onPayBill = {
                        onPayCreditCardBill(item.account.id, cardStatus?.pendingRepaymentPaise ?: 0L)
                    },
                    onEdit = { viewModel.openEdit(item.account) },
                    onToggleArchive = { viewModel.setArchived(item.account, !item.account.archived) },
                )
            }
        }
    }

    if (state.isSheetOpen) {
        AccountEditorSheet(
            state = state,
            onDismiss = viewModel::dismissSheet,
            onUpdateDraft = viewModel::updateDraft,
            onSave = viewModel::saveAccount,
            onRequestDelete = viewModel::requestDeleteEditing,
        )
    }

    val deleteCount = state.pendingDeleteCount
    val deleteTarget = state.editingAccount
    if (deleteCount != null && deleteTarget != null) {
        DeleteAccountDialog(
            accountName = deleteTarget.name,
            txCount = deleteCount,
            onDismiss = viewModel::cancelDelete,
            onConfirm = viewModel::confirmDeleteEditing,
        )
    }
}

@Composable
private fun DeleteAccountDialog(
    accountName: String,
    txCount: Long,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete account?") },
        text = {
            Text(
                "Delete \"$accountName\"? This also permanently removes " +
                    "$txCount transaction(s) linked to this account.",
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AccountsSummaryHeader(
    netWorthPaise: Long,
    showArchived: Boolean,
    onToggleArchived: () -> Unit,
    onAddAccount: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "TOTAL BALANCE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SplitRupeeAmount(amountPaise = netWorthPaise, mainSize = 32.sp, secondarySize = 18.sp)
            }
            Button(onClick = onAddAccount, shape = CircleShape) { Text("+ New") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !showArchived,
                onClick = { if (showArchived) onToggleArchived() },
                label = { Text("Active") },
            )
            FilterChip(
                selected = showArchived,
                onClick = { if (!showArchived) onToggleArchived() },
                label = { Text("Include archived") },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountEditorSheet(
    state: AccountsUiState,
    onDismiss: () -> Unit,
    onUpdateDraft: ((AccountDraft) -> AccountDraft) -> Unit,
    onSave: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .navigationBarsPadding()
                    .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (state.editingAccount == null) "New account" else "Edit account",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) { Icon(MizuqIcons.Close, contentDescription = "Close") }
            }
            OutlinedTextField(
                value = state.draft.name,
                onValueChange = { text -> onUpdateDraft { it.copy(name = text) } },
                label = { Text("Account name") },
                singleLine = true,
                isError = AccountValidationError.BlankName in state.validation.errors && state.draft.name.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            )
            AccountKindChips(selected = state.draft.kind) { kind -> onUpdateDraft { it.copy(kind = kind) } }
            if (state.draft.kind == AccountKind.CREDIT_CARD) {
                CreditCardCycleSection(draft = state.draft, onUpdateDraft = onUpdateDraft)
            }
            OutlinedTextField(
                value = state.draft.openingBalanceInput,
                onValueChange = { text -> onUpdateDraft { it.copy(openingBalanceInput = text) } },
                label = { Text("Opening balance (INR, negative ok for card)") },
                prefix = { Text("${Money.INR_SYMBOL} ") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = AccountValidationError.InvalidOpeningBalance in state.validation.errors,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            BankLinkSection(state = state, onUpdateDraft = onUpdateDraft)
            ColorSwatchRow(selectedHex = state.draft.color) { hex -> onUpdateDraft { it.copy(color = hex) } }
            Button(
                onClick = onSave,
                enabled = state.validation.isValid,
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Text(if (state.editingAccount == null) "Create account" else "Save changes")
            }
            if (state.editingAccount != null) {
                TextButton(onClick = onRequestDelete, modifier = Modifier.fillMaxWidth()) {
                    Text("Delete account", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
internal fun CreditCardCycleSection(
    draft: AccountDraft,
    onUpdateDraft: ((AccountDraft) -> AccountDraft) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Billing cycle start day (1–28)", style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            cycleStartPresets.forEach { day ->
                FilterChip(
                    selected = draft.billingCycleStartDayInput == day,
                    onClick = { onUpdateDraft { it.copy(billingCycleStartDayInput = day) } },
                    label = { Text("Day $day") },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = draft.billingCycleStartDayInput,
                onValueChange = { t ->
                    onUpdateDraft { it.copy(billingCycleStartDayInput = t.filter(Char::isDigit).take(2)) }
                },
                label = { Text("Start day") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = draft.dueDaysAfterCycleEndInput,
                onValueChange = { t ->
                    onUpdateDraft { it.copy(dueDaysAfterCycleEndInput = t.filter(Char::isDigit).take(2)) }
                },
                label = { Text("Due days after") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Repayment reminder", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(
                checked = draft.repaymentReminderEnabled,
                onCheckedChange = { enabled -> onUpdateDraft { it.copy(repaymentReminderEnabled = enabled) } },
                colors = mizuqSwitchColors(),
            )
        }
        if (draft.repaymentReminderEnabled) {
            OutlinedTextField(
                value = draft.repaymentReminderDaysBeforeInput,
                onValueChange = { t ->
                    onUpdateDraft { it.copy(repaymentReminderDaysBeforeInput = t.filter(Char::isDigit).take(2)) }
                },
                label = { Text("Remind days before due date") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun AccountKindChips(
    selected: AccountKind,
    onSelect: (AccountKind) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AccountKind.entries.forEach { kind ->
            FilterChip(
                selected = kind == selected,
                onClick = { onSelect(kind) },
                label = { Text(accountKindLabel(kind)) },
            )
        }
    }
}

@Composable
private fun BankLinkSection(
    state: AccountsUiState,
    onUpdateDraft: ((AccountDraft) -> AccountDraft) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = "Bank rule link (optional)", style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.draft.bank == null,
                onClick = { onUpdateDraft { it.copy(bank = null) } },
                label = { Text("None") },
            )
            state.availableBanks.forEach { bank ->
                FilterChip(
                    selected = state.draft.bank == bank,
                    onClick = { onUpdateDraft { it.copy(bank = bank) } },
                    label = { Text(bank.uppercase(Locale.ROOT)) },
                )
            }
        }
        OutlinedTextField(
            value = state.draft.accountTailInput,
            onValueChange = { text -> onUpdateDraft { it.copy(accountTailInput = text.take(4)) } },
            label = { Text("Last 4 digits (optional)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isError = AccountValidationError.InvalidAccountTail in state.validation.errors,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ColorSwatchRow(
    selectedHex: String?,
    onSelect: (String) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        MizuqSwatches.forEach { hex ->
            val selected = selectedHex.equals(hex, ignoreCase = true)
            val swatchModifier =
                Modifier
                    .size(if (selected) 32.dp else 26.dp)
                    .clip(CircleShape)
                    .background(parseHexColor(hex, MaterialTheme.colorScheme.primary))
                    .then(
                        if (selected) {
                            Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                        } else {
                            Modifier
                        },
                    ).clickable { onSelect(hex) }
            Box(modifier = swatchModifier)
        }
    }
}
