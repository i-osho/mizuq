package com.mizuq.app.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mizuq.app.ui.components.BentoBadge
import com.mizuq.app.ui.components.BentoTile
import com.mizuq.app.ui.components.SplitRupeeAmount
import com.mizuq.app.ui.components.formatShortDate
import com.mizuq.app.ui.theme.LocalMizuqLedgerColors
import com.mizuq.app.ui.theme.MizuqSpacing
import com.mizuq.domain.money.Money
import com.mizuq.domain.recurring.Cadence
import com.mizuq.domain.stats.AdvancedStats
import com.mizuq.domain.stats.MomMode
import com.mizuq.domain.stats.TopMerchantItem
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val recurringDateFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

/** Opt-in banner shown on Statistics while `advanced_stats_enabled` is false. */
@Composable
fun AdvancedOptInCard(onEnable: () -> Unit) {
    BentoTile(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(MizuqSpacing.lg), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "ADVANCED ANALYTICS",
                style = MaterialTheme.typography.labelSmall,
                color = LocalMizuqLedgerColors.current.accent,
            )
            Text(
                text = "Unlock Flow, Places & Habits",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text =
                    "Savings rate, month-over-month deltas, 12-month trends, top merchants, extremes, " +
                        "weekday/hour patterns, and recurring subscription detection. Runs 100% locally.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onEnable, shape = CircleShape, modifier = Modifier.fillMaxWidth()) {
                Text("Enable advanced statistics")
            }
        }
    }
}

/** Savings rate and month-over-month deltas with UI-generated insight text. */
@Composable
fun AdvancedMomCard(advanced: AdvancedStats) {
    val mom = advanced.momComparison
    val modeLabel = if (mom.mode == MomMode.MONTH_TO_DATE) "Month-to-date" else "Full month"
    val savingsText = advanced.savingsRate?.let { "${formatOneDecimal(it * 100.0)}%" } ?: "N/A"
    val expPct = mom.expenseChangePct
    val insight =
        when {
            expPct == null -> "No previous-period expense baseline yet."
            expPct > 0.0 -> "Spending is ${formatOneDecimal(expPct)}% higher than the previous period."
            expPct < 0.0 -> "Spending is ${formatOneDecimal(-expPct)}% lower than the previous period."
            else -> "Spending matches the previous period."
        }

    BentoTile(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(MizuqSpacing.lg), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "SAVINGS & MOM",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    modeLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StatCell("Savings rate", savingsText)
                StatCell("Income MoM", formatPctOrNa(mom.incomeChangePct))
                StatCell("Expense MoM", formatPctOrNa(mom.expenseChangePct))
            }
            Text(
                text = insight,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 12-month Income vs Expense vertical bar trend chart. */
@Composable
fun MonthlyTrendCard(advanced: AdvancedStats) {
    val ledgerColors = LocalMizuqLedgerColors.current
    BentoTile(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(MizuqSpacing.lg), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "MONTHLY TREND",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text("In", style = MaterialTheme.typography.bodySmall, color = ledgerColors.income)
                Text(
                    " / ",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("Out", style = MaterialTheme.typography.bodySmall, color = ledgerColors.expense)
            }
            if (advanced.monthlyTrend.isEmpty()) {
                Text(
                    "Not enough data for a monthly trend yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                MonthlyTrendChart(points = advanced.monthlyTrend)
            }
        }
    }
}

/** Top merchants by visit count or total amount with proportional ranking bars. */
@Composable
fun TopPlacesCard(advanced: AdvancedStats) {
    var byCount by remember { mutableStateOf(true) }
    val items = if (byCount) advanced.topPlaces.byCount else advanced.topPlaces.byAmount
    val mostVisited = advanced.topPlaces.mostVisited
    val ledgerColors = LocalMizuqLedgerColors.current
    val maxAmt = items.maxOfOrNull { it.totalPaise }?.coerceAtLeast(1L) ?: 1L

    BentoTile(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(MizuqSpacing.lg), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "TOP PLACES",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                FilterChip(selected = byCount, onClick = { byCount = true }, label = { Text("Visits") })
                Spacer(modifier = Modifier.width(6.dp))
                FilterChip(selected = !byCount, onClick = { byCount = false }, label = { Text("Amount") })
            }
            if (mostVisited != null) {
                Text(
                    text = "Most visited: ${mostVisited.merchant} (${mostVisited.txnCount}x)",
                    style = MaterialTheme.typography.bodySmall,
                    color = ledgerColors.accent,
                )
            }
            if (items.isEmpty()) {
                Text(
                    "No merchant-tagged expenses in this range.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val visible = items.take(8)
                visible.forEachIndexed { idx, row ->
                    MerchantRow(row, maxAmt = maxAmt)
                    if (idx < visible.lastIndex) HorizontalDivider(color = ledgerColors.hairline)
                }
            }
        }
    }
}

@Composable
private fun MerchantRow(
    item: TopMerchantItem,
    maxAmt: Long,
) {
    val ledgerColors = LocalMizuqLedgerColors.current
    val glyph = item.merchant.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "M"
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BentoBadge(tint = ledgerColors.accent, size = 34.dp, glyph = glyph)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(item.merchant, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    "${item.txnCount} visits · avg ${Money.formatInr(item.avgSpendPerVisitPaise)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                Money.formatInr(item.totalPaise),
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
            )
        }
        ProportionalBar(
            fraction = item.totalPaise.toFloat() / maxAmt.toFloat(),
            color = ledgerColors.accent,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
    }
}

