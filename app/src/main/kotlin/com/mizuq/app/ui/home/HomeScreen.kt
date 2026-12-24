package com.mizuq.app.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mizuq.app.ui.components.BentoAlertRibbon
import com.mizuq.app.ui.components.BentoBadge
import com.mizuq.app.ui.components.BentoTile
import com.mizuq.app.ui.components.CycleRing
import com.mizuq.app.ui.components.SplitRupeeAmount
import com.mizuq.app.ui.components.TransactionRow
import com.mizuq.app.ui.components.accountKindLabel
import com.mizuq.app.ui.components.parseHexColor
import com.mizuq.app.ui.theme.LocalMizuqLedgerColors
import com.mizuq.app.ui.theme.MizuqSpacing
import com.mizuq.domain.ledger.CreditCardStatementStatus
import com.mizuq.domain.model.AccountBalance
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxKind
import com.mizuq.domain.money.Money
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val dueShortFormatter = DateTimeFormatter.ofPattern("d MMM")
private const val HOME_RECENT_LIMIT = 8

@Composable
fun HomeScreen(
    onOpenAccountHistory: (AccountId) -> Unit,
    onOpenTransactions: () -> Unit,
    onOpenBackup: () -> Unit,
    onEditTransaction: (Transaction) -> Unit,
    onPayCreditCardBill: (AccountId, Long) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val ledgerColors = LocalMizuqLedgerColors.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                top = MizuqSpacing.sm,
                bottom = MizuqSpacing.bottomClearance + navBottom,
            ),
        verticalArrangement = Arrangement.spacedBy(MizuqSpacing.md),
    ) {
        item {
            HeroBalanceMasthead(state = state, onPulseClick = onOpenTransactions)
        }
        items(state.reminderCards, key = { "cc-rem-${it.first.id.value}" }) { (account, status) ->
            val tag = if (status.isOverdue) "overdue" else "due ${status.prevDueDate.format(dueShortFormatter)}"
            BentoAlertRibbon(
                dotColor = ledgerColors.expense,
                message = "${account.name} · ${Money.formatInr(status.pendingRepaymentPaise)} $tag",
                actionLabel = "Pay",
                onAction = { onPayCreditCardBill(account.id, status.pendingRepaymentPaise) },
                modifier = Modifier.padding(horizontal = MizuqSpacing.gutter),
            )
        }
        if (state.possibleDuplicateCount > 0) {
            item {
                BentoAlertRibbon(
                    dotColor = ledgerColors.warning,
                    message = "${state.possibleDuplicateCount} possible duplicate(s)",
                    actionLabel = "Review",
                    onAction = onOpenTransactions,
                    modifier = Modifier.padding(horizontal = MizuqSpacing.gutter),
                )
            }
        }
        if (state.showBackupReminder) {
            item {
                BentoAlertRibbon(
                    dotColor = ledgerColors.accent,
                    message = "Back up encrypted ledger",
                    actionLabel = "Back up",
                    onAction = onOpenBackup,
                    secondaryLabel = "Never",
                    onSecondary = viewModel::neverRemindBackup,
                    modifier = Modifier.padding(horizontal = MizuqSpacing.gutter),
                )
            }
        }
        item {
            HomeBentoGrid(
                state = state,
                today = today,
                onOpenTransactions = onOpenTransactions,
                onOpenAccountHistory = onOpenAccountHistory,
            )
        }
        if (state.accountBalances.size > 1) {
            item {
                AccountMiniStrip(
                    balances = state.accountBalances,
                    cardStatuses = state.cardStatuses,
                    onOpenAccountHistory = onOpenAccountHistory,
                )
            }
        }
        item {
            RecentLedgerSection(
                state = state,
                zone = zone,
                onOpenTransactions = onOpenTransactions,
                onEditTransaction = onEditTransaction,
            )
        }
    }
}

