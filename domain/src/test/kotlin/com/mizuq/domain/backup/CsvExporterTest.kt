package com.mizuq.domain.backup

import com.mizuq.domain.model.Account
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.AccountKind
import com.mizuq.domain.model.Category
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.CategoryKind
import com.mizuq.domain.model.CategorySource
import com.mizuq.domain.model.Source
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxId
import com.mizuq.domain.model.TxKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.ZoneId

class CsvExporterTest {
    @Test
    fun formatsExactAmountsNeutralizesFormulasAndEscapesCommas() {
        val zone = ZoneId.of("Asia/Kolkata")
        val acc =
            Account(
                AccountId("a1"),
                "HDFC, Main",
                AccountKind.BANK,
                "INR",
                0L,
                "hdfc",
                "1234",
                null,
                null,
                0,
                false,
                1L,
                1L,
            )
        val cat = Category(CategoryId("food"), "Food", CategoryKind.EXPENSE, null, null, true, false)
        val tx =
            Transaction(
                id = TxId("t1"),
                accountId = acc.id,
                kind = TxKind.EXPENSE,
                amountPaise = 123_450L,
                occurredAt = Instant.parse("2026-12-21T10:30:00Z").toEpochMilli(),
                transferAccountId = null,
                dedupeKey = "400100000001",
                merchantRaw = "=CMD|'foo'!A0",
                merchant = "Cafe \"One\"",
                categoryId = cat.id,
                categorySource = CategorySource.MANUAL,
                source = Source.SMS,
                rawTextHash = "abc",
                note = "line1\nline2",
                userEdited = true,
                possibleDuplicateOf = null,
                createdAt = 1L,
                updatedAt = 1L,
            )

        val csv = CsvExporter.export(listOf(tx), mapOf(acc.id.value to acc), mapOf(cat.id to cat), zone)
        val lines = csv.trimEnd('\n').split('\n')
        assertTrue(lines[0].startsWith("date,time,kind,amount_inr,account"))
        assertTrue(csv.contains("2026-12-21,16:00:00,expense,1234.50,\"HDFC, Main\""))
        val q = '"'
        val nl = '\n'
        assertTrue(csv.contains(",'=CMD|'foo'!A0,"))
        assertTrue(csv.contains("${q}Cafe $q${q}One$q$q$q"))
        assertTrue(csv.contains("${q}line1${nl}line2$q"))
        assertEquals("'=SUM(A1:A2)", CsvExporter.escapeText("=SUM(A1:A2)"))
    }
}
