package com.mizuq.app.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mizuq.app.ui.components.BentoTile
import com.mizuq.app.ui.components.SplitRupeeAmount
import com.mizuq.app.ui.components.parseHexColor
import com.mizuq.app.ui.theme.LocalMizuqLedgerColors
import com.mizuq.app.ui.theme.MizuqSpacing
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.Category
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.money.Money
import com.mizuq.domain.stats.AccountsSummary
import com.mizuq.domain.stats.BasicOverview
import com.mizuq.domain.stats.CategoryBreakdownItem
import java.time.ZoneId

private const val MAX_VISIBLE_CATEGORIES = 5

data class DonutSegment(
    val shareFraction: Float,
    val color: Color,
)

private enum class StatsTab(
    val label: String,
) {
    OVERVIEW("Overview"),
    FLOW("Flow"),
    PLACES("Places"),
    HABITS("Habits"),
}

@Composable
fun StatsScreen(
    onOpenCategoryTransactions: (CategoryId) -> Unit,
    viewModel: StatsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val zone = remember { ZoneId.systemDefault() }
    var activeTab by remember { mutableStateOf(StatsTab.OVERVIEW) }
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
        verticalArrangement = Arrangement.spacedBy(MizuqSpacing.md),
    ) {
        item {
            PresetAndAccountFilters(
                state = state,
                onSelectPreset = viewModel::selectPreset,
                onSelectAccount = viewModel::selectAccount,
            )
        }
        item {
            StatsTabSwitcher(selected = activeTab, onSelect = { activeTab = it })
        }
        statsTabBody(
            activeTab = activeTab,
            state = state,
            zone = zone,
            onEnableAdvanced = { viewModel.setAdvancedEnabled(true) },
            onOpenCategoryTransactions = onOpenCategoryTransactions,
        )
    }
}