@Composable
private fun HeroBalanceMasthead(
    state: HomeUiState,
    onPulseClick: () -> Unit,
) {
    val ledgerColors = LocalMizuqLedgerColors.current
    val netDotColor =
        when {
            state.monthNetPaise > 0L -> ledgerColors.income
            state.monthNetPaise < 0L -> ledgerColors.expense
            else -> ledgerColors.accent
        }
    val pulseText =
        when {
            state.errorMessage != null -> state.errorMessage.orEmpty()
            !state.isReady -> ""
            state.accountBalances.isEmpty() -> "Open Accounts tab to get started"
            else -> "${state.monthTxnCount} txns · ${Money.formatInr(state.monthNetPaise)} this mo"
        }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = MizuqSpacing.gutter, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "NET WORTH",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SplitRupeeAmount(
            amountPaise = state.totalBalancePaise,
            mainSize = 42.sp,
            secondarySize = 22.sp,
        )
        if (pulseText.isNotEmpty()) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onPulseClick),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(netDotColor))
                    Text(
                        text = pulseText,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeBentoGrid(
    state: HomeUiState,
    today: LocalDate,
    onOpenTransactions: () -> Unit,
    onOpenAccountHistory: (AccountId) -> Unit,
) {
    val featured =
        state.accountBalances.firstOrNull { (state.cardStatuses[it.account.id]?.pendingRepaymentPaise ?: 0L) > 0L }
            ?: state.accountBalances.firstOrNull()
    val featuredStatus = featured?.let { state.cardStatuses[it.account.id] }
    val largestRecent =
        remember(state.recentTransactions) {
            state.recentTransactions
                .filter { it.kind == TxKind.EXPENSE }
                .maxByOrNull { it.amountPaise }
        }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = MizuqSpacing.gutter),
        verticalArrangement = Arrangement.spacedBy(MizuqSpacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(158.dp),
            horizontalArrangement = Arrangement.spacedBy(MizuqSpacing.md),
        ) {
            MonthFlowBentoTile(
                state = state,
                onClick = onOpenTransactions,
                modifier = Modifier.weight(1.08f).fillMaxHeight(),
            )
            FeaturedAccountBentoTile(
                item = featured,
                cardStatus = featuredStatus,
                today = today,
                onClick = { featured?.let { onOpenAccountHistory(it.account.id) } },
                modifier = Modifier.weight(0.92f).fillMaxHeight(),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(106.dp),
            horizontalArrangement = Arrangement.spacedBy(MizuqSpacing.md),
        ) {
            DailyPaceBentoTile(
                expensePaise = state.monthExpensePaise,
                today = today,
                onClick = onOpenTransactions,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            LargestSpendBentoTile(
                tx = largestRecent,
                accountCount = state.accountBalances.size,
                onClick = onOpenTransactions,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun MonthFlowBentoTile(
    state: HomeUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ledgerColors = LocalMizuqLedgerColors.current
    val maxVal = maxOf(state.monthIncomePaise, state.monthExpensePaise, 1L).toFloat()
    val inFrac = (state.monthIncomePaise.toFloat() / maxVal).coerceIn(0.06f, 1f)
    val outFrac = (state.monthExpensePaise.toFloat() / maxVal).coerceIn(0.06f, 1f)

    BentoTile(modifier = modifier, onClick = onClick) {
        Column(
            modifier = Modifier.fillMaxSize().padding(MizuqSpacing.lg),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "THIS MONTH",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Canvas(modifier = Modifier.size(width = 24.dp, height = 28.dp)) {
                    val barW = 8.dp.toPx()
                    val r = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    val inH = (size.height * inFrac).coerceAtLeast(barW)
                    val outH = (size.height * outFrac).coerceAtLeast(barW)
                    drawRoundRect(
                        color = ledgerColors.income.copy(alpha = if (state.monthIncomePaise > 0L) 1f else 0.25f),
                        topLeft = Offset(0f, size.height - inH),
                        size = Size(barW, inH),
                        cornerRadius = r,
                    )
                    drawRoundRect(
                        color = ledgerColors.expense.copy(alpha = if (state.monthExpensePaise > 0L) 1f else 0.25f),
                        topLeft = Offset(size.width - barW, size.height - outH),
                        size = Size(barW, outH),
                        cornerRadius = r,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Spent",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SplitRupeeAmount(
                    amountPaise = state.monthExpensePaise,
                    mainSize = 24.sp,
                    secondarySize = 14.sp,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = "In ${Money.formatInr(state.monthIncomePaise, showTrailingZeroPaise = false)}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = ledgerColors.income,
                    )
                    Text(
                        text = "${state.monthTxnCount} txns",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun FeaturedAccountBentoTile(
    item: AccountBalance?,
    cardStatus: CreditCardStatementStatus?,
    today: LocalDate,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ledgerColors = LocalMizuqLedgerColors.current
    if (item == null) {
        EmptyFeaturedAccountTile(modifier = modifier)
        return
    }
    val accent = parseHexColor(item.account.color, ledgerColors.accent)
    val amount = cardStatus?.currentCycleSpendPaise ?: item.balancePaise
    val hasDue = cardStatus != null && cardStatus.pendingRepaymentPaise > 0L

    BentoTile(modifier = modifier, accentWash = accent, onClick = onClick) {
        Column(
            modifier = Modifier.fillMaxSize().padding(MizuqSpacing.lg),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (cardStatus != null) {
                    val total = ChronoUnit.DAYS.between(cardStatus.cycleStart, cardStatus.cycleEnd).coerceAtLeast(1L)
                    val elapsed = ChronoUnit.DAYS.between(cardStatus.cycleStart, today).coerceIn(0L, total)
                    val left = (total - elapsed).coerceAtLeast(0L)
                    CycleRing(
                        fraction = elapsed.toFloat() / total.toFloat(),
                        color = if (hasDue) ledgerColors.expense else ledgerColors.accent,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        size = 42.dp,
                        strokeWidth = 4.dp,
                        centerLabel = "${left}d",
                    )
                } else {
                    BentoBadge(
                        tint = accent,
                        size = 38.dp,
                        glyph =
                            item.account.name
                                .firstOrNull { it.isLetterOrDigit() }
                                ?.uppercase() ?: "A",
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                item.account.accountTail?.let { tail ->
                    Text(
                        text = "•$tail",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.account.name,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                SplitRupeeAmount(amountPaise = amount, mainSize = 20.sp, secondarySize = 13.sp)
                Text(
                    text =
                        if (hasDue) {
                            "Due ${Money.formatInr(cardStatus.pendingRepaymentPaise, showTrailingZeroPaise = false)}"
                        } else if (cardStatus != null) {
                            "Cycle spend"
                        } else {
                            accountKindLabel(item.account.kind)
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hasDue) ledgerColors.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun EmptyFeaturedAccountTile(modifier: Modifier = Modifier) {
    BentoTile(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxSize().padding(MizuqSpacing.lg),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "ACCOUNTS",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Add one in Accounts",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DailyPaceBentoTile(
    expensePaise: Long,
    today: LocalDate,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dayOfMonth = today.dayOfMonth.coerceAtLeast(1)
    val daysInMonth = today.lengthOfMonth().coerceAtLeast(1)
    val dailyAvg = expensePaise / dayOfMonth
    val progress = dayOfMonth.toFloat() / daysInMonth.toFloat()
    val accent = LocalMizuqLedgerColors.current.accent

    BentoTile(modifier = modifier, onClick = onClick) {
        Column(
            modifier = Modifier.fillMaxSize().padding(MizuqSpacing.lg),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "DAILY PACE",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    SplitRupeeAmount(amountPaise = dailyAvg, mainSize = 20.sp, secondarySize = 13.sp)
                    Text(
                        text = "/d",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth(progress.coerceIn(0.04f, 1f))
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(accent),
                    )
                }
            }
        }
    }
}

@Composable
private fun LargestSpendBentoTile(
    tx: Transaction?,
    accountCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ledgerColors = LocalMizuqLedgerColors.current
    BentoTile(modifier = modifier, onClick = onClick) {
        Column(
            modifier = Modifier.fillMaxSize().padding(MizuqSpacing.lg),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (tx != null) "TOP EXPENSE" else "ACCOUNTS",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (tx != null) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SplitRupeeAmount(
                        amountPaise = tx.amountPaise,
                        mainSize = 20.sp,
                        secondarySize = 13.sp,
                        color = ledgerColors.expense,
                    )
                    Text(
                        text = tx.merchant ?: tx.merchantRaw ?: "Expense",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Text(
                    text = "$accountCount active",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
private fun AccountMiniStrip(
    balances: List<AccountBalance>,
    cardStatuses: Map<AccountId, CreditCardStatementStatus>,
    onOpenAccountHistory: (AccountId) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = MizuqSpacing.gutter),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(balances, key = { it.account.id.value }) { item ->
            val accent = parseHexColor(item.account.color, LocalMizuqLedgerColors.current.accent)
            val status = cardStatuses[item.account.id]
            val shown = status?.currentCycleSpendPaise ?: item.balancePaise
            BentoTile(
                modifier = Modifier.width(164.dp),
                onClick = { onOpenAccountHistory(item.account.id) },
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BentoBadge(
                        tint = accent,
                        size = 32.dp,
                        glyph =
                            item.account.name
                                .firstOrNull { it.isLetterOrDigit() }
                                ?.uppercase() ?: "A",
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = item.account.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = Money.formatInr(shown, showTrailingZeroPaise = false),
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentLedgerSection(
    state: HomeUiState,
    zone: ZoneId,
    onOpenTransactions: () -> Unit,
    onEditTransaction: (Transaction) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = MizuqSpacing.gutter)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "RECENT",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpenTransactions) { Text("See all") }
        }
        BentoTile(modifier = Modifier.fillMaxWidth()) {
            val visible = state.recentTransactions.take(HOME_RECENT_LIMIT)
            if (visible.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text =
                            if (state.accountBalances.isNotEmpty()) {
                                "No transactions yet. Tap + to add one."
                            } else {
                                "Add an account in Accounts to start."
                            },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                visible.forEachIndexed { idx, tx ->
                    TransactionRow(
                        transaction = tx,
                        account = state.accountsById[tx.accountId.value],
                        transferAccount = tx.transferAccountId?.let { state.accountsById[it.value] },
                        category = tx.categoryId?.let { state.categoriesById[it] },
                        zone = zone,
                        onClick = { onEditTransaction(tx) },
                        horizontalPadding = 16.dp,
                    )
                    if (idx < visible.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 66.dp, end = 16.dp),
                            color = LocalMizuqLedgerColors.current.hairline,
                        )
                    }
                }
            }
        }
    }
}