/** 2-column extremes & averages Bento tiles. */
@Composable
fun ExtremesCard(
    advanced: AdvancedStats,
    zone: ZoneId,
) {
    val ex = advanced.extremes
    val ledgerColors = LocalMizuqLedgerColors.current
    Column(verticalArrangement = Arrangement.spacedBy(MizuqSpacing.md)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MizuqSpacing.md)) {
            BentoTile(modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(MizuqSpacing.lg), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "AVG EXPENSE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SplitRupeeAmount(ex.averageExpensePaise, mainSize = 22.sp, secondarySize = 14.sp)
                }
            }
            BentoTile(modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(MizuqSpacing.lg), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "MEDIAN",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ex.medianExpensePaise?.let {
                        SplitRupeeAmount(it, mainSize = 22.sp, secondarySize = 14.sp, color = ledgerColors.accent)
                    } ?: Text("N/A", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        BentoTile(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(MizuqSpacing.lg), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "EXTREMES",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ex.biggestExpense?.let { row ->
                    Text(
                        "Largest expense: ${Money.formatInr(row.amountPaise)} · " +
                            "${row.merchant ?: "Uncategorized"} (${formatShortDate(row.occurredAt, zone)})",
                        style = MaterialTheme.typography.bodySmall,
                        color = ledgerColors.expense,
                    )
                }
                ex.biggestIncome?.let { row ->
                    Text(
                        "Largest income: ${Money.formatInr(row.amountPaise)} · " +
                            "${row.merchant ?: "Uncategorized"} (${formatShortDate(row.occurredAt, zone)})",
                        style = MaterialTheme.typography.bodySmall,
                        color = ledgerColors.income,
                    )
                }
            }
        }
    }
}

/** Weekday, hour-of-day, and day-of-month peak-highlighted distributions plus no-spend streak tiles. */
@Composable
fun TimePatternsCard(advanced: AdvancedStats) {
    val tp = advanced.timePatterns
    val byDay = tp.byWeekday.associateBy { it.dayOfWeek }
    val weekdayValues = DayOfWeek.entries.map { byDay[it]?.totalPaise ?: 0L }
    val hourValues = (0..23).map { tp.byHour[it] ?: 0L }
    val domValues = (1..31).map { tp.byDayOfMonth[it] ?: 0L }
    val ledgerColors = LocalMizuqLedgerColors.current

    Column(verticalArrangement = Arrangement.spacedBy(MizuqSpacing.md)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MizuqSpacing.md)) {
            BentoTile(modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(MizuqSpacing.lg), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "NO-SPEND DAYS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "${tp.noSpendDays}",
                        style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                        color = ledgerColors.income,
                    )
                }
            }
            BentoTile(modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(MizuqSpacing.lg), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "BEST STREAK",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "${tp.longestNoSpendStreak}d",
                        style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                        color = ledgerColors.accent,
                    )
                }
            }
        }
        BentoTile(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(MizuqSpacing.lg), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    "BY WEEKDAY",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DistributionBarChart(weekdayValues, listOf("M", "T", "W", "T", "F", "S", "S"), ledgerColors.accent)
                Text(
                    "BY HOUR OF DAY",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DistributionBarChart(hourValues, listOf("0h", "6h", "12h", "18h", "23h"), ledgerColors.income)
                Text(
                    "BY DAY OF MONTH",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DistributionBarChart(domValues, listOf("1", "10", "20", "31"), ledgerColors.expense)
            }
        }
    }
}

/** Recurring subscriptions list with monthly commitment hero and squircle badges. */
@Composable
fun RecurringSubscriptionsCard(advanced: AdvancedStats) {
    val rec = advanced.recurring
    val ledgerColors = LocalMizuqLedgerColors.current
    BentoTile(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(MizuqSpacing.lg), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "RECURRING",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${Money.formatInr(rec.estimatedMonthlyCommitmentPaise)}/mo",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = ledgerColors.accent,
                )
            }
            if (rec.subscriptions.isEmpty()) {
                Text(
                    "No recurring payments detected yet (needs 3+ matching entries).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                rec.subscriptions.forEachIndexed { idx, sub ->
                    val cadenceLabel =
                        when (sub.cadence) {
                            Cadence.WEEKLY -> "Weekly"
                            Cadence.MONTHLY -> "Monthly"
                            Cadence.YEARLY -> "Yearly"
                        }
                    val glyph = sub.merchant.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "R"
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        BentoBadge(tint = ledgerColors.accent, size = 34.dp, glyph = glyph)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                sub.merchant,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                "$cadenceLabel · next ${sub.nextExpectedDate.format(recurringDateFormatter)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            Money.formatInr(sub.typicalAmountPaise),
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (idx < rec.subscriptions.lastIndex) HorizontalDivider(color = ledgerColors.hairline)
                }
            }
        }
    }
}

@Composable
internal fun StatCell(
    label: String,
    value: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
        )
    }
}

internal fun formatOneDecimal(value: Double): String = String.format(Locale.ENGLISH, "%.1f", value)

internal fun formatPctOrNa(pct: Double?): String =
    when {
        pct == null -> "N/A"
        pct > 0.0 -> "+${formatOneDecimal(pct)}%"
        else -> "${formatOneDecimal(pct)}%"
    }
