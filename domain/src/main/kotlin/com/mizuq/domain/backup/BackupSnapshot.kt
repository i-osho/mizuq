/*
 * Versioned logical snapshot payload serialized as JSON inside `.mizuqbak` backups.
 * Excludes DB keys, Keystore material, raw SMS/email bodies, OAuth tokens, Gmail checkpoints, and app lock state.
 */
package com.mizuq.domain.backup

import com.mizuq.domain.model.Account
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.AccountKind
import com.mizuq.domain.model.Category
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.CategoryKind
import com.mizuq.domain.model.CategoryOverride
import com.mizuq.domain.model.CategorySource
import com.mizuq.domain.model.PendingTransaction
import com.mizuq.domain.model.SettingsKeys
import com.mizuq.domain.model.Source
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxId
import com.mizuq.domain.model.TxKind
import kotlinx.serialization.Serializable

/** Serializable account record for logical backups. */
@Serializable
public data class BackupAccount(
    public val id: String,
    public val name: String,
    public val kind: AccountKind,
    public val currency: String = "INR",
    public val openingBalancePaise: Long,
    public val bank: String? = null,
    public val accountTail: String? = null,
    public val color: String? = null,
    public val icon: String? = null,
    public val sortOrder: Int = 0,
    public val archived: Boolean = false,
    public val createdAt: Long,
    public val updatedAt: Long,
    public val billingCycleStartDay: Int? = null,
    public val dueDaysAfterCycleEnd: Int? = null,
    public val repaymentReminderEnabled: Boolean = false,
    public val repaymentReminderDaysBefore: Int? = null,
) {
    public fun toDomain(): Account =
        Account(
            id = AccountId(id),
            name = name,
            kind = kind,
            currency = currency,
            openingBalancePaise = openingBalancePaise,
            bank = bank,
            accountTail = accountTail,
            color = color,
            icon = icon,
            sortOrder = sortOrder,
            archived = archived,
            createdAt = createdAt,
            updatedAt = updatedAt,
            billingCycleStartDay = billingCycleStartDay,
            dueDaysAfterCycleEnd = dueDaysAfterCycleEnd,
            repaymentReminderEnabled = repaymentReminderEnabled,
            repaymentReminderDaysBefore = repaymentReminderDaysBefore,
        )

    public companion object {
        public fun fromDomain(a: Account): BackupAccount =
            BackupAccount(
                id = a.id.value,
                name = a.name,
                kind = a.kind,
                currency = a.currency,
                openingBalancePaise = a.openingBalancePaise,
                bank = a.bank,
                accountTail = a.accountTail,
                color = a.color,
                icon = a.icon,
                sortOrder = a.sortOrder,
                archived = a.archived,
                createdAt = a.createdAt,
                updatedAt = a.updatedAt,
                billingCycleStartDay = a.billingCycleStartDay,
                dueDaysAfterCycleEnd = a.dueDaysAfterCycleEnd,
                repaymentReminderEnabled = a.repaymentReminderEnabled,
                repaymentReminderDaysBefore = a.repaymentReminderDaysBefore,
            )
    }
}

/** Serializable category record for logical backups. */
@Serializable
public data class BackupCategory(
    public val id: String,
    public val name: String,
    public val kind: CategoryKind,
    public val icon: String? = null,
    public val color: String? = null,
    public val builtin: Boolean = false,
    public val archived: Boolean = false,
) {
    public fun toDomain(): Category =
        Category(
            id = CategoryId(id),
            name = name,
            kind = kind,
            icon = icon,
            color = color,
            builtin = builtin,
            archived = archived,
        )

    public companion object {
        public fun fromDomain(c: Category): BackupCategory =
            BackupCategory(
                id = c.id.value,
                name = c.name,
                kind = c.kind,
                icon = c.icon,
                color = c.color,
                builtin = c.builtin,
                archived = c.archived,
            )
    }
}

/** Serializable transaction record for logical backups. */
@Serializable
public data class BackupTransaction(
    public val id: String,
    public val accountId: String,
    public val kind: TxKind,
    public val amountPaise: Long,
    public val occurredAt: Long,
    public val transferAccountId: String? = null,
    public val dedupeKey: String? = null,
    public val merchantRaw: String? = null,
    public val merchant: String? = null,
    public val categoryId: String? = null,
    public val categorySource: CategorySource = CategorySource.RULE,
    public val source: Source,
    public val rawTextHash: String? = null,
    public val note: String? = null,
    public val userEdited: Boolean = false,
    public val possibleDuplicateOf: String? = null,
    public val createdAt: Long,
    public val updatedAt: Long,
) {
    public fun toDomain(): Transaction =
        Transaction(
            id = TxId(id),
            accountId = AccountId(accountId),
            kind = kind,
            amountPaise = amountPaise,
            occurredAt = occurredAt,
            transferAccountId = transferAccountId?.let(::AccountId),
            dedupeKey = dedupeKey,
            merchantRaw = merchantRaw,
            merchant = merchant,
            categoryId = categoryId?.let(::CategoryId),
            categorySource = categorySource,
            source = source,
            rawTextHash = rawTextHash,
            note = note,
            userEdited = userEdited,
            possibleDuplicateOf = possibleDuplicateOf?.let(::TxId),
            createdAt = createdAt,
            updatedAt = updatedAt,
        )

    public companion object {
        public fun fromDomain(t: Transaction): BackupTransaction =
            BackupTransaction(
                id = t.id.value,
                accountId = t.accountId.value,
                kind = t.kind,
                amountPaise = t.amountPaise,
                occurredAt = t.occurredAt,
                transferAccountId = t.transferAccountId?.value,
                dedupeKey = t.dedupeKey,
                merchantRaw = t.merchantRaw,
                merchant = t.merchant,
                categoryId = t.categoryId?.value,
                categorySource = t.categorySource,
                source = t.source,
                rawTextHash = t.rawTextHash,
                note = t.note,
                userEdited = t.userEdited,
                possibleDuplicateOf = t.possibleDuplicateOf?.value,
                createdAt = t.createdAt,
                updatedAt = t.updatedAt,
            )
    }
}

