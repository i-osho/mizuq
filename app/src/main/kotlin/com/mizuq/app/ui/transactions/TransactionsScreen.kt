package com.mizuq.app.ui.transactions

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mizuq.app.ui.components.BentoTile
import com.mizuq.app.ui.components.MizuqIcons
import com.mizuq.app.ui.components.TransactionRow
import com.mizuq.app.ui.components.datePresetLabel
import com.mizuq.app.ui.components.formatDateHeader
import com.mizuq.app.ui.components.formatFullDate
import com.mizuq.app.ui.components.paiseToInput
import com.mizuq.app.ui.components.sourceLabel
import com.mizuq.app.ui.components.txKindLabel
import com.mizuq.app.ui.theme.LocalMizuqLedgerColors
import com.mizuq.app.ui.theme.MizuqSpacing
import com.mizuq.domain.ledger.PossibleDuplicatePair
import com.mizuq.domain.ledger.TransactionFilter
import com.mizuq.domain.ledger.TxDatePreset
import com.mizuq.domain.model.Source
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxKind
import com.mizuq.domain.money.Money
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun TransactionsScreen(
    onEditTransaction: (Transaction) -> Unit,
    onOpenCategories: () -> Unit,
    viewModel: TransactionsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }
    var showFilterSheet by remember { mutableStateOf(false) }

    val grouped =
        remember(state.transactions, zone) {
            state.transactions.groupBy { Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() }
        }

    Column(modifier = Modifier.fillMaxSize()) {
        SearchAndFilterBar(
            state = state,
            onSearchChange = viewModel::updateSearch,
            onSelectDatePreset = { preset -> viewModel.updateFilter { it.copy(datePreset = preset) } },
            onOpenFilters = { showFilterSheet = true },
            onClearFilters = viewModel::clearFilters,
            onOpenCategories = onOpenCategories,
        )
        TransactionsListContent(
            state = state,
            grouped = grouped,
            zone = zone,
            today = today,
            onEditTransaction = onEditTransaction,
            onMergeDuplicate = viewModel::mergePossibleDuplicate,
            onKeepBothDuplicate = viewModel::keepBothPossibleDuplicate,
        )
    }

    if (showFilterSheet) {
        TransactionFilterSheet(
            state = state,
            onDismiss = { showFilterSheet = false },
            onUpdateFilter = viewModel::updateFilter,
            onClearAll = {
                viewModel.clearFilters()
                showFilterSheet = false
            },
        )
    }
}

@Composable
private fun TransactionsListContent(
    state: TransactionsUiState,
    grouped: Map<LocalDate, List<Transaction>>,
    zone: ZoneId,
    today: LocalDate,
    onEditTransaction: (Transaction) -> Unit,
    onMergeDuplicate: (com.mizuq.domain.model.TxId) -> Unit,
    onKeepBothDuplicate: (com.mizuq.domain.model.TxId) -> Unit,
) {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = MizuqSpacing.gutter,
                end = MizuqSpacing.gutter,
                top = 4.dp,
                bottom = MizuqSpacing.bottomClearance + navBottom,
            ),
        verticalArrangement = Arrangement.spacedBy(MizuqSpacing.md),
    ) {
        if (state.transactions.isNotEmpty()) {
            item(key = "filtered-summary") {
                FilteredSummaryRibbon(transactions = state.transactions)
            }
        }
        if (state.possibleDuplicatePairs.isNotEmpty()) {
            items(state.possibleDuplicatePairs, key = { "dup-${it.autoTx.id.value}" }) { pair ->
                PossibleDuplicateCard(
                    pair = pair,
                    zone = zone,
                    onMerge = { onMergeDuplicate(pair.autoTx.id) },
                    onKeepBoth = { onKeepBothDuplicate(pair.autoTx.id) },
                )
            }
        }
        if (grouped.isEmpty()) {
            item {
                val emptyText =
                    if (state.filter.activeFilterCount > 0 || state.filter.searchQuery.isNotBlank()) {
                        "No transactions match your search or filters."
                    } else {
                        "No transactions yet. Tap + to add one."
                    }
                Box(modifier = Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = emptyText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(grouped.entries.toList(), key = { "day-${it.key}" }) { (date, txns) ->
                DayLedgerCard(
                    date = date,
                    today = today,
                    txns = txns,
                    state = state,
                    zone = zone,
                    onEditTransaction = onEditTransaction,
                )
            }
        }
    }
}

@Composable
private fun FilteredSummaryRibbon(transactions: List<Transaction>) {
    val ledgerColors = LocalMizuqLedgerColors.current
    val income = transactions.filter { it.kind == TxKind.INCOME }.sumOf { it.amountPaise }
    val expense = transactions.filter { it.kind == TxKind.EXPENSE }.sumOf { it.amountPaise }
    BentoTile(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "IN",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    Money.formatInr(income, showTrailingZeroPaise = false),
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = ledgerColors.income,
                )
            }
            Box(modifier = Modifier.width(1.dp).height(26.dp).background(ledgerColors.hairline))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "OUT",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    Money.formatInr(expense, showTrailingZeroPaise = false),
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = ledgerColors.expense,
                )
            }
            Box(modifier = Modifier.width(1.dp).height(26.dp).background(ledgerColors.hairline))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "ENTRIES",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "${transactions.size}",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = ledgerColors.accent,
                )
            }
        }
    }
}