private fun LazyListScope.statsTabBody(
    activeTab: StatsTab,
    state: StatsUiState,
    zone: ZoneId,
    onEnableAdvanced: () -> Unit,
    onOpenCategoryTransactions: (CategoryId) -> Unit,
) {
    val basic = state.basicStats
    if (basic == null) {
        item {
            Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                Text("Loading statistics…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    val advanced = state.advancedStats
    when (activeTab) {
        StatsTab.OVERVIEW -> {
            item {
                CategoryDonutBentoCard(
                    expense = advanced?.expenseByCategoryWithMom ?: basic.expenseByCategory,
                    income = advanced?.incomeByCategoryWithMom ?: basic.incomeByCategory,
                    categoriesById = state.categoriesById,
                    totalExpensePaise = basic.overview.totalExpensePaise,
                    totalIncomePaise = basic.overview.totalIncomePaise,
                    showMom = state.advancedEnabled && advanced != null,
                    onClickCategory = onOpenCategoryTransactions,
                )
            }
            item { OverviewBentoGrid(basic.overview, advanced?.savingsRate) }
            item { AccountsShareCard(basic.accounts) }
            if (!state.advancedEnabled || advanced == null) item { AdvancedOptInCard(onEnable = onEnableAdvanced) }
        }

        StatsTab.FLOW -> {
            if (!state.advancedEnabled || advanced == null) {
                item { AdvancedOptInCard(onEnable = onEnableAdvanced) }
            } else {
                item { AdvancedMomCard(advanced) }
                item { MonthlyTrendCard(advanced) }
                item { RecurringSubscriptionsCard(advanced) }
            }
        }

        StatsTab.PLACES -> {
            if (!state.advancedEnabled || advanced == null) {
                item { AdvancedOptInCard(onEnable = onEnableAdvanced) }
            } else {
                item { ExtremesCard(advanced, zone) }
                item { TopPlacesCard(advanced) }
            }
        }

        StatsTab.HABITS -> {
            if (!state.advancedEnabled || advanced == null) {
                item { AdvancedOptInCard(onEnable = onEnableAdvanced) }
            } else {
                item { TimePatternsCard(advanced) }
            }
        }
    }
}

@Composable
private fun StatsTabSwitcher(
    selected: StatsTab,
    onSelect: (StatsTab) -> Unit,
) {
    BentoTile(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            StatsTab.entries.forEach { tab ->
                val active = tab == selected
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent)
                            .clickable { onSelect(tab) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        color =
                            if (active) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun PresetAndAccountFilters(
    state: StatsUiState,
    onSelectPreset: (StatsPreset) -> Unit,
    onSelectAccount: (AccountId?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatsPreset.entries.forEach { preset ->
                FilterChip(
                    selected = state.preset == preset,
                    onClick = { onSelectPreset(preset) },
                    label = { Text(preset.label) },
                )
            }
        }
        if (state.accounts.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = state.selectedAccountId == null,
                    onClick = { onSelectAccount(null) },
                    label = { Text("All accounts") },
                )
                state.accounts.forEach { account ->
                    FilterChip(
                        selected = state.selectedAccountId == account.id,
                        onClick = { onSelectAccount(account.id) },
                        label = { Text(account.name) },
                    )
                }
            }
        }
    }
}

@Composable
private fun OverviewBentoGrid(
    overview: BasicOverview,
    savingsRate: Double?,
) {
    val ledgerColors = LocalMizuqLedgerColors.current
    Column(verticalArrangement = Arrangement.spacedBy(MizuqSpacing.md)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MizuqSpacing.md)) {
            KpiBentoTile("INCOME", overview.totalIncomePaise, ledgerColors.income, Modifier.weight(1f))
            KpiBentoTile("EXPENSE", overview.totalExpensePaise, ledgerColors.expense, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MizuqSpacing.md)) {
            KpiBentoTile("NET", overview.netPaise, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
            if (savingsRate != null) {
                BentoTile(modifier = Modifier.weight(1f)) {
                    Column(
                        modifier = Modifier.padding(MizuqSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "SAVINGS RATE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${formatOneDecimal(savingsRate * 100.0)}%",
                            style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                            color = ledgerColors.accent,
                        )
                    }
                }
            } else {
                KpiBentoTile("DAILY AVG", overview.dailyAvgExpensePaise, ledgerColors.accent, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun KpiBentoTile(
    label: String,
    amountPaise: Long,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    BentoTile(modifier = modifier) {
        Column(modifier = Modifier.padding(MizuqSpacing.lg), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SplitRupeeAmount(amountPaise = amountPaise, mainSize = 22.sp, secondarySize = 14.sp, color = valueColor)
        }
    }
}

@Composable
private fun CategoryDonutBentoCard(
    expense: List<CategoryBreakdownItem>,
    income: List<CategoryBreakdownItem>,
    categoriesById: Map<CategoryId, Category>,
    totalExpensePaise: Long,
    totalIncomePaise: Long,
    showMom: Boolean,
    onClickCategory: (CategoryId) -> Unit,
) {
    var showExpense by remember { mutableStateOf(true) }
    val rawItems = if (showExpense) expense else income
    val totalPaise = if (showExpense) totalExpensePaise else totalIncomePaise
    val groupedItems =
        remember(rawItems) {
            if (rawItems.size <= MAX_VISIBLE_CATEGORIES) {
                rawItems
            } else {
                val top = rawItems.take(MAX_VISIBLE_CATEGORIES)
                val rest = rawItems.drop(MAX_VISIBLE_CATEGORIES)
                val other =
                    CategoryBreakdownItem(
                        categoryId = null,
                        categoryName = "Other",
                        amountPaise = rest.sumOf { it.amountPaise },
                        sharePct = rest.sumOf { it.sharePct },
                        txnCount = rest.sumOf { it.txnCount },
                        momChangePct = null,
                    )
                top + other
            }
        }
    val ledgerColors = LocalMizuqLedgerColors.current
    val fallbackColor = if (showExpense) ledgerColors.expense else ledgerColors.income
    val segments =
        groupedItems.map { item ->
            DonutSegment(
                shareFraction = (item.sharePct / 100.0).toFloat(),
                color = parseHexColor(categoriesById[item.categoryId]?.color, fallbackColor),
            )
        }

    BentoTile(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(MizuqSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "CATEGORIES",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                FilterChip(selected = showExpense, onClick = { showExpense = true }, label = { Text("Expense") })
                Spacer(modifier = Modifier.width(6.dp))
                FilterChip(selected = !showExpense, onClick = { showExpense = false }, label = { Text("Income") })
            }
            CategoryDonutChart(
                segments = segments,
                totalPaise = totalPaise,
                centerCaption = if (showExpense) "SPENT" else "EARNED",
            )
            if (groupedItems.isEmpty()) {
                Text(
                    "No transactions in this range.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    groupedItems.forEachIndexed { idx, item ->
                        CategoryLegendRow(
                            item = item,
                            dotColor = segments[idx].color,
                            showMom = showMom,
                            onClick = item.categoryId?.let { id -> { onClickCategory(id) } },
                        )
                        if (idx < groupedItems.lastIndex) {
                            HorizontalDivider(color = ledgerColors.hairline)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryLegendRow(
    item: CategoryBreakdownItem,
    dotColor: Color,
    showMom: Boolean,
    onClick: (() -> Unit)?,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(dotColor))
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = item.categoryName,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        if (showMom && item.categoryId != null) {
            Text(
                text = formatPctOrNa(item.momChangePct),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
        Text(
            text = Money.formatInr(item.amountPaise),
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
            shape = CircleShape,
            color = dotColor.copy(alpha = 0.16f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Text(
                text = "${formatOneDecimal(item.sharePct)}%",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun AccountsShareCard(summary: AccountsSummary) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val accentFallback = LocalMizuqLedgerColors.current.accent
    BentoTile(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(MizuqSpacing.lg), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "ACCOUNTS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    Money.formatInr(summary.totalNetWorthPaise),
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (summary.accounts.isEmpty()) {
                Text(
                    "No active accounts yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                summary.accounts.forEach { item ->
                    val accent = parseHexColor(item.accountBalance.account.color, accentFallback)
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = item.accountBalance.account.name,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${formatOneDecimal(item.spendSharePct)}%",
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        ProportionalBar(
                            fraction = (item.spendSharePct / 100.0).toFloat(),
                            color = accent,
                            trackColor = trackColor,
                        )
                    }
                }
            }
        }
    }
}
