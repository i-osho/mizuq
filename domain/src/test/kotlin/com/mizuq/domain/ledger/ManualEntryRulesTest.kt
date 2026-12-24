package com.mizuq.domain.ledger

import com.mizuq.domain.categorizer.BuiltinCategories
import com.mizuq.domain.categorizer.Categorizer
import com.mizuq.domain.merchant.MerchantNormalizer
import com.mizuq.domain.merchant.MerchantRulesLoader
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.AccountKind
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.CategorySource
import com.mizuq.domain.model.Source
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxId
import com.mizuq.domain.model.TxKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ManualEntryRulesTest {
    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    private val nowMillis: Long = Instant.parse("2026-12-21T10:00:00Z").toEpochMilli()
    private val today: LocalDate = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    private val merchantRules = MerchantRulesLoader.loadFromDirectory(Path.of("..", "rules"))
    private val normalizer = MerchantNormalizer(merchantRules)
    private val categorizer = Categorizer(merchantRules, normalizer)

    @Test
    fun validatesAmountAndTransferRules() {
        val zeroAmount =
            ManualEntryRules.validateEntry(
                draft(amount = "0"),
                nowMillis,
                zone,
            )
        assertFalse(zeroAmount.isValid)
        assertTrue(ManualEntryError.InvalidAmount in zeroAmount.errors)

        val sameAccountTransfer =
            ManualEntryRules.validateEntry(
                draft(kind = TxKind.TRANSFER, amount = "500", transferTo = AccountId("a1")),
                nowMillis,
                zone,
            )
        assertFalse(sameAccountTransfer.isValid)
        assertTrue(ManualEntryError.SameTransferAccount in sameAccountTransfer.errors)

        val missingDestination =
            ManualEntryRules.validateEntry(
                draft(kind = TxKind.TRANSFER, amount = "500", transferTo = null),
                nowMillis,
                zone,
            )
        assertFalse(missingDestination.isValid)
        assertTrue(ManualEntryError.MissingTransferDestination in missingDestination.errors)

        val validTransfer =
            ManualEntryRules.validateEntry(
                draft(kind = TxKind.TRANSFER, amount = "1,250.50", transferTo = AccountId("a2")),
                nowMillis,
                zone,
            )
        assertTrue(validTransfer.isValid)
        assertEquals(125_050L, validTransfer.parsedAmountPaise)
    }

    @Test
    fun farFutureDateWarnsWithoutBlocking() {
        val futureMillis = Instant.parse("2027-01-15T10:00:00Z").toEpochMilli()
        val result =
            ManualEntryRules.validateEntry(
                draft(amount = "250", occurredAt = futureMillis),
                nowMillis,
                zone,
            )
        assertTrue(result.isValid)
        assertEquals(listOf(ManualEntryWarning.FarFutureDate), result.warnings)
    }

    @Test
    fun editingSmsTransactionSetsUserEditedAndPreservesProvenance() {
        val existingSms =
            Transaction(
                id = TxId("sms-1"),
                accountId = AccountId("a1"),
                kind = TxKind.EXPENSE,
                amountPaise = 50_000L,
                occurredAt = nowMillis,
                transferAccountId = null,
                dedupeKey = "412345678901",
                merchantRaw = "SWIGGY*12345",
                merchant = "Swiggy",
                categoryId = CategoryId("food"),
                categorySource = CategorySource.RULE,
                source = Source.SMS,
                rawTextHash = "abc123",
                note = null,
                userEdited = false,
                possibleDuplicateOf = null,
                createdAt = nowMillis - 10_000L,
                updatedAt = nowMillis - 10_000L,
            )
        val updated =
            ManualEntryRules.buildTransaction(
                draft =
                    draft(
                        amount = "520",
                        merchant = "Swiggy Instamart",
                        categoryId = CategoryId("groceries"),
                        note = "Corrected bill",
                    ),
                amountPaise = 52_000L,
                existing = existingSms,
                normalizer = normalizer,
                nowEpochMillis = nowMillis,
                newId = TxId("unused"),
            )
        assertEquals(TxId("sms-1"), updated.id)
        assertEquals(Source.SMS, updated.source)
        assertEquals("412345678901", updated.dedupeKey)
        assertEquals("abc123", updated.rawTextHash)
        assertTrue(updated.userEdited)
        assertEquals(CategorySource.USER_OVERRIDE, updated.categorySource)
        assertEquals("Corrected bill", updated.note)
    }

    @Test
    fun newManualTransactionHasManualSourceAndNullDedupeKey() {
        val created =
            ManualEntryRules.buildTransaction(
                draft = draft(amount = "99.50", merchant = "Local Tea"),
                amountPaise = 9_950L,
                existing = null,
                normalizer = normalizer,
                nowEpochMillis = nowMillis,
                newId = TxId("m-1"),
            )
        assertEquals(Source.MANUAL, created.source)
        assertEquals(CategorySource.MANUAL, created.categorySource)
        assertNull(created.dedupeKey)
        assertFalse(created.userEdited)
    }

    @Test
    fun validatesAccountDraftWithSignedBalanceAndTail() {
        val validCard =
            ManualEntryRules.validateAccount(
                AccountDraft(
                    name = "Credit Card",
                    kind = AccountKind.CARD,
                    openingBalanceInput = "-1,250.50",
                    bank = "hdfc",
                    accountTailInput = "4321",
                    color = null,
                ),
            )
        assertTrue(validCard.isValid)
        assertEquals(-125_050L, validCard.parsedOpeningBalancePaise)
        assertEquals("4321", validCard.normalizedTail)

        val badTail =
            ManualEntryRules.validateAccount(
                AccountDraft("", AccountKind.BANK, "abc", null, "12", null),
            )
        assertFalse(badTail.isValid)
        assertEquals(3, badTail.errors.size)
    }

    @Test
    fun ordersSuggestedCategoriesWithPredictedThenRecent() {
        val ordered =
            ManualEntryRules.orderSuggestedCategories(
                kind = TxKind.EXPENSE,
                merchantInput = "Swiggy",
                categories = BuiltinCategories.all,
                recentCategoryIds = listOf(CategoryId("transport"), CategoryId("groceries")),
                categorizer = categorizer,
                overrides = emptyMap(),
            )
        assertEquals(CategoryId("food"), ordered[0].id)
        assertEquals(CategoryId("transport"), ordered[1].id)
        assertEquals(CategoryId("groceries"), ordered[2].id)
    }

    @Test
    fun filtersTransactionsBySearchAndFacets() {
        val t1 =
            Transaction(
                id = TxId("1"),
                accountId = AccountId("a1"),
                kind = TxKind.EXPENSE,
                amountPaise = 123_450L,
                occurredAt = today.atStartOfDay(zone).toInstant().toEpochMilli() + 3600_000L,
                transferAccountId = null,
                dedupeKey = null,
                merchantRaw = "DEMO CAFE",
                merchant = "Demo Cafe",
                categoryId = CategoryId("food"),
                categorySource = CategorySource.MANUAL,
                source = Source.MANUAL,
                rawTextHash = null,
                note = "morning coffee",
                userEdited = false,
                possibleDuplicateOf = null,
                createdAt = nowMillis,
                updatedAt = nowMillis,
            )
        val t2 =
            t1.copy(
                id = TxId("2"),
                accountId = AccountId("a2"),
                kind = TxKind.INCOME,
                amountPaise = 500_000L,
                occurredAt =
                    today
                        .minusMonths(2)
                        .atStartOfDay(zone)
                        .toInstant()
                        .toEpochMilli(),
                merchant = "Employer",
                note = null,
                categoryId = CategoryId("salary"),
                source = Source.SMS,
            )
        val bySearch =
            ManualEntryRules.filterTransactions(
                listOf(t1, t2),
                TransactionFilter(searchQuery = "1,234.50"),
                today,
                zone,
            )
        assertEquals(listOf(t1), bySearch)

        val byFacet =
            ManualEntryRules.filterTransactions(
                listOf(t1, t2),
                TransactionFilter(
                    source = Source.MANUAL,
                    datePreset = TxDatePreset.THIS_MONTH,
                    minAmountPaise = 100_000L,
                ),
                today,
                zone,
            )
        assertEquals(listOf(t1), byFacet)
    }

    private fun draft(
        kind: TxKind = TxKind.EXPENSE,
        amount: String = "100",
        accountId: AccountId? = AccountId("a1"),
        transferTo: AccountId? = null,
        categoryId: CategoryId? = CategoryId("food"),
        merchant: String = "Demo Store",
        occurredAt: Long = nowMillis,
        note: String = "",
    ): ManualEntryDraft =
        ManualEntryDraft(
            kind = kind,
            amountInput = amount,
            accountId = accountId,
            transferAccountId = transferTo,
            categoryId = categoryId,
            merchantInput = merchant,
            occurredAtMillis = occurredAt,
            noteInput = note,
        )
}