/** Serializable pending inbox item (included only when explicitly requested). */
@Serializable
public data class BackupPendingTransaction(
    public val id: String,
    public val bank: String? = null,
    public val accountTail: String? = null,
    public val kind: TxKind,
    public val amountPaise: Long,
    public val occurredAt: Long,
    public val merchantRaw: String? = null,
    public val dedupeKey: String? = null,
    public val rawTextHash: String? = null,
    public val source: Source = Source.SMS,
    public val createdAt: Long,
) {
    public fun toDomain(): PendingTransaction =
        PendingTransaction(
            id = TxId(id),
            bank = bank,
            accountTail = accountTail,
            kind = kind,
            amountPaise = amountPaise,
            occurredAt = occurredAt,
            merchantRaw = merchantRaw,
            dedupeKey = dedupeKey,
            rawTextHash = rawTextHash,
            source = source,
            createdAt = createdAt,
        )

    public companion object {
        public fun fromDomain(p: PendingTransaction): BackupPendingTransaction =
            BackupPendingTransaction(
                id = p.id.value,
                bank = p.bank,
                accountTail = p.accountTail,
                kind = p.kind,
                amountPaise = p.amountPaise,
                occurredAt = p.occurredAt,
                merchantRaw = p.merchantRaw,
                dedupeKey = p.dedupeKey,
                rawTextHash = p.rawTextHash,
                source = p.source,
                createdAt = p.createdAt,
            )
    }
}

/** Serializable user merchant category override. */
@Serializable
public data class BackupCategoryOverride(
    public val merchant: String,
    public val categoryId: String,
    public val updatedAt: Long,
) {
    public fun toDomain(): CategoryOverride =
        CategoryOverride(merchant = merchant, categoryId = CategoryId(categoryId), updatedAt = updatedAt)

    public companion object {
        public fun fromDomain(o: CategoryOverride): BackupCategoryOverride =
            BackupCategoryOverride(merchant = o.merchant, categoryId = o.categoryId.value, updatedAt = o.updatedAt)
    }
}

/** Serializable suppressed dedupe key. */
@Serializable
public data class BackupSuppressedKey(
    public val key: String,
    public val createdAt: Long,
)

/**
 * Complete versioned logical backup snapshot payload.
 */
@Serializable
public data class BackupSnapshot(
    public val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    public val exportedAtEpochMillis: Long,
    public val accounts: List<BackupAccount>,
    public val categories: List<BackupCategory>,
    public val transactions: List<BackupTransaction>,
    public val categoryOverrides: List<BackupCategoryOverride>,
    public val suppressedKeys: List<BackupSuppressedKey>,
    public val settings: Map<String, String>,
    public val pendingTransactions: List<BackupPendingTransaction> = emptyList(),
) {
    /** Returns a copy safe for restore: forces `gmail_enabled` to `"false"` and strips app lock state. */
    public fun sanitizedForRestore(): BackupSnapshot {
        val cleanSettings =
            settings
                .toMutableMap()
                .apply {
                    remove(SettingsKeys.APP_LOCK_ENABLED)
                    put(SettingsKeys.GMAIL_ENABLED, "false")
                }
        return copy(settings = cleanSettings)
    }

    /** Returns a copy safe for export: strips app lock state and forces `gmail_enabled` to `"false"`. */
    public fun sanitizedForExport(): BackupSnapshot = sanitizedForRestore()

    public companion object {
        public const val CURRENT_SCHEMA_VERSION: Int = 1
    }
}

/** Lightweight restore preview summary shown to the user before Replace or Merge. */
public data class BackupPreview(
    public val formatVersion: Int,
    public val schemaVersion: Int,
    public val accountCount: Int,
    public val transactionCount: Int,
    public val earliestOccurredAt: Long?,
    public val latestOccurredAt: Long?,
    public val pendingCount: Int,
    public val snapshot: BackupSnapshot,
)

/** Restore strategy selected by the user after inspecting [BackupPreview]. */
public enum class RestoreMode {
    REPLACE,
    MERGE,
}

/** Persistence contract implemented by `:data` for atomic snapshot export and restore. */
public interface BackupRepository {
    /** Reads the current ledger into a sanitized [BackupSnapshot]. */
    public suspend fun exportSnapshot(
        includePending: Boolean = false,
        exportedAtEpochMillis: Long,
    ): BackupSnapshot

    /** Restores [snapshot] inside a single database transaction (atomic on failure). */
    public suspend fun restoreSnapshot(
        snapshot: BackupSnapshot,
        mode: RestoreMode,
    )

    /** Records `last_backup_at` in `meta`. */
    public suspend fun recordLastBackupAt(epochMillis: Long)

    /** Returns the recorded `last_backup_at` epoch millis, or `null` if never backed up. */
    public suspend fun getLastBackupAt(): Long?
}
