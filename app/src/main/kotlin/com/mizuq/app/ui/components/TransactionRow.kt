package com.mizuq.app.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mizuq.app.ui.theme.LocalMizuqLedgerColors
import com.mizuq.app.ui.theme.MizuqSpacing
import com.mizuq.domain.model.Account
import com.mizuq.domain.model.Category
import com.mizuq.domain.model.Source
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxKind
import com.mizuq.domain.money.Money
import java.time.ZoneId
import java.util.Locale

private data class TransactionRowDisplay(
    val title: String,
    val subtitle: String,
    val amountText: String,
    val amountColor: Color,
    val badgeColor: Color,
    val badgeGlyph: String,
    val isTransfer: Boolean,
)

/** Reusable Bento ledger row with squircle monogram/transfer badge and tabular INR amount. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TransactionRow(
    transaction: Transaction,
    account: Account?,
    transferAccount: Account?,
    category: Category?,
    zone: ZoneId,
    onClick: () -> Unit,
    onLongClick: () -> Unit = onClick,
    horizontalPadding: Dp = MizuqSpacing.lg,
    modifier: Modifier = Modifier,
) {
    val display = buildRowDisplay(transaction, account, transferAccount, category, zone)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = horizontalPadding, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BentoBadge(
            tint = display.badgeColor,
            size = 38.dp,
            glyph = if (display.isTransfer) null else display.badgeGlyph,
            icon = if (display.isTransfer) MizuqIcons.Transfer else null,
        )
        Spacer(modifier = Modifier.width(MizuqSpacing.md))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = display.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = display.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val note = transaction.note
            if (!note.isNullOrBlank()) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.width(MizuqSpacing.md))
        Text(
            text = display.amountText,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = display.amountColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun buildRowDisplay(
    transaction: Transaction,
    account: Account?,
    transferAccount: Account?,
    category: Category?,
    zone: ZoneId,
): TransactionRowDisplay {
    val ledgerColors = LocalMizuqLedgerColors.current
    val isTransfer = transaction.kind == TxKind.TRANSFER
    val title =
        if (isTransfer) {
            "${account?.name ?: "Account"} \u2192 ${transferAccount?.name ?: "Account"}"
        } else {
            transaction.merchant ?: transaction.merchantRaw ?: category?.name ?: "Uncategorized"
        }
    val prefix =
        when (transaction.kind) {
            TxKind.INCOME -> "+"
            TxKind.EXPENSE -> "\u2212"
            TxKind.TRANSFER -> ""
        }
    val amountColor =
        when (transaction.kind) {
            TxKind.INCOME -> ledgerColors.income
            TxKind.EXPENSE -> ledgerColors.expense
            TxKind.TRANSFER -> MaterialTheme.colorScheme.onSurface
        }
    val badgeColor =
        if (isTransfer) {
            ledgerColors.accent
        } else {
            parseHexColor(category?.color, MaterialTheme.colorScheme.onSurfaceVariant)
        }
    val badgeGlyph =
        title
            .firstOrNull { it.isLetterOrDigit() }
            ?.uppercaseChar()
            ?.toString()
            ?.uppercase(Locale.ROOT)
            ?: "?"
    val subtitle =
        buildList {
            if (!isTransfer) {
                account?.name?.let(::add)
                category?.name?.let(::add)
            }
            add(formatTime(transaction.occurredAt, zone))
            if (transaction.source != Source.MANUAL) add(sourceLabel(transaction.source))
            if (transaction.userEdited) add("Edited")
        }.joinToString(" · ")
    return TransactionRowDisplay(
        title = title,
        subtitle = subtitle,
        amountText = "$prefix${Money.formatInr(transaction.amountPaise)}",
        amountColor = amountColor,
        badgeColor = badgeColor,
        badgeGlyph = badgeGlyph,
        isTransfer = isTransfer,
    )
}