@Composable
private fun DayLedgerCard(
    date: LocalDate,
    today: LocalDate,
    txns: List<Transaction>,
    state: TransactionsUiState,
    zone: ZoneId,
    onEditTransaction: (Transaction) -> Unit,
) {
    val ledgerColors = LocalMizuqLedgerColors.current
    val dayNet =
        txns.sumOf { tx ->
            when (tx.kind) {
                TxKind.INCOME -> tx.amountPaise
                TxKind.EXPENSE -> -tx.amountPaise
                TxKind.TRANSFER -> 0L
            }
        }
    val hasNonTransfer = txns.any { it.kind != TxKind.TRANSFER }
    val netText =
        when {
            !hasNonTransfer -> ""
            dayNet > 0L -> "+${Money.formatInr(dayNet)}"
            dayNet < 0L -> "\u2212${Money.formatInr(-dayNet)}"
            else -> Money.formatInr(0L)
        }
    val netColor =
        when {
            dayNet > 0L -> ledgerColors.income
            dayNet < 0L -> ledgerColors.expense
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    BentoTile(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatDateHeader(date, today).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (netText.isNotEmpty()) {
                Text(
                    text = netText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = netColor,
                )
            }
        }
        HorizontalDivider(color = ledgerColors.hairline)
        txns.forEachIndexed { idx, tx ->
            TransactionRow(
                transaction = tx,
                account = state.accountsById[tx.accountId.value],
                transferAccount = tx.transferAccountId?.let { state.accountsById[it.value] },
                category = tx.categoryId?.let { state.categoriesById[it] },
                zone = zone,
                onClick = { onEditTransaction(tx) },
                horizontalPadding = 16.dp,
            )
            if (idx < txns.lastIndex) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 66.dp, end = 16.dp),
                    color = ledgerColors.hairline,
                )
            }
        }
    }
}

