/*
 * Pure RFC-4180 CSV exporter for unencrypted transaction export with formula-injection protection.
 */
package com.mizuq.domain.backup

import com.mizuq.domain.model.Account
import com.mizuq.domain.model.Category
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.money.Money
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Formats ledger transactions into an unencrypted CSV file using exact integer paise formatting
 * and spreadsheet formula-injection neutralization.
 */
public object CsvExporter {
    private val dateTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

    private const val HEADER =
        "date,time,kind,amount_inr,account,transfer_account,category,merchant,merchant_raw,source,reference,note,user_edited"

    /** Exports [transactions] sorted chronologically ascending using [zone] for date/time columns. */
    public fun export(
        transactions: List<Transaction>,
        accountsById: Map<String, Account>,
        categoriesById: Map<CategoryId, Category>,
        zone: ZoneId,
    ): String {
        val sb = StringBuilder()
        sb.append(HEADER).append('\n')
        transactions.sortedBy { it.occurredAt }.forEach { tx ->
            val dt = Instant.ofEpochMilli(tx.occurredAt).atZone(zone)
            val dateText = dt.toLocalDate().toString()
            val timeText = dt.format(dateTimeFormatter).substringAfter(' ')
            val amountText = Money.formatInr(tx.amountPaise, includeSymbol = false).replace(",", "")
            val row =
                listOf(
                    dateText,
                    timeText,
                    tx.kind.name.lowercase(Locale.ROOT),
                    amountText,
                    escapeText(accountsById[tx.accountId.value]?.name.orEmpty()),
                    escapeText(tx.transferAccountId?.let { accountsById[it.value]?.name }.orEmpty()),
                    escapeText(tx.categoryId?.let { categoriesById[it]?.name }.orEmpty()),
                    escapeText(tx.merchant.orEmpty()),
                    escapeText(tx.merchantRaw.orEmpty()),
                    tx.source.name.lowercase(Locale.ROOT),
                    escapeText(tx.dedupeKey.orEmpty()),
                    escapeText(tx.note.orEmpty()),
                    tx.userEdited.toString(),
                )
            sb.append(row.joinToString(",")).append('\n')
        }
        return sb.toString()
    }

    /** Escapes CSV delimiters and neutralizes spreadsheet formulas (`=`, `+`, `-`, `@`, `\t`, `\r`). */
    public fun escapeText(raw: String): String {
        val neutralized =
            if (raw.isNotEmpty() && raw[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) {
                "'$raw"
            } else {
                raw
            }
        val needsQuotes =
            neutralized.contains(',') ||
                neutralized.contains('"') ||
                neutralized.contains('\n') ||
                neutralized.contains('\r')
        return if (needsQuotes) {
            val q = '"'
            "$q${neutralized.replace(q.toString(), "$q$q")}$q"
        } else {
            neutralized
        }
    }
}
