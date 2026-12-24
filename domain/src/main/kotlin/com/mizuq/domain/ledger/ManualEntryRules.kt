/*
 * Pure validation, drafting, filtering, suggestion, and duplicate-pairing rules for core ledger screens.
 */
package com.mizuq.domain.ledger

import com.mizuq.domain.categorizer.Categorizer
import com.mizuq.domain.merchant.MerchantNormalizer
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
import com.mizuq.domain.money.Money
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

/** Number of days ahead of today before manual entry shows a non-blocking future-date warning. */
public const val FUTURE_DATE_WARNING_DAYS: Long = 7L

/** Editable form state for creating, repeating, or editing a transaction. */
public data class ManualEntryDraft(
    public val kind: TxKind,
    public val amountInput: String,
    public val accountId: AccountId?,
    public val transferAccountId: AccountId?,
    public val categoryId: CategoryId?,
    public val merchantInput: String,
    public val occurredAtMillis: Long,
    public val noteInput: String,
    public val applyCategoryToAllFromMerchant: Boolean = false,
)

/** Blocking validation error preventing a manual entry or edit from being saved. */
public sealed interface ManualEntryError {
    public data object InvalidAmount : ManualEntryError

    public data object MissingAccount : ManualEntryError

    public data object MissingTransferDestination : ManualEntryError

    public data object SameTransferAccount : ManualEntryError
}

/** Non-blocking warning displayed on manual entry forms. */
public sealed interface ManualEntryWarning {
    public data object FarFutureDate : ManualEntryWarning
}

/** Result of validating a [ManualEntryDraft]. */
public data class ManualEntryValidation(
    public val parsedAmountPaise: Long?,
    public val errors: List<ManualEntryError>,
    public val warnings: List<ManualEntryWarning>,
) {
    /** True when saving is allowed (warnings do not block saving). */
    public val isValid: Boolean
        get() = errors.isEmpty() && parsedAmountPaise != null && parsedAmountPaise > 0L
}

/** Editable form state for creating or updating an [Account]. */
public data class AccountDraft(
    public val name: String,
    public val kind: AccountKind,
    public val openingBalanceInput: String,
    public val bank: String?,
    public val accountTailInput: String,
    public val color: String?,
    public val billingCycleStartDayInput: String = DEFAULT_CYCLE_START_DAY.toString(),
    public val dueDaysAfterCycleEndInput: String = DEFAULT_DUE_DAYS_AFTER_END.toString(),
    public val repaymentReminderEnabled: Boolean = false,
    public val repaymentReminderDaysBeforeInput: String = DEFAULT_REMINDER_DAYS_BEFORE.toString(),
)

/** Blocking validation error for [AccountDraft]. */
public sealed interface AccountValidationError {
    public data object BlankName : AccountValidationError

    public data object InvalidOpeningBalance : AccountValidationError

    public data object InvalidAccountTail : AccountValidationError
}

/** Result of validating an [AccountDraft]. */
public data class AccountValidation(
    public val parsedOpeningBalancePaise: Long?,
    public val normalizedTail: String?,
    public val errors: List<AccountValidationError>,
) {
    public val isValid: Boolean
        get() = errors.isEmpty() && parsedOpeningBalancePaise != null
}

/** Quick date range preset for the Transactions filter bar. */
public enum class TxDatePreset {
    ALL,
    THIS_MONTH,
    LAST_MONTH,
    LAST_30_DAYS,
}

/** Filter criteria applied to the Transactions list. */
public data class TransactionFilter(
    public val searchQuery: String = "",
    public val accountId: AccountId? = null,
    public val categoryId: CategoryId? = null,
    public val kind: TxKind? = null,
    public val source: Source? = null,
    public val datePreset: TxDatePreset = TxDatePreset.ALL,
    public val minAmountPaise: Long? = null,
    public val maxAmountPaise: Long? = null,
) {
    /** Number of active non-search filter chips. */
    public val activeFilterCount: Int
        get() =
            listOfNotNull(
                accountId,
                categoryId,
                kind,
                source,
                datePreset.takeIf { it != TxDatePreset.ALL },
                minAmountPaise,
                maxAmountPaise,
            ).size
}

/** An automatic transaction flagged as resembling an existing manual entry. */
public data class PossibleDuplicatePair(
    public val autoTx: Transaction,
    public val manualTx: Transaction,
)

