package com.mizuq.app.ui.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mizuq.app.ui.components.BentoBadge
import com.mizuq.app.ui.components.BentoTile
import com.mizuq.app.ui.components.CycleRing
import com.mizuq.app.ui.components.SplitRupeeAmount
import com.mizuq.app.ui.components.accountKindLabel
import com.mizuq.app.ui.components.parseHexColor
import com.mizuq.app.ui.theme.LocalMizuqLedgerColors
import com.mizuq.app.ui.theme.MizuqInnerShape
import com.mizuq.domain.ledger.CreditCardStatementStatus
import com.mizuq.domain.model.AccountBalance
import com.mizuq.domain.money.Money
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val walletDateFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

/** Physical wallet deck card with tinted wash, split balance, circular cycle ring, and tactile action dock. */
@Composable
internal fun WalletAccountCard(
    balance: AccountBalance,
    cardStatus: CreditCardStatementStatus?,
    today: LocalDate,
    onHistory: () -> Unit,
    onTransfer: () -> Unit,
    onPayBill: () -> Unit,
    onEdit: () -> Unit,
    onToggleArchive: () -> Unit,
) {
    val account = balance.account
    val ledgerColors = LocalMizuqLedgerColors.current
    val accent = parseHexColor(account.color, ledgerColors.accent)
    val amountShown = cardStatus?.currentCycleSpendPaise ?: balance.balancePaise
    val hasDue = cardStatus != null && cardStatus.pendingRepaymentPaise > 0L

    BentoTile(
        modifier = Modifier.fillMaxWidth(),
        accentWash = accent,
        onClick = onHistory,
    ) {
        Column(modifier = Modifier.padding(top = 18.dp, start = 18.dp, end = 18.dp, bottom = 6.dp)) {
            WalletCardTopRow(
                name = if (account.archived) "${account.name} · Archived" else account.name,
                subtitle =
                    buildList {
                        add(accountKindLabel(account.kind).uppercase(Locale.ROOT))
                        account.bank?.let { add(it.uppercase(Locale.ROOT)) }
                    }.joinToString(" · "),
                tail = account.accountTail,
                accent = accent,
            )
            Spacer(modifier = Modifier.height(18.dp))
            WalletCardAmountRow(
                amountPaise = amountShown,
                caption = if (cardStatus != null) "CURRENT CYCLE SPEND" else "AVAILABLE BALANCE",
                cardStatus = cardStatus,
                today = today,
                hasDue = hasDue,
            )
            if (hasDue) {
                Spacer(modifier = Modifier.height(14.dp))
                WalletDuePill(
                    status = cardStatus,
                    onPayBill = onPayBill,
                )
            }
            if (cardStatus != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text =
                        "Cycle ${cardStatus.cycleStart.format(walletDateFormatter)} – " +
                            "${cardStatus.cycleEnd.format(walletDateFormatter)} · resets monthly",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = ledgerColors.hairline)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onHistory) { Text("History") }
                if (!account.archived && hasDue) {
                    TextButton(onClick = onPayBill) { Text("Pay bill") }
                } else if (!account.archived) {
                    TextButton(onClick = onTransfer) { Text("Transfer") }
                }
                TextButton(onClick = onEdit) { Text("Edit") }
                TextButton(onClick = onToggleArchive) { Text(if (account.archived) "Restore" else "Archive") }
            }
        }
    }
}

@Composable
private fun WalletCardTopRow(
    name: String,
    subtitle: String,
    tail: String?,
    accent: androidx.compose.ui.graphics.Color,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        BentoBadge(
            tint = accent,
            size = 42.dp,
            glyph = name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "A",
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        tail?.let {
            Text(
                text = "•••• $it",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun WalletCardAmountRow(
    amountPaise: Long,
    caption: String,
    cardStatus: CreditCardStatementStatus?,
    today: LocalDate,
    hasDue: Boolean,
) {
    val ledgerColors = LocalMizuqLedgerColors.current
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SplitRupeeAmount(amountPaise = amountPaise, mainSize = 30.sp, secondarySize = 17.sp)
        }
        if (cardStatus != null) {
            val totalDays = ChronoUnit.DAYS.between(cardStatus.cycleStart, cardStatus.cycleEnd).coerceAtLeast(1L)
            val elapsed = ChronoUnit.DAYS.between(cardStatus.cycleStart, today).coerceIn(0L, totalDays)
            val left = (totalDays - elapsed).coerceAtLeast(0L)
            CycleRing(
                fraction = elapsed.toFloat() / totalDays.toFloat(),
                color = if (hasDue) ledgerColors.expense else ledgerColors.accent,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                size = 58.dp,
                strokeWidth = 5.dp,
                centerLabel = "${left}d",
            )
        }
    }
}

@Composable
private fun WalletDuePill(
    status: CreditCardStatementStatus,
    onPayBill: () -> Unit,
) {
    val expense = LocalMizuqLedgerColors.current.expense
    val tag = if (status.isOverdue) "Overdue" else "Due ${status.prevDueDate.format(walletDateFormatter)}"
    Surface(
        shape = MizuqInnerShape,
        color = expense.copy(alpha = 0.14f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().clip(MizuqInnerShape).clickable(onClick = onPayBill),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(expense))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${Money.formatInr(status.pendingRepaymentPaise)} · $tag",
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = expense,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "Pay bill \u2192",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = expense,
            )
        }
    }
}
