package com.mizuq.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val id: String,
    val name: String,
    val kind: String,
    @ColumnInfo(defaultValue = "'INR'") val currency: String,
    @ColumnInfo(name = "opening_balance_paise", defaultValue = "0") val openingBalancePaise: Long,
    val bank: String?,
    @ColumnInfo(name = "account_tail") val accountTail: String?,
    val color: String?,
    val icon: String?,
    @ColumnInfo(name = "sort_order", defaultValue = "0") val sortOrder: Int,
    @ColumnInfo(defaultValue = "0") val archived: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "billing_cycle_start_day") val billingCycleStartDay: Int? = null,
    @ColumnInfo(name = "due_days_after_cycle_end") val dueDaysAfterCycleEnd: Int? = null,
    @ColumnInfo(name = "repayment_reminder_enabled", defaultValue = "0") val repaymentReminderEnabled: Int = 0,
    @ColumnInfo(name = "repayment_reminder_days_before") val repaymentReminderDaysBefore: Int? = null,
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val kind: String,
    val icon: String?,
    val color: String?,
    @ColumnInfo(defaultValue = "0") val builtin: Int,
    @ColumnInfo(defaultValue = "0") val archived: Int,
)

@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["account_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["transfer_account_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["dedupe_key"], unique = true, name = "idx_tx_dedupe"),
        Index(value = ["occurred_at"], name = "idx_tx_time"),
        Index(value = ["account_id", "occurred_at"], name = "idx_tx_account_time"),
        Index(value = ["merchant"], name = "idx_tx_merchant"),
        Index(value = ["category_id"], name = "idx_tx_category"),
        Index(value = ["transfer_account_id"], name = "idx_tx_transfer_account"),
        Index(value = ["account_id", "kind", "amount_paise"], name = "idx_tx_balance_cover"),
        Index(value = ["occurred_at", "account_id", "kind", "amount_paise"], name = "idx_tx_stats_cover"),
    ],
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "account_id") val accountId: String,
    val kind: String,
    @ColumnInfo(name = "amount_paise") val amountPaise: Long,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    @ColumnInfo(name = "transfer_account_id") val transferAccountId: String?,
    @ColumnInfo(name = "dedupe_key") val dedupeKey: String?,
    @ColumnInfo(name = "merchant_raw") val merchantRaw: String?,
    val merchant: String?,
    @ColumnInfo(name = "category_id") val categoryId: String?,
    @ColumnInfo(name = "category_source", defaultValue = "'rule'") val categorySource: String,
    val source: String,
    @ColumnInfo(name = "raw_text_hash") val rawTextHash: String?,
    val note: String?,
    @ColumnInfo(name = "user_edited", defaultValue = "0") val userEdited: Int,
    @ColumnInfo(name = "possible_duplicate_of") val possibleDuplicateOf: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(tableName = "pending_transactions")
data class PendingTransactionEntity(
    @PrimaryKey val id: String,
    val bank: String?,
    @ColumnInfo(name = "account_tail") val accountTail: String?,
    val kind: String,
    @ColumnInfo(name = "amount_paise") val amountPaise: Long,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    @ColumnInfo(name = "merchant_raw") val merchantRaw: String?,
    @ColumnInfo(name = "dedupe_key") val dedupeKey: String?,
    @ColumnInfo(name = "raw_text_hash") val rawTextHash: String?,
    @ColumnInfo(defaultValue = "'sms'") val source: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(tableName = "category_overrides")
data class CategoryOverrideEntity(
    @PrimaryKey val merchant: String,
    @ColumnInfo(name = "category_id") val categoryId: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(tableName = "suppressed_keys")
data class SuppressedKeyEntity(
    @PrimaryKey val key: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(tableName = "settings")
data class SettingEntity(
    @PrimaryKey val key: String,
    val value: String,
)

@Entity(tableName = "meta")
data class MetaEntity(
    @PrimaryKey val key: String,
    val value: String,
)
