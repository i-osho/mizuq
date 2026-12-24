/*
 * Additional domain models, setting keys, and computed account balance views.
 */
package com.mizuq.domain.model

import com.mizuq.domain.money.Money

/**
 * A parsed automatic transaction that has not yet been linked to a ledger [Account].
 */
public data class PendingTransaction(
    public val id: TxId,
    public val bank: String?,
    public val accountTail: String?,
    public val kind: TxKind,
    public val amountPaise: Long,
    public val occurredAt: Long,
    public val merchantRaw: String?,
    public val dedupeKey: String?,
    public val rawTextHash: String?,
    public val source: Source,
    public val createdAt: Long,
) {
    init {
        require(amountPaise >= 0L) { "amountPaise must be >= 0." }
        require(kind != TxKind.TRANSFER) { "PendingTransaction kind cannot be TRANSFER." }
        require(source == Source.SMS || source == Source.EMAIL) {
            "PendingTransaction source must be SMS or EMAIL."
        }
        validateAccountTail(accountTail)
    }
}

/**
 * User-defined override mapping a normalized merchant name to a [CategoryId].
 */
public data class CategoryOverride(
    public val merchant: String,
    public val categoryId: CategoryId,
    public val updatedAt: Long,
) {
    init {
        require(merchant.isNotBlank()) { "merchant must not be blank." }
    }
}

/**
 * Computed balance summary for a single [account]. Balance is never persisted directly.
 */
public data class AccountBalance(
    public val account: Account,
    public val incomePaise: Long,
    public val expensePaise: Long,
    public val transfersInPaise: Long,
    public val transfersOutPaise: Long,
    public val balancePaise: Long,
) {
    public companion object {
        /** Computes [AccountBalance] using exact checked integer arithmetic. */
        public fun compute(
            account: Account,
            incomePaise: Long,
            expensePaise: Long,
            transfersInPaise: Long,
            transfersOutPaise: Long,
        ): AccountBalance =
            AccountBalance(
                account = account,
                incomePaise = incomePaise,
                expensePaise = expensePaise,
                transfersInPaise = transfersInPaise,
                transfersOutPaise = transfersOutPaise,
                balancePaise =
                    Money.computeAccountBalance(
                        openingBalancePaise = account.openingBalancePaise,
                        incomePaise = incomePaise,
                        expensePaise = expensePaise,
                        transfersInPaise = transfersInPaise,
                        transfersOutPaise = transfersOutPaise,
                    ),
            )
    }
}

/** Well-known keys stored in the `settings` table (included in backups). */
public object SettingsKeys {
    public const val ADVANCED_STATS_ENABLED: String = "advanced_stats_enabled"
    public const val GMAIL_ENABLED: String = "gmail_enabled"
    public const val APP_LOCK_ENABLED: String = "app_lock_enabled"
    public const val FLAG_SECURE_ENABLED: String = "flag_secure_enabled"
    public const val SMS_CAPTURE_PAUSED: String = "sms_capture_paused"
    public const val BACKUP_REMINDER_DAYS: String = "backup_reminder_days"
    public const val THEME_MODE: String = "theme_mode"
    public const val ONBOARDING_COMPLETED: String = "onboarding_completed"
    public const val LAST_USED_ACCOUNT_ID: String = "last_used_account_id"
    public const val SMS_ALLOWLIST_EXTRA: String = "sms_allowlist_extra"
}

/** Well-known keys stored in the `meta` table (excluded from backups unless noted). */
public object MetaKeys {
    public const val SCHEMA_VERSION: String = "schema_version"
    public const val LAST_BACKUP_AT: String = "last_backup_at"
    public const val FIRST_LAUNCH_AT: String = "first_launch_at"
    public const val LAST_SMS_SCAN_CHECKPOINT: String = "last_sms_scan_checkpoint"
    public const val GMAIL_CHECKPOINT: String = "gmail_checkpoint"
}
