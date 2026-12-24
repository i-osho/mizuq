package com.mizuq.app.ui.inbox

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mizuq.app.ui.components.accountKindLabel
import com.mizuq.app.ui.components.formatFullDate
import com.mizuq.app.ui.components.formatTime
import com.mizuq.app.ui.components.sourceLabel
import com.mizuq.app.ui.theme.LocalMizuqLedgerColors
import com.mizuq.domain.model.Account
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.PendingTransaction
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxKind
import com.mizuq.domain.money.Money
import java.time.ZoneId
import java.util.Locale

@Composable
fun InboxScreen(
    onOpenSmsSettings: () -> Unit,
    onEditLinkedTransaction: (Transaction) -> Unit,
    viewModel: InboxViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val zone = remember { ZoneId.systemDefault() }
    var linkingTarget by remember { mutableStateOf<Pair<PendingTransaction, Boolean>?>(null) }
    var linkingGroup by remember { mutableStateOf<PendingBankGroup?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            InboxHeaderCard(state = state, onScanNow = viewModel::scanNow, onOpenSmsSettings = onOpenSmsSettings)
        }
        if (state.groups.isEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No pending SMS or email transactions to review.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(state.groups, key = { it.key }) { group ->
                PendingGroupCard(
                    group = group,
                    zone = zone,
                    onLinkAll = { linkingGroup = group },
                    onLinkItem = { item -> linkingTarget = item to false },
                    onEditAndLink = { item -> linkingTarget = item to true },
                    onDismiss = { item -> viewModel.dismissPending(item.id) },
                )
            }
        }
    }

    linkingTarget?.let { (pending, editAfter) ->
        LinkAccountDialog(
            title = if (editAfter) "Choose account & edit" else "Link to account",
            bank = pending.bank,
            accountTail = pending.accountTail,
            accounts = state.accounts,
            confirmLabel = if (editAfter) "Link & edit" else "Link",
            onDismiss = { linkingTarget = null },
            onConfirm = { accountId, alwaysLink ->
                linkingTarget = null
                viewModel.linkPending(
                    pending = pending,
                    accountId = accountId,
                    alwaysLink = alwaysLink,
                    onEditAfterLink = if (editAfter) onEditLinkedTransaction else null,
                )
            },
        )
    }
    linkingGroup?.let { group ->
        LinkAccountDialog(
            title = "Link all (${group.items.size})",
            bank = group.bank,
            accountTail = group.accountTail,
            accounts = state.accounts,
            confirmLabel = "Link all (${group.items.size})",
            onDismiss = { linkingGroup = null },
            onConfirm = { accountId, alwaysLink ->
                linkingGroup = null
                viewModel.linkGroup(group = group, accountId = accountId, alwaysLink = alwaysLink)
            },
        )
    }
}

@Composable
private fun InboxHeaderCard(
    state: InboxUiState,
    onScanNow: () -> Unit,
    onOpenSmsSettings: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text =
                    if (state.hasSmsPermission) {
                        "Grouped by bank. Link all at once and remember the account digits."
                    } else {
                        "Enable SMS capture to automatically catch bank and UPI alerts."
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.statusMessage?.let { msg -> Text(text = msg, style = MaterialTheme.typography.bodyMedium) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.hasSmsPermission) {
                    Button(onClick = onScanNow, enabled = !state.isScanning, modifier = Modifier.weight(1f)) {
                        Text(if (state.isScanning) "Scanning…" else "Scan SMS inbox")
                    }
                }
                OutlinedButton(onClick = onOpenSmsSettings, modifier = Modifier.weight(1f)) {
                    Text("SMS settings")
                }
            }
        }
    }
}

@Composable
private fun PendingGroupCard(
    group: PendingBankGroup,
    zone: ZoneId,
    onLinkAll: () -> Unit,
    onLinkItem: (PendingTransaction) -> Unit,
    onEditAndLink: (PendingTransaction) -> Unit,
    onDismiss: (PendingTransaction) -> Unit,
) {
    var expanded by remember { mutableStateOf(group.items.size <= 3) }
    val bankLabel = group.bank?.uppercase(Locale.ROOT) ?: "UNKNOWN BANK"
    val tailLabel = group.accountTail?.let { " · •••• $it" }.orEmpty()

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "$bankLabel$tailLabel", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text =
                            "${group.items.size} pending · ${Money.formatInr(group.totalAmountPaise)} · " +
                                if (expanded) "Hide" else "Show",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(onClick = onLinkAll) {
                    Text("Link all (${group.items.size})")
                }
            }
            if (expanded) {
                group.items.forEachIndexed { idx, item ->
                    if (idx > 0) HorizontalDivider(color = LocalMizuqLedgerColors.current.hairline)
                    PendingItemRow(
                        item = item,
                        zone = zone,
                        onLink = { onLinkItem(item) },
                        onEditAndLink = { onEditAndLink(item) },
                        onDismiss = { onDismiss(item) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingItemRow(
    item: PendingTransaction,
    zone: ZoneId,
    onLink: () -> Unit,
    onEditAndLink: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ledgerColors = LocalMizuqLedgerColors.current
    val prefix = if (item.kind == TxKind.INCOME) "+" else "-"
    val amountColor = if (item.kind == TxKind.INCOME) ledgerColors.income else ledgerColors.expense
    val meta = "${sourceLabel(
        item.source,
    )} · ${formatFullDate(item.occurredAt, zone)} ${formatTime(item.occurredAt, zone)}"

    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(top = 4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = item.merchantRaw ?: "Unknown merchant",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "$prefix${Money.formatInr(item.amountPaise)}",
                style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = amountColor,
            )
        }
        Text(
            text = meta,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onLink) { Text("Link") }
            TextButton(onClick = onEditAndLink) { Text("Edit & save") }
            TextButton(onClick = onDismiss) { Text("Dismiss") }
        }
    }
}

@Composable
private fun LinkAccountDialog(
    title: String,
    bank: String?,
    accountTail: String?,
    accounts: List<Account>,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (AccountId, Boolean) -> Unit,
) {
    val preferred =
        accounts.firstOrNull { bank != null && it.bank.equals(bank, ignoreCase = true) } ?: accounts.firstOrNull()
    var selectedId by remember { mutableStateOf(preferred?.id) }
    val canRememberLink = !bank.isNullOrBlank() && !accountTail.isNullOrBlank()
    var alwaysLink by remember { mutableStateOf(canRememberLink) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (accounts.isEmpty()) {
                    Text("Create an account first on the Accounts tab.")
                } else {
                    accounts.forEach { acc ->
                        FilterChip(
                            selected = selectedId == acc.id,
                            onClick = { selectedId = acc.id },
                            label = { Text("${acc.name} · ${accountKindLabel(acc.kind)}") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (canRememberLink) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = alwaysLink, onCheckedChange = { alwaysLink = it })
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Always link ${bank.uppercase(Locale.ROOT)} •••• $accountTail here",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            val target = selectedId
            TextButton(
                onClick = { if (target != null) onConfirm(target, canRememberLink && alwaysLink) },
                enabled = target != null,
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
