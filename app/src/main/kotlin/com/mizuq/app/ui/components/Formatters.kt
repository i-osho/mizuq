package com.mizuq.app.ui.components

import androidx.compose.ui.graphics.Color
import com.mizuq.domain.ledger.TxDatePreset
import com.mizuq.domain.model.AccountKind
import com.mizuq.domain.model.Source
import com.mizuq.domain.model.TxKind
import com.mizuq.domain.money.Money
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDateFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val fullDateFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val timeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

/** Official `#11181C` surface color from `mizuq.svg`. */
val MizuqBrandBackground: Color = Color(0xFF11181C)

/** Minimal curated swatch colors for user accounts and categories. */
val MizuqSwatches: List<String> =
    listOf("#E57373", "#81C784", "#64B5F6", "#BA68C8", "#FFB74D", "#4DB6AC", "#7986CB", "#90A4AE")

/** Parses a `#RRGGBB` hex string safely, falling back to [fallback]. */
fun parseHexColor(
    hex: String?,
    fallback: Color,
): Color {
    val clean = hex?.trim()?.removePrefix("#") ?: return fallback
    if (clean.length != 6) return fallback
    val rgb = clean.toLongOrNull(16) ?: return fallback
    return Color(0xFF000000L or rgb)
}

/** Converts paise to a plain editable decimal string without currency symbol or commas. */
fun paiseToInput(paise: Long): String {
    if (paise == 0L) return ""
    val neg = paise < 0L
    val absVal = kotlin.math.abs(paise)
    val rupees = absVal / Money.PAISE_PER_RUPEE
    val frac = absVal % Money.PAISE_PER_RUPEE
    val sign = if (neg) "-" else ""
    return if (frac == 0L) "$sign$rupees" else "$sign$rupees.${frac.toString().padStart(2, '0')}"
}

/** Returns a human-friendly date group header (`Today`, `Yesterday`, or `18 Dec 2026`). */
fun formatDateHeader(
    date: LocalDate,
    today: LocalDate,
): String =
    when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> date.format(fullDateFormatter)
    }

/** Formats an epoch timestamp as short local date (`18 Dec`). */
fun formatShortDate(
    epochMillis: Long,
    zone: ZoneId,
): String = Instant.ofEpochMilli(epochMillis).atZone(zone).format(shortDateFormatter)

/** Formats an epoch timestamp as local date (`18 Dec 2026`). */
fun formatFullDate(
    epochMillis: Long,
    zone: ZoneId,
): String = Instant.ofEpochMilli(epochMillis).atZone(zone).format(fullDateFormatter)

/** Formats an epoch timestamp as local time (`3:45 PM`). */
fun formatTime(
    epochMillis: Long,
    zone: ZoneId,
): String = Instant.ofEpochMilli(epochMillis).atZone(zone).format(timeFormatter)

fun accountKindLabel(kind: AccountKind): String =
    when (kind) {
        AccountKind.BANK -> "Bank"
        AccountKind.CASH -> "Cash"
        AccountKind.WALLET -> "Wallet"
        AccountKind.CARD -> "Card"
        AccountKind.CREDIT_CARD -> "Credit card"
        AccountKind.OTHER -> "Other"
    }

fun txKindLabel(kind: TxKind): String =
    when (kind) {
        TxKind.EXPENSE -> "Expense"
        TxKind.INCOME -> "Income"
        TxKind.TRANSFER -> "Transfer"
    }

fun sourceLabel(source: Source): String =
    when (source) {
        Source.MANUAL -> "Manual"
        Source.SMS -> "SMS"
        Source.EMAIL -> "Email"
        Source.CSV_IMPORT -> "CSV"
    }

fun datePresetLabel(preset: TxDatePreset): String =
    when (preset) {
        TxDatePreset.ALL -> "All time"
        TxDatePreset.THIS_MONTH -> "This month"
        TxDatePreset.LAST_MONTH -> "Last month"
        TxDatePreset.LAST_30_DAYS -> "Last 30 days"
    }
