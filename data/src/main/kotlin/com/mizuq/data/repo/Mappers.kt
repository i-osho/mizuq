package com.mizuq.data.repo

import com.mizuq.data.db.AccountEntity
import com.mizuq.data.db.CategoryEntity
import com.mizuq.data.db.CategoryOverrideEntity
import com.mizuq.data.db.PendingTransactionEntity
import com.mizuq.data.db.TransactionEntity
import com.mizuq.domain.model.Account
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.AccountKind
import com.mizuq.domain.model.Category
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.CategoryKind
import com.mizuq.domain.model.CategoryOverride
import com.mizuq.domain.model.CategorySource
import com.mizuq.domain.model.PendingTransaction
import com.mizuq.domain.model.Source
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxId
import com.mizuq.domain.model.TxKind
import java.util.Locale

internal fun AccountKind.toDb(): String = name.lowercase(Locale.ROOT)

internal fun String.toAccountKind(): AccountKind = AccountKind.valueOf(uppercase(Locale.ROOT))

internal fun CategoryKind.toDb(): String = name.lowercase(Locale.ROOT)

internal fun String.toCategoryKind(): CategoryKind = CategoryKind.valueOf(uppercase(Locale.ROOT))

internal fun TxKind.toDb(): String = name.lowercase(Locale.ROOT)

internal fun String.toTxKind(): TxKind = TxKind.valueOf(uppercase(Locale.ROOT))

internal fun CategorySource.toDb(): String = name.lowercase(Locale.ROOT)

internal fun String.toCategorySource(): CategorySource = CategorySource.valueOf(uppercase(Locale.ROOT))

internal fun Source.toDb(): String = name.lowercase(Locale.ROOT)

internal fun String.toSource(): Source = Source.valueOf(uppercase(Locale.ROOT))

internal fun AccountEntity.toDomain(): Account =
    Account(
        id = AccountId(id),
        name = name,
        kind = kind.toAccountKind(),
        currency = currency,
        openingBalancePaise = openingBalancePaise,
        bank = bank,
        accountTail = accountTail,
        color = color,
        icon = icon,
        sortOrder = sortOrder,
        archived = archived != 0,
        createdAt = createdAt,
        updatedAt = updatedAt,
        billingCycleStartDay = billingCycleStartDay,
        dueDaysAfterCycleEnd = dueDaysAfterCycleEnd,
        repaymentReminderEnabled = repaymentReminderEnabled != 0,
        repaymentReminderDaysBefore = repaymentReminderDaysBefore,
    )

internal fun Account.toEntity(): AccountEntity =
    AccountEntity(
        id = id.value,
        name = name,
        kind = kind.toDb(),
        currency = currency,
        openingBalancePaise = openingBalancePaise,
        bank = bank,
        accountTail = accountTail,
        color = color,
        icon = icon,
        sortOrder = sortOrder,
        archived = if (archived) 1 else 0,
        createdAt = createdAt,
        updatedAt = updatedAt,
        billingCycleStartDay = billingCycleStartDay,
        dueDaysAfterCycleEnd = dueDaysAfterCycleEnd,
        repaymentReminderEnabled = if (repaymentReminderEnabled) 1 else 0,
        repaymentReminderDaysBefore = repaymentReminderDaysBefore,
    )

internal fun CategoryEntity.toDomain(): Category =
    Category(
        id = CategoryId(id),
        name = name,
        kind = kind.toCategoryKind(),
        icon = icon,
        color = color,
        builtin = builtin != 0,
        archived = archived != 0,
    )

internal fun Category.toEntity(): CategoryEntity =
    CategoryEntity(
        id = id.value,
        name = name,
        kind = kind.toDb(),
        icon = icon,
        color = color,
        builtin = if (builtin) 1 else 0,
        archived = if (archived) 1 else 0,
    )

internal fun TransactionEntity.toDomain(): Transaction =
    Transaction(
        id = TxId(id),
        accountId = AccountId(accountId),
        kind = kind.toTxKind(),
        amountPaise = amountPaise,
        occurredAt = occurredAt,
        transferAccountId = transferAccountId?.let(::AccountId),
        dedupeKey = dedupeKey,
        merchantRaw = merchantRaw,
        merchant = merchant,
        categoryId = categoryId?.let(::CategoryId),
        categorySource = categorySource.toCategorySource(),
        source = source.toSource(),
        rawTextHash = rawTextHash,
        note = note,
        userEdited = userEdited != 0,
        possibleDuplicateOf = possibleDuplicateOf?.let(::TxId),
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

internal fun Transaction.toEntity(): TransactionEntity =
    TransactionEntity(
        id = id.value,
        accountId = accountId.value,
        kind = kind.toDb(),
        amountPaise = amountPaise,
        occurredAt = occurredAt,
        transferAccountId = transferAccountId?.value,
        dedupeKey = dedupeKey,
        merchantRaw = merchantRaw,
        merchant = merchant,
        categoryId = categoryId?.value,
        categorySource = categorySource.toDb(),
        source = source.toDb(),
        rawTextHash = rawTextHash,
        note = note,
        userEdited = if (userEdited) 1 else 0,
        possibleDuplicateOf = possibleDuplicateOf?.value,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

internal fun PendingTransactionEntity.toDomain(): PendingTransaction =
    PendingTransaction(
        id = TxId(id),
        bank = bank,
        accountTail = accountTail,
        kind = kind.toTxKind(),
        amountPaise = amountPaise,
        occurredAt = occurredAt,
        merchantRaw = merchantRaw,
        dedupeKey = dedupeKey,
        rawTextHash = rawTextHash,
        source = source.toSource(),
        createdAt = createdAt,
    )

internal fun PendingTransaction.toEntity(): PendingTransactionEntity =
    PendingTransactionEntity(
        id = id.value,
        bank = bank,
        accountTail = accountTail,
        kind = kind.toDb(),
        amountPaise = amountPaise,
        occurredAt = occurredAt,
        merchantRaw = merchantRaw,
        dedupeKey = dedupeKey,
        rawTextHash = rawTextHash,
        source = source.toDb(),
        createdAt = createdAt,
    )

internal fun CategoryOverrideEntity.toDomain(): CategoryOverride =
    CategoryOverride(merchant = merchant, categoryId = CategoryId(categoryId), updatedAt = updatedAt)

internal fun CategoryOverride.toEntity(): CategoryOverrideEntity =
    CategoryOverrideEntity(merchant = merchant, categoryId = categoryId.value, updatedAt = updatedAt)