@Composable
private fun SearchAndFilterBar(
    state: TransactionsUiState,
    onSearchChange: (String) -> Unit,
    onSelectDatePreset: (TxDatePreset) -> Unit,
    onOpenFilters: () -> Unit,
    onClearFilters: () -> Unit,
    onOpenCategories: () -> Unit,
) {
    val activeCount = state.filter.activeFilterCount
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = MizuqSpacing.gutter, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextField(
                value = state.filter.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search merchant, note, amount") },
                leadingIcon = { Icon(MizuqIcons.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
                trailingIcon = {
                    if (state.filter.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(MizuqIcons.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors =
                    TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                    ),
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onOpenFilters,
                modifier =
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Box {
                    Icon(MizuqIcons.Filter, contentDescription = "Filter transactions", modifier = Modifier.size(20.dp))
                    if (activeCount > 0) {
                        Box(
                            modifier =
                                Modifier
                                    .size(8.dp)
                                    .align(Alignment.TopEnd)
                                    .offset(x = 3.dp, y = (-3).dp)
                                    .clip(CircleShape)
                                    .background(LocalMizuqLedgerColors.current.accent),
                        )
                    }
                }
            }
        }
        FilterChipsRow(
            state = state,
            activeCount = activeCount,
            onSelectDatePreset = onSelectDatePreset,
            onClearFilters = onClearFilters,
            onOpenCategories = onOpenCategories,
        )
    }
}

@Composable
private fun FilterChipsRow(
    state: TransactionsUiState,
    activeCount: Int,
    onSelectDatePreset: (TxDatePreset) -> Unit,
    onClearFilters: () -> Unit,
    onOpenCategories: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TxDatePreset.entries.forEach { preset ->
            FilterChip(
                selected = state.filter.datePreset == preset,
                onClick = { onSelectDatePreset(preset) },
                label = { Text(datePresetLabel(preset)) },
            )
        }
        state.filter.accountId?.let { id ->
            FilterChip(
                selected = true,
                onClick = onClearFilters,
                label = { Text(state.accountsById[id.value]?.name ?: "Account") },
            )
        }
        state.filter.categoryId?.let { id ->
            FilterChip(
                selected = true,
                onClick = onClearFilters,
                label = { Text(state.categoriesById[id]?.name ?: "Category") },
            )
        }
        FilterChip(
            selected = false,
            onClick = onOpenCategories,
            label = { Text("Categories") },
        )
        if (activeCount > 0) {
            TextButton(onClick = onClearFilters) { Text("Clear") }
        }
    }
}

@Composable
private fun PossibleDuplicateCard(
    pair: PossibleDuplicatePair,
    zone: ZoneId,
    onMerge: () -> Unit,
    onKeepBoth: () -> Unit,
) {
    val warningColor = LocalMizuqLedgerColors.current.warning
    BentoTile(
        modifier = Modifier.fillMaxWidth(),
        containerColor = warningColor.copy(alpha = 0.12f),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(warningColor))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "POSSIBLE DUPLICATE",
                    style = MaterialTheme.typography.labelSmall,
                    color = warningColor,
                )
            }
            Text(
                text =
                    "${sourceLabel(pair.autoTx.source)} ${Money.formatInr(pair.autoTx.amountPaise)} " +
                        "(${formatFullDate(pair.autoTx.occurredAt, zone)}) resembles your manual entry " +
                        "\"${pair.manualTx.merchant ?: pair.manualTx.note ?: "Entry"}\" " +
                        "(${formatFullDate(pair.manualTx.occurredAt, zone)}).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onMerge, modifier = Modifier.weight(1f), shape = CircleShape) { Text("Merge") }
                OutlinedButton(onClick = onKeepBoth, modifier = Modifier.weight(1f), shape = CircleShape) {
                    Text("Keep both")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransactionFilterSheet(
    state: TransactionsUiState,
    onDismiss: () -> Unit,
    onUpdateFilter: ((TransactionFilter) -> TransactionFilter) -> Unit,
    onClearAll: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var minText by remember(state.filter.minAmountPaise) {
        mutableStateOf(
            state.filter.minAmountPaise
                ?.let(::paiseToInput)
                .orEmpty(),
        )
    }
    var maxText by remember(state.filter.maxAmountPaise) {
        mutableStateOf(
            state.filter.maxAmountPaise
                ?.let(::paiseToInput)
                .orEmpty(),
        )
    }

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
            Text(text = "Filter transactions", style = MaterialTheme.typography.headlineSmall)
            FilterChipGroup("Date", TxDatePreset.entries, state.filter.datePreset, ::datePresetLabel) { preset ->
                onUpdateFilter { it.copy(datePreset = preset) }
            }
            NullableChipGroup("Kind", TxKind.entries, state.filter.kind, ::txKindLabel) { kind ->
                onUpdateFilter { it.copy(kind = kind) }
            }
            NullableChipGroup("Source", Source.entries, state.filter.source, ::sourceLabel) { source ->
                onUpdateFilter { it.copy(source = source) }
            }
            AccountFilterRow(state = state, onUpdateFilter = onUpdateFilter)
            CategoryFilterRow(state = state, onUpdateFilter = onUpdateFilter)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = minText,
                    onValueChange = { raw ->
                        minText = raw
                        val parsed = raw.takeIf { it.isNotBlank() }?.let(Money::parsePaise)
                        onUpdateFilter { it.copy(minAmountPaise = parsed) }
                    },
                    label = { Text("Min ₹") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = maxText,
                    onValueChange = { raw ->
                        maxText = raw
                        val parsed = raw.takeIf { it.isNotBlank() }?.let(Money::parsePaise)
                        onUpdateFilter { it.copy(maxAmountPaise = parsed) }
                    },
                    label = { Text("Max ₹") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onClearAll, modifier = Modifier.weight(1f)) { Text("Reset") }
                Button(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Done") }
            }
        }
    }
}

@Composable
private fun <T> FilterChipGroup(
    label: String,
    options: List<T>,
    selected: T,
    textOf: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = { Text(textOf(option)) },
                )
            }
        }
    }
}

@Composable
private fun <T> NullableChipGroup(
    label: String,
    options: List<T>,
    selected: T?,
    textOf: (T) -> String,
    onSelect: (T?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text("All") })
            options.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = { Text(textOf(option)) },
                )
            }
        }
    }
}

@Composable
private fun AccountFilterRow(
    state: TransactionsUiState,
    onUpdateFilter: ((TransactionFilter) -> TransactionFilter) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = "Account", style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.filter.accountId == null,
                onClick = { onUpdateFilter { it.copy(accountId = null) } },
                label = { Text("All") },
            )
            state.accounts.forEach { account ->
                FilterChip(
                    selected = state.filter.accountId == account.id,
                    onClick = { onUpdateFilter { it.copy(accountId = account.id) } },
                    label = { Text(account.name) },
                )
            }
        }
    }
}

@Composable
private fun CategoryFilterRow(
    state: TransactionsUiState,
    onUpdateFilter: ((TransactionFilter) -> TransactionFilter) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = "Category", style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.filter.categoryId == null,
                onClick = { onUpdateFilter { it.copy(categoryId = null) } },
                label = { Text("All") },
            )
            state.categories.forEach { category ->
                FilterChip(
                    selected = state.filter.categoryId == category.id,
                    onClick = { onUpdateFilter { it.copy(categoryId = category.id) } },
                    label = { Text(category.name) },
                )
            }
        }
    }
}
