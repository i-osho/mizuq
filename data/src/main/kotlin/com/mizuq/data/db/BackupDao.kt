package com.mizuq.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface BackupReadDao {
    @Query("SELECT * FROM accounts ORDER BY sort_order ASC, id ASC")
    suspend fun getAllAccounts(): List<AccountEntity>

    @Query("SELECT * FROM categories ORDER BY id ASC")
    suspend fun getAllCategories(): List<CategoryEntity>

    @Query("SELECT * FROM transactions ORDER BY occurred_at ASC, id ASC")
    suspend fun getAllTransactions(): List<TransactionEntity>

    @Query("SELECT * FROM category_overrides ORDER BY merchant ASC")
    suspend fun getAllCategoryOverrides(): List<CategoryOverrideEntity>

    @Query("SELECT * FROM suppressed_keys ORDER BY key ASC")
    suspend fun getAllSuppressedKeys(): List<SuppressedKeyEntity>

    @Query("SELECT * FROM settings ORDER BY key ASC")
    suspend fun getAllSettings(): List<SettingEntity>

    @Query("SELECT * FROM pending_transactions ORDER BY occurred_at ASC, id ASC")
    suspend fun getAllPendingTransactions(): List<PendingTransactionEntity>
}

@Dao
interface BackupMergeDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAccountsIgnore(items: List<AccountEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCategoriesIgnore(items: List<CategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTransactionsIgnore(items: List<TransactionEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCategoryOverridesIgnore(items: List<CategoryOverrideEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSuppressedKeysIgnore(items: List<SuppressedKeyEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSettingsIgnore(items: List<SettingEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPendingIgnore(items: List<PendingTransactionEntity>)
}

@Dao
interface BackupInsertDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAccountsAbort(items: List<AccountEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCategoriesAbort(items: List<CategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransactionsAbort(items: List<TransactionEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCategoryOverridesAbort(items: List<CategoryOverrideEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSuppressedKeysAbort(items: List<SuppressedKeyEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSettingsAbort(items: List<SettingEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPendingAbort(items: List<PendingTransactionEntity>)
}

@Dao
interface BackupClearDao {
    @Query("DELETE FROM pending_transactions")
    suspend fun clearPending()

    @Query("DELETE FROM transactions")
    suspend fun clearTransactions()

    @Query("DELETE FROM category_overrides")
    suspend fun clearCategoryOverrides()

    @Query("DELETE FROM suppressed_keys")
    suspend fun clearSuppressedKeys()

    @Query("DELETE FROM categories")
    suspend fun clearCategories()

    @Query("DELETE FROM accounts")
    suspend fun clearAccounts()

    @Query("DELETE FROM settings")
    suspend fun clearSettings()

    @Query("DELETE FROM meta")
    suspend fun clearMeta()
}
