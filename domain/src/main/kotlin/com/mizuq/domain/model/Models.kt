/*
 * Core immutable domain models for mizuq.
 * All monetary values are stored in Long paise, and all timestamps are epoch milliseconds UTC.
 */
package com.mizuq.domain.model

import kotlinx.serialization.Serializable

/** Strongly typed identifier for an [Account]. */
@JvmInline
@Serializable
public value class AccountId(
    public val value: String,
) {
    init {
        require(value.isNotBlank()) { "AccountId must not be blank." }
    }
}

/** Strongly typed identifier for a [Transaction]. */
@JvmInline
@Serializable
public value class TxId(
    public val value: String,
) {
    init {
        require(value.isNotBlank()) { "TxId must not be blank." }
    }
}

/** Strongly typed identifier for a [Category]. */
@JvmInline
@Serializable
public value class CategoryId(
    public val value: String,
) {
    init {
        require(value.isNotBlank()) { "CategoryId must not be blank." }
    }
}

/** Kind of user account supported by the ledger. */
@Serializable
public enum class AccountKind {
    BANK,
    CASH,
    WALLET,
    CARD,
    CREDIT_CARD,
    OTHER,
}

/** Direction of money flow for a stored [Transaction]. */
@Serializable
public enum class TxKind {
    EXPENSE,
    INCOME,
    TRANSFER,
}

/** Direction of a category in classification and breakdown views. */
@Serializable
public enum class CategoryKind {
    EXPENSE,
    INCOME,
}

/** Raw cashflow direction extracted from a bank SMS or email before ledger mapping. */
@Serializable
public enum class Direction {
    DEBIT,
    CREDIT,
    ;

    /** Maps a parsed direction to the default [TxKind]. */
    public fun toTxKind(): TxKind =
        when (this) {
            DEBIT -> TxKind.EXPENSE
            CREDIT -> TxKind.INCOME
        }
}

/** Provenance of a transaction's assigned category. */
@Serializable
public enum class CategorySource {
    RULE,
    USER_OVERRIDE,
    MANUAL,
}

/** Origin channel of a stored or parsed transaction. */
@Serializable
public enum class Source {
    SMS,
    EMAIL,
    CSV_IMPORT,
    MANUAL,
}

/** Input message channel accepted by the parser engine. */
@Serializable
public enum class ParseChannel {
    SMS,
    EMAIL,
    ;

    /** Converts this channel to the corresponding transaction [Source]. */
    public fun toSource(): Source =
        when (this) {
            SMS -> Source.SMS
            EMAIL -> Source.EMAIL
        }
}

/**
 * Validates that an optional account tail contains only the last 4 ASCII digits.
 */
internal fun validateAccountTail(tail: String?) {
    if (tail != null) {
        require(tail.length == 4 && tail.all { it in '0'..'9' }) {
            "accountTail must be null or exactly 4 ASCII digits."
        }
    }
}

/**
 * Represents a user-tracked account (bank, cash, wallet, card, or other).
 * Balance is always computed from [openingBalancePaise] plus ledger movements, never stored.
 */
public data class Account(
    public val id: AccountId,
    public val name: String,
    public val kind: AccountKind,
    public val currency: String = "INR",
    public val openingBalancePaise: Long,
    public val bank: String?,
    public val accountTail: String?,
    public val color: String?,
    public val icon: String?,
    public val sortOrder: Int,
    public val archived: Boolean,
    public val createdAt: Long,
    public val updatedAt: Long,
    public val billingCycleStartDay: Int? = null,
    public val dueDaysAfterCycleEnd: Int? = null,
    public val repaymentReminderEnabled: Boolean = false,
    public val repaymentReminderDaysBefore: Int? = null,
) {
    init {
        require(name.isNotBlank()) { "Account name must not be blank." }
        require(currency.isNotBlank()) { "Currency code must not be blank." }
        validateAccountTail(accountTail)
        billingCycleStartDay?.let { require(it in 1..28) { "billingCycleStartDay must be in 1..28." } }
        dueDaysAfterCycleEnd?.let { require(it in 1..45) { "dueDaysAfterCycleEnd must be in 1..45." } }
        repaymentReminderDaysBefore?.let { require(it in 0..30) { "repaymentReminderDaysBefore must be in 0..30." } }
    }
}

/**
 * Represents an expense or income category.
 */
public data class Category(
    public val id: CategoryId,
    public val name: String,
    public val kind: CategoryKind,
    public val icon: String?,
    public val color: String?,
    public val builtin: Boolean,
    public val archived: Boolean,
) {
    init {
        require(name.isNotBlank()) { "Category name must not be blank." }
    }
}

/**
 * Represents a ledger transaction.
 *
 * Enforces:
 * - [amountPaise] is always non-negative.
 * - [transferAccountId] is non-null if and only if [kind] is [TxKind.TRANSFER].
 * - Transfers must target a different account than [accountId].
 */
public data class Transaction(
    public val id: TxId,
    public val accountId: AccountId,
    public val kind: TxKind,
    public val amountPaise: Long,
    public val occurredAt: Long,
    public val transferAccountId: AccountId?,
    public val dedupeKey: String?,
    public val merchantRaw: String?,
    public val merchant: String?,
    public val categoryId: CategoryId?,
    public val categorySource: CategorySource,
    public val source: Source,
    public val rawTextHash: String?,
    public val note: String?,
    public val userEdited: Boolean,
    public val possibleDuplicateOf: TxId?,
    public val createdAt: Long,
    public val updatedAt: Long,
) {
    init {
        require(amountPaise >= 0L) { "amountPaise must be >= 0." }
        require((kind == TxKind.TRANSFER) == (transferAccountId != null)) {
            "transferAccountId must be non-null if and only if kind is TRANSFER."
        }
        require(kind != TxKind.TRANSFER || transferAccountId != accountId) {
            "Transfer destination account must differ from source account."
        }
    }
}

/**
 * Structured output of the parser engine before account linking or persistence.
 */
@Serializable
public data class ParsedTxn(
    public val direction: Direction,
    public val amountPaise: Long,
    public val occurredAt: Long,
    public val bank: String?,
    public val accountTail: String?,
    public val merchantRaw: String?,
    public val reference: String?,
    public val balancePaise: Long?,
    public val rawTextHash: String,
    public val source: Source,
    public val isCreditCard: Boolean = false,
) {
    init {
        require(amountPaise >= 0L) { "amountPaise must be >= 0." }
        require(source == Source.SMS || source == Source.EMAIL) {
            "ParsedTxn source must be SMS or EMAIL."
        }
        require(rawTextHash.isNotBlank()) { "rawTextHash must not be blank." }
        validateAccountTail(accountTail)
    }
}

/**
 * Result returned by the parser engine for a single incoming message.
 */
public sealed interface ParseResult {
    /** Message matched a bank rule template and produced a structured [transaction]. */
    public data class Parsed(
        public val transaction: ParsedTxn,
    ) : ParseResult

    /** Message was intentionally ignored (for example OTP, promo, or balance-only alert). */
    public data class Ignored(
        public val reason: String,
    ) : ParseResult

    /** Message did not match reject rules or any template for the sender. */
    public data object Unrecognized : ParseResult
}
