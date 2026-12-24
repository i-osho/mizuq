package com.mizuq.domain.dedupe

import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.CategorySource
import com.mizuq.domain.model.Source
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxId
import com.mizuq.domain.model.TxKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DedupeEngineTest {
    private val baseTx =
        Transaction(
            id = TxId("tx-1"),
            accountId = AccountId("acc-1"),
            kind = TxKind.EXPENSE,
            amountPaise = 25000L,
            occurredAt = 1_000_000L,
            transferAccountId = null,
            dedupeKey = "400100000001",
            merchantRaw = "DEMO CAFE",
            merchant = null,
            categoryId = null,
            categorySource = CategorySource.RULE,
            source = Source.SMS,
            rawTextHash = "hash-1",
            note = null,
            userEdited = false,
            possibleDuplicateOf = null,
            createdAt = 1_000_000L,
            updatedAt = 1_000_000L,
        )

    private val baseIncoming =
        IncomingCandidate(
            accountId = "acc-1",
            kind = TxKind.EXPENSE,
            amountPaise = 25000L,
            occurredAt = 1_060_000L,
            dedupeKey = "400100000001",
            rawTextHash = "hash-2",
            merchantRaw = "DEMO COFFEE SHOP FULL",
            merchant = "Demo Cafe",
            categoryId = "food",
        )

    @Test
    fun `suppressed keys match rawTextHash or dedupeKey`() {
        val suppressed = setOf("hash-x", "400100000999")
        assertTrue(DedupeEngine.isSuppressed("hash-x", null, suppressed))
        assertTrue(DedupeEngine.isSuppressed(null, "400100000999", suppressed))
        assertFalse(DedupeEngine.isSuppressed("other", "other-ref", suppressed))
    }

    @Test
    fun `exact rawTextHash takes precedence over reference match`() {
        val incoming = baseIncoming.copy(rawTextHash = "hash-1")
        val match = DedupeEngine.findMatch(incoming, listOf(baseTx))
        assertInstanceOf(DedupeMatch.ExactDuplicate::class.java, match)
    }

    @Test
    fun `same reference merges automatic transactions and fills empty fields only`() {
        val match = DedupeEngine.findMatch(baseIncoming, listOf(baseTx))
        val merge = assertInstanceOf(DedupeMatch.MergeInto::class.java, match)
        val merged = DedupeEngine.mergeIntoExisting(merge.existing, baseIncoming, nowEpochMillis = 2_000_000L)

        // Earliest timestamp preserved, populated merchantRaw preserved, empty merchant/category filled.
        assertEquals(1_000_000L, merged.occurredAt)
        assertEquals("DEMO CAFE", merged.merchantRaw)
        assertEquals("Demo Cafe", merged.merchant)
        assertEquals(CategoryId("food"), merged.categoryId)
        assertEquals("hash-1", merged.rawTextHash)
    }

    @Test
    fun `merge never overwrites userEdited fields`() {
        val edited = baseTx.copy(userEdited = true, merchant = null, categoryId = null)
        val merged = DedupeEngine.mergeIntoExisting(edited, baseIncoming, nowEpochMillis = 2_000_000L)
        assertEquals(null, merged.merchant)
        assertEquals(null, merged.categoryId)
        assertTrue(merged.userEdited)
    }

    @Test
    fun `fallback window matches within 5 minutes and skips distinct references`() {
        val existingNoRef = baseTx.copy(dedupeKey = null, merchant = "Demo Cafe")
        val incomingNoRef =
            baseIncoming.copy(
                dedupeKey = null,
                occurredAt = baseTx.occurredAt + 4L * 60L * 1000L,
                merchant = "Demo Cafe",
            )
        assertInstanceOf(
            DedupeMatch.MergeInto::class.java,
            DedupeEngine.findMatch(incomingNoRef, listOf(existingNoRef)),
        )

        val outsideWindow = incomingNoRef.copy(occurredAt = baseTx.occurredAt + 6L * 60L * 1000L)
        assertInstanceOf(
            DedupeMatch.InsertNew::class.java,
            DedupeEngine.findMatch(outsideWindow, listOf(existingNoRef)),
        )

        val distinctRef = baseIncoming.copy(dedupeKey = "400100000099")
        assertInstanceOf(
            DedupeMatch.InsertNew::class.java,
            DedupeEngine.findMatch(distinctRef, listOf(baseTx)),
        )
    }

    @Test
    fun `manual entries are never silently merged within 24 hours`() {
        val manual = baseTx.copy(source = Source.MANUAL, dedupeKey = null, rawTextHash = null)
        val incoming = baseIncoming.copy(occurredAt = manual.occurredAt + 12L * 60L * 60L * 1000L, merchant = "Other")
        val match = DedupeEngine.findMatch(incoming, listOf(manual))
        assertInstanceOf(DedupeMatch.PossibleDuplicateOfManual::class.java, match)

        val afterDay = incoming.copy(occurredAt = manual.occurredAt + 25L * 60L * 60L * 1000L)
        assertInstanceOf(DedupeMatch.InsertNew::class.java, DedupeEngine.findMatch(afterDay, listOf(manual)))
    }
}