/** Pure validation and mapping helpers for core ledger screens. */
public object ManualEntryRules {
    /**
     * Parses a signed rupee amount (for example `"-500.25"`, `"0"`, `"1,200"`) into [Long] paise.
     * Used for account opening balances (credit cards or overdrafts may start negative).
     */
    public fun parseSignedPaise(raw: String): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return 0L
        val isNegative = trimmed.startsWith("-")
        val magnitudeText = if (isNegative || trimmed.startsWith("+")) trimmed.substring(1).trim() else trimmed
        val magnitude = Money.parsePaise(magnitudeText) ?: return null
        return if (isNegative) -magnitude else magnitude
    }

    /** Validates a [ManualEntryDraft] without blocking on far-future dates. */
    public fun validateEntry(
        draft: ManualEntryDraft,
        nowEpochMillis: Long,
        zone: ZoneId,
    ): ManualEntryValidation {
        val errors = mutableListOf<ManualEntryError>()
        val warnings = mutableListOf<ManualEntryWarning>()

        val parsedAmount = Money.parsePaise(draft.amountInput)
        if (parsedAmount == null || parsedAmount <= 0L) {
            errors += ManualEntryError.InvalidAmount
        }
        if (draft.accountId == null) {
            errors += ManualEntryError.MissingAccount
        }
        if (draft.kind == TxKind.TRANSFER) {
            when {
                draft.transferAccountId == null -> errors += ManualEntryError.MissingTransferDestination
                draft.transferAccountId == draft.accountId -> errors += ManualEntryError.SameTransferAccount
            }
        }

        val entryDate = Instant.ofEpochMilli(draft.occurredAtMillis).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(nowEpochMillis).atZone(zone).toLocalDate()
        if (entryDate.isAfter(today.plusDays(FUTURE_DATE_WARNING_DAYS))) {
            warnings += ManualEntryWarning.FarFutureDate
        }

        return ManualEntryValidation(
            parsedAmountPaise = parsedAmount,
            errors = errors,
            warnings = warnings,
        )
    }

    /** Validates an [AccountDraft]. */
    public fun validateAccount(draft: AccountDraft): AccountValidation {
        val errors = mutableListOf<AccountValidationError>()
        if (draft.name.isBlank()) {
            errors += AccountValidationError.BlankName
        }
        val openingPaise = parseSignedPaise(draft.openingBalanceInput)
        if (openingPaise == null) {
            errors += AccountValidationError.InvalidOpeningBalance
        }
        val trimmedTail = draft.accountTailInput.trim()
        val normalizedTail =
            if (trimmedTail.isEmpty()) {
                null
            } else if (trimmedTail.length == 4 && trimmedTail.all { it in '0'..'9' }) {
                trimmedTail
            } else {
                errors += AccountValidationError.InvalidAccountTail
                null
            }
        return AccountValidation(
            parsedOpeningBalancePaise = openingPaise,
            normalizedTail = normalizedTail,
            errors = errors,
        )
    }

    /**
     * Builds a new or updated [Transaction] from a validated [draft].
     * Editing any automatic transaction sets `userEdited = true` while preserving provenance fields.
     */
    public fun buildTransaction(
        draft: ManualEntryDraft,
        amountPaise: Long,
        existing: Transaction?,
        normalizer: MerchantNormalizer,
        nowEpochMillis: Long,
        newId: TxId,
    ): Transaction {
        val sourceAccountId = checkNotNull(draft.accountId) { "accountId required after validation" }
        val destinationId = if (draft.kind == TxKind.TRANSFER) draft.transferAccountId else null
        val merchantRawInput =
            if (draft.kind == TxKind.TRANSFER) null else draft.merchantInput.trim().takeIf { it.isNotEmpty() }
        val normalizedMerchant = merchantRawInput?.let { normalizer.normalize(it) ?: it }
        val categoryId = if (draft.kind == TxKind.TRANSFER) null else draft.categoryId
        val note = draft.noteInput.trim().takeIf { it.isNotEmpty() }

        return if (existing == null) {
            Transaction(
                id = newId,
                accountId = sourceAccountId,
                kind = draft.kind,
                amountPaise = amountPaise,
                occurredAt = draft.occurredAtMillis,
                transferAccountId = destinationId,
                dedupeKey = null,
                merchantRaw = merchantRawInput,
                merchant = normalizedMerchant,
                categoryId = categoryId,
                categorySource = CategorySource.MANUAL,
                source = Source.MANUAL,
                rawTextHash = null,
                note = note,
                userEdited = false,
                possibleDuplicateOf = null,
                createdAt = nowEpochMillis,
                updatedAt = nowEpochMillis,
            )
        } else {
            val categoryChanged = existing.categoryId != categoryId
            val updatedCategorySource =
                when {
                    !categoryChanged -> existing.categorySource
                    existing.source == Source.MANUAL -> CategorySource.MANUAL
                    else -> CategorySource.USER_OVERRIDE
                }
            existing.copy(
                accountId = sourceAccountId,
                kind = draft.kind,
                amountPaise = amountPaise,
                occurredAt = draft.occurredAtMillis,
                transferAccountId = destinationId,
                merchantRaw = merchantRawInput ?: if (draft.kind == TxKind.TRANSFER) null else existing.merchantRaw,
                merchant = normalizedMerchant,
                categoryId = categoryId,
                categorySource = updatedCategorySource,
                note = note,
                userEdited = true,
                updatedAt = nowEpochMillis,
            )
        }
    }

    /** Creates an [Account] from a validated [draft]. */
    public fun buildAccount(
        draft: AccountDraft,
        openingBalancePaise: Long,
        normalizedTail: String?,
        existing: Account?,
        sortOrder: Int,
        nowEpochMillis: Long,
        newId: AccountId,
    ): Account {
        val isCc = draft.kind == AccountKind.CREDIT_CARD
        val startDay =
            if (isCc) {
                draft.billingCycleStartDayInput
                    .trim()
                    .toIntOrNull()
                    ?.coerceIn(1, 28) ?: 1
            } else {
                null
            }
        val dueDays =
            if (isCc) {
                draft.dueDaysAfterCycleEndInput
                    .trim()
                    .toIntOrNull()
                    ?.coerceIn(1, 45) ?: DEFAULT_DUE_DAYS_AFTER_END
            } else {
                null
            }
        val reminderDays =
            if (isCc) {
                draft.repaymentReminderDaysBeforeInput
                    .trim()
                    .toIntOrNull()
                    ?.coerceIn(0, 30) ?: DEFAULT_REMINDER_DAYS_BEFORE
            } else {
                null
            }
        return Account(
            id = existing?.id ?: newId,
            name = draft.name.trim(),
            kind = draft.kind,
            currency = existing?.currency ?: "INR",
            openingBalancePaise = openingBalancePaise,
            bank = draft.bank?.trim()?.takeIf { it.isNotEmpty() },
            accountTail = normalizedTail,
            color = draft.color,
            icon = existing?.icon,
            sortOrder = existing?.sortOrder ?: sortOrder,
            archived = existing?.archived ?: false,
            createdAt = existing?.createdAt ?: nowEpochMillis,
            updatedAt = nowEpochMillis,
            billingCycleStartDay = startDay,
            dueDaysAfterCycleEnd = dueDays,
            repaymentReminderEnabled = isCc && draft.repaymentReminderEnabled,
            repaymentReminderDaysBefore = reminderDays,
        )
    }

    /**
     * Orders categories matching [kind] with the merchant-predicted category first, followed by
     * [recentCategoryIds], then remaining active categories alphabetically.
     */
    public fun orderSuggestedCategories(
        kind: TxKind,
        merchantInput: String,
        categories: List<Category>,
        recentCategoryIds: List<CategoryId>,
        categorizer: Categorizer,
        overrides: Map<String, CategoryId>,
    ): List<Category> {
        val targetKind = if (kind == TxKind.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        val active = categories.filter { !it.archived && it.kind == targetKind }
        val byId = active.associateBy { it.id }

        val predicted =
            merchantInput
                .trim()
                .takeIf { it.isNotEmpty() }
                ?.let { categorizer.categorize(merchant = null, merchantRaw = it, overrides = overrides).categoryId }

        val prioritizedIds = linkedSetOf<CategoryId>()
        if (predicted != null && predicted in byId) prioritizedIds += predicted
        recentCategoryIds.forEach { if (it in byId) prioritizedIds += it }

        val prioritized = prioritizedIds.mapNotNull { byId[it] }
        val rest = active.filter { it.id !in prioritizedIds }.sortedBy { it.name.lowercase(Locale.ROOT) }
        return prioritized + rest
    }

    /** Computes inclusive-start, exclusive-end UTC millis for [preset] using an explicit [zone]. */
    public fun dateBoundsFor(
        preset: TxDatePreset,
        today: LocalDate,
        zone: ZoneId,
    ): Pair<Long?, Long?> =
        when (preset) {
            TxDatePreset.ALL -> {
                null to null
            }

            TxDatePreset.THIS_MONTH -> {
                val month = YearMonth.from(today)
                month
                    .atDay(1)
                    .atStartOfDay(zone)
                    .toInstant()
                    .toEpochMilli() to
                    month
                        .plusMonths(1)
                        .atDay(1)
                        .atStartOfDay(zone)
                        .toInstant()
                        .toEpochMilli()
            }

            TxDatePreset.LAST_MONTH -> {
                val month = YearMonth.from(today).minusMonths(1)
                month
                    .atDay(1)
                    .atStartOfDay(zone)
                    .toInstant()
                    .toEpochMilli() to
                    month
                        .plusMonths(1)
                        .atDay(1)
                        .atStartOfDay(zone)
                        .toInstant()
                        .toEpochMilli()
            }

            TxDatePreset.LAST_30_DAYS -> {
                today
                    .minusDays(29)
                    .atStartOfDay(zone)
                    .toInstant()
                    .toEpochMilli() to
                    today
                        .plusDays(1)
                        .atStartOfDay(zone)
                        .toInstant()
                        .toEpochMilli()
            }
        }

    /** Filters [transactions] against all active search and facet constraints in [filter]. */
    public fun filterTransactions(
        transactions: List<Transaction>,
        filter: TransactionFilter,
        today: LocalDate,
        zone: ZoneId,
    ): List<Transaction> {
        val query = filter.searchQuery.trim().lowercase(Locale.ROOT)
        val (startMillis, endMillis) = dateBoundsFor(filter.datePreset, today, zone)
        return transactions.filter { tx ->
            matchesFacets(tx, filter, startMillis, endMillis) && matchesSearch(tx, query)
        }
    }

    private fun matchesFacets(
        tx: Transaction,
        filter: TransactionFilter,
        startMillis: Long?,
        endMillis: Long?,
    ): Boolean {
        val accountOk =
            filter.accountId == null || tx.accountId == filter.accountId || tx.transferAccountId == filter.accountId
        val categoryOk = filter.categoryId == null || tx.categoryId == filter.categoryId
        val kindOk = filter.kind == null || tx.kind == filter.kind
        val sourceOk = filter.source == null || tx.source == filter.source
        val startOk = startMillis == null || tx.occurredAt >= startMillis
        val endOk = endMillis == null || tx.occurredAt < endMillis
        val minOk = filter.minAmountPaise == null || tx.amountPaise >= filter.minAmountPaise
        val maxOk = filter.maxAmountPaise == null || tx.amountPaise <= filter.maxAmountPaise
        return accountOk && categoryOk && kindOk && sourceOk && startOk && endOk && minOk && maxOk
    }

    private fun matchesSearch(
        tx: Transaction,
        query: String,
    ): Boolean {
        if (query.isEmpty()) return true
        val amountFormatted = Money.formatInr(tx.amountPaise, includeSymbol = false).lowercase(Locale.ROOT)
        val amountPlain =
            Money
                .formatInr(tx.amountPaise, includeSymbol = false)
                .replace(",", "")
                .lowercase(Locale.ROOT)
        return listOfNotNull(tx.merchant, tx.merchantRaw, tx.note, amountFormatted, amountPlain)
            .any { it.lowercase(Locale.ROOT).contains(query) }
    }

    /** Pairs each flagged automatic transaction with its referenced manual transaction when available. */
    public fun pairPossibleDuplicates(
        flaggedAutoTxns: List<Transaction>,
        manualById: Map<TxId, Transaction>,
    ): List<PossibleDuplicatePair> =
        flaggedAutoTxns.mapNotNull { auto ->
            val manualId = auto.possibleDuplicateOf ?: return@mapNotNull null
            val manual = manualById[manualId] ?: return@mapNotNull null
            PossibleDuplicatePair(autoTx = auto, manualTx = manual)
        }
}
