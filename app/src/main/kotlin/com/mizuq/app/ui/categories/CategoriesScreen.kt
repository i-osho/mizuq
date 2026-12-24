package com.mizuq.app.ui.categories

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mizuq.app.ui.components.MizuqSwatches
import com.mizuq.app.ui.components.parseHexColor
import com.mizuq.app.ui.theme.mizuqSwitchColors
import com.mizuq.domain.model.Category
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.CategoryKind
import com.mizuq.domain.money.Money
import com.mizuq.domain.stats.CategoryBreakdownItem
import java.util.Locale

private enum class CategoriesTab { SPENDING, MANAGE }

@Composable
fun CategoriesScreen(
    onOpenCategoryTransactions: (CategoryId) -> Unit,
    viewModel: CategoriesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var activeTab by remember { mutableStateOf(CategoriesTab.SPENDING) }
    val categoriesById = remember(state.categories) { state.categories.associateBy { it.id } }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = activeTab == CategoriesTab.SPENDING,
                onClick = { activeTab = CategoriesTab.SPENDING },
                label = { Text("This month") },
            )
            FilterChip(
                selected = activeTab == CategoriesTab.MANAGE,
                onClick = { activeTab = CategoriesTab.MANAGE },
                label = { Text("Manage") },
            )
            Spacer(modifier = Modifier.weight(1f))
            if (activeTab == CategoriesTab.MANAGE) {
                Button(onClick = { viewModel.openNew() }) { Text("+ New") }
            }
        }
        when (activeTab) {
            CategoriesTab.SPENDING -> {
                CategorySpendingList(
                    expense = state.expenseBreakdown,
                    income = state.incomeBreakdown,
                    categoriesById = categoriesById,
                    onClickCategory = onOpenCategoryTransactions,
                )
            }

            CategoriesTab.MANAGE -> {
                CategoryManageList(
                    state = state,
                    onToggleArchived = viewModel::toggleShowArchived,
                    onEdit = viewModel::openEdit,
                    onToggleArchive = { cat -> viewModel.setArchived(cat, !cat.archived) },
                )
            }
        }
    }

    if (state.isEditorOpen) {
        CategoryEditorDialog(
            state = state,
            onDismiss = viewModel::dismissEditor,
            onNameChange = viewModel::updateName,
            onKindChange = viewModel::updateKind,
            onColorChange = viewModel::updateColor,
            onSave = viewModel::saveCategory,
        )
    }
}

@Composable
private fun CategorySpendingList(
    expense: List<CategoryBreakdownItem>,
    income: List<CategoryBreakdownItem>,
    categoriesById: Map<CategoryId, Category>,
    onClickCategory: (CategoryId) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("Expense breakdown", style = MaterialTheme.typography.titleMedium) }
        if (expense.isEmpty()) {
            item {
                Text(
                    "No expenses recorded this month.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(expense, key = { "exp-${it.categoryId?.value ?: "uncat"}" }) { row ->
                CategoryShareRow(row, categoriesById[row.categoryId], onClickCategory)
            }
        }
        item {
            Text(
                "Income breakdown",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        if (income.isEmpty()) {
            item {
                Text(
                    "No income recorded this month.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(income, key = { "inc-${it.categoryId?.value ?: "uncat"}" }) { row ->
                CategoryShareRow(row, categoriesById[row.categoryId], onClickCategory)
            }
        }
    }
}

@Composable
private fun CategoryShareRow(
    row: CategoryBreakdownItem,
    category: Category?,
    onClickCategory: (CategoryId) -> Unit,
) {
    val dot = parseHexColor(category?.color, MaterialTheme.colorScheme.onSurfaceVariant)
    val clickable = row.categoryId != null
    Card(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(
                    if (clickable) {
                        Modifier.clickable { row.categoryId?.let(onClickCategory) }
                    } else {
                        Modifier
                    },
                ),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(dot))
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(category?.name ?: "Uncategorized", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "${row.txnCount} txn(s) · ${String.format(Locale.ENGLISH, "%.1f", row.sharePct)}%",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = Money.formatInr(row.amountPaise),
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun CategoryManageList(
    state: CategoriesUiState,
    onToggleArchived: () -> Unit,
    onEdit: (Category) -> Unit,
    onToggleArchive: (Category) -> Unit,
) {
    val visible =
        remember(state.categories, state.showArchived) {
            state.categories.filter { state.showArchived || !it.archived }
        }
    val expense = visible.filter { it.kind == CategoryKind.EXPENSE }
    val income = visible.filter { it.kind == CategoryKind.INCOME }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                Text("Show archived", style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = state.showArchived,
                    onCheckedChange = { onToggleArchived() },
                    colors = mizuqSwitchColors(),
                )
            }
        }
        item { Text("Expense", style = MaterialTheme.typography.titleMedium) }
        items(expense, key = { it.id.value }) { cat -> CategoryManageRow(cat, onEdit, onToggleArchive) }
        item {
            Text("Income", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
        }
        items(income, key = { it.id.value }) { cat -> CategoryManageRow(cat, onEdit, onToggleArchive) }
    }
}

@Composable
private fun CategoryManageRow(
    category: Category,
    onEdit: (Category) -> Unit,
    onToggleArchive: (Category) -> Unit,
) {
    val dot = parseHexColor(category.color, MaterialTheme.colorScheme.onSurfaceVariant)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(dot))
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = if (category.archived) "${category.name} (Archived)" else category.name,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { onEdit(category) }) { Text("Edit") }
            TextButton(onClick = { onToggleArchive(category) }) {
                Text(if (category.archived) "Restore" else "Archive")
            }
        }
    }
}

@Composable
private fun CategoryEditorDialog(
    state: CategoriesUiState,
    onDismiss: () -> Unit,
    onNameChange: (String) -> Unit,
    onKindChange: (CategoryKind) -> Unit,
    onColorChange: (String) -> Unit,
    onSave: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (state.editingCategory == null) "New category" else "Edit category") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = state.draftName,
                    onValueChange = onNameChange,
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.editingCategory == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CategoryKind.entries.forEach { kind ->
                            FilterChip(
                                selected = state.draftKind == kind,
                                onClick = { onKindChange(kind) },
                                label = { Text(if (kind == CategoryKind.EXPENSE) "Expense" else "Income") },
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MizuqSwatches.forEach { hex ->
                        val selected = state.draftColor.equals(hex, ignoreCase = true)
                        Box(
                            modifier =
                                Modifier
                                    .size(if (selected) 28.dp else 22.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(parseHexColor(hex, MaterialTheme.colorScheme.primary))
                                    .clickable { onColorChange(hex) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = state.draftName.isNotBlank()) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
