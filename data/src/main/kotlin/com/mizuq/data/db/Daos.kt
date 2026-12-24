package com.mizuq.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class AccountMovementRow(
    @ColumnInfo(name = "account_id") val accountId: String,
    @ColumnInfo(name = "income_paise") val incomePaise: Long,
    @ColumnInfo(name = "expense_paise") val expensePaise: Long,
    @ColumnInfo(name = "transfers_out_paise") val transfersOutPaise: Long,
)

data class AccountTransferInRow(
    @ColumnInfo(name = "account_id") val accountId: String,
    @ColumnInfo(name = "transfers_in_paise") val transfersInPaise: Long,
)

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts WHERE (:includeArchived = 1 OR archived = 0) ORDER BY sort_order ASC, name ASC")
    fun observeAll(includeArchived: Int): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE (:includeArchived = 1 OR archived = 0) ORDER BY sort_order ASC, name ASC")
    suspend fun getAll(includeArchived: Int): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun getById(id: String): AccountEntity?

    @Query("SELECT * FROM accounts WHERE archived = 0 AND LOWER(bank) = LOWER(:bank)")
    suspend fun findActiveByBank(bank: String): List<AccountEntity>

    @Upsert
    suspend fun upsert(entity: AccountEntity)

    @Query("UPDATE accounts SET archived = :archived, updated_at = :updatedAt WHERE id = :id")
    suspend fun setArchived(
        id: String,
        archived: Int,
        updatedAt: Long,
    )

    @Query("UPDATE accounts SET bank = :bank, account_tail = :accountTail, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateBankLink(
        id: String,
        bank: String,
        accountTail: String,
        updatedAt: Long,
    )

    @Query(
        """
        SELECT account_id,
               SUM(CASE WHEN kind = 'income' THEN amount_paise ELSE 0 END) AS income_paise,
               SUM(CASE WHEN kind = 'expense' THEN amount_paise ELSE 0 END) AS expense_paise,
               SUM(CASE WHEN kind = 'transfer' THEN amount_paise ELSE 0 END) AS transfers_out_paise
        FROM transactions
        GROUP BY account_id
        """,
    )
    suspend fun getOutgoingAndCashflowTotals(): List<AccountMovementRow>

    @Query(
        """
        SELECT account_id,
               SUM(CASE WHEN kind = 'income' THEN amount_paise ELSE 0 END) AS income_paise,
               SUM(CASE WHEN kind = 'expense' THEN amount_paise ELSE 0 END) AS expense_paise,
               SUM(CASE WHEN kind = 'transfer' THEN amount_paise ELSE 0 END) AS transfers_out_paise
        FROM transactions
        GROUP BY account_id
        """,
    )
    fun observeOutgoingAndCashflowTotals(): Flow<List<AccountMovementRow>>

    @Query(
        """
        SELECT transfer_account_id AS account_id,
               SUM(amount_paise) AS transfers_in_paise
        FROM transactions
        WHERE kind = 'transfer' AND transfer_account_id IS NOT NULL
        GROUP BY transfer_account_id
        """,
    )
    suspend fun getTransferInTotals(): List<AccountTransferInRow>

    @Query(
        """
        SELECT transfer_account_id AS account_id,
               SUM(amount_paise) AS transfers_in_paise
        FROM transactions
        WHERE kind = 'transfer' AND transfer_account_id IS NOT NULL
        GROUP BY transfer_account_id
        """,
    )
    fun observeTransferInTotals(): Flow<List<AccountTransferInRow>>
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE (:includeArchived = 1 OR archived = 0) ORDER BY kind ASC, name ASC")
    fun observeAll(includeArchived: Int): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getById(id: String): CategoryEntity?

    @Upsert
    suspend fun upsert(entity: CategoryEntity)

    @Upsert
    suspend fun upsertAll(entities: List<CategoryEntity>)

    @Query("UPDATE categories SET archived = :archived WHERE id = :id")
    suspend fun setArchived(
        id: String,
        archived: Int,
    )

    @Query("SELECT * FROM category_overrides WHERE merchant = :merchant")
    suspend fun getOverride(merchant: String): CategoryOverrideEntity?

    @Query("SELECT * FROM category_overrides")
    suspend fun getAllOverrides(): List<CategoryOverrideEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOverride(entity: CategoryOverrideEntity)

    @Query("DELETE FROM category_overrides WHERE merchant = :merchant")
    suspend fun deleteOverride(merchant: String)
}

@Dao
interface TransactionDao {
    @Query(
        """
        SELECT * FROM transactions
        WHERE (:accountId IS NULL OR account_id = :accountId OR transfer_account_id = :accountId)
          AND (:categoryId IS NULL OR category_id = :categoryId)
        ORDER BY occurred_at DESC
        LIMIT :limit
        """,
    )
    fun observeFiltered(
        accountId: String?,
        categoryId: String?,
        limit: Int,
    ): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getById(id: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE raw_text_hash = :hash LIMIT 1")
    suspend fun findByRawTextHash(hash: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE dedupe_key = :dedupeKey LIMIT 1")
    suspend fun findByDedupeKey(dedupeKey: String): TransactionEntity?

    @Query(
        """
        SELECT * FROM transactions
        WHERE occurred_at BETWEEN :startMillis AND :endMillis
          AND amount_paise = :amountPaise
          AND kind = :kind
        """,
    )
    suspend fun findCandidates(
        startMillis: Long,
        endMillis: Long,
        amountPaise: Long,
        kind: String,
    ): List<TransactionEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: TransactionEntity)

    @Update
    suspend fun update(entity: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query(
        """
        UPDATE transactions
        SET category_id = :categoryId, category_source = 'user_override', user_edited = 1, updated_at = :updatedAt
        WHERE LOWER(merchant) = LOWER(:merchant)
        """,
    )
    suspend fun applyOverrideToMerchant(
        merchant: String,
        categoryId: String,
        updatedAt: Long,
    )

    @Query("UPDATE transactions SET possible_duplicate_of = NULL, updated_at = :updatedAt WHERE id = :id")
    suspend fun clearPossibleDuplicate(
        id: String,
        updatedAt: Long,
    )

    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun countAll(): Long
}

@Dao
interface TransactionLookupDao {
    @Query("SELECT * FROM transactions WHERE possible_duplicate_of IS NOT NULL ORDER BY occurred_at DESC")
    fun observePossibleDuplicates(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<TransactionEntity>

    @Query(
        """
        SELECT merchant FROM transactions
        WHERE merchant IS NOT NULL AND TRIM(merchant) != ''
        GROUP BY merchant
        ORDER BY MAX(occurred_at) DESC
        LIMIT :limit
        """,
    )
    suspend fun getDistinctMerchants(limit: Int): List<String>

    @Query(
        """
        SELECT category_id FROM transactions
        WHERE kind = :kind AND category_id IS NOT NULL
        GROUP BY category_id
        ORDER BY MAX(occurred_at) DESC
        LIMIT :limit
        """,
    )
    suspend fun getRecentCategoryIds(
        kind: String,
        limit: Int,
    ): List<String>
}

@Dao
interface PendingTransactionDao {
    @Query("SELECT * FROM pending_transactions ORDER BY occurred_at DESC")
    fun observeAll(): Flow<List<PendingTransactionEntity>>

    @Query("SELECT * FROM pending_transactions WHERE id = :id")
    suspend fun getById(id: String): PendingTransactionEntity?

    @Query("SELECT * FROM pending_transactions WHERE raw_text_hash = :hash LIMIT 1")
    suspend fun findByRawTextHash(hash: String): PendingTransactionEntity?

    @Query("SELECT * FROM pending_transactions WHERE dedupe_key = :dedupeKey LIMIT 1")
    suspend fun findByDedupeKey(dedupeKey: String): PendingTransactionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: PendingTransactionEntity)

    @Query("DELETE FROM pending_transactions WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface SuppressedKeyDao {
    @Query("SELECT key FROM suppressed_keys WHERE key IN (:keys)")
    suspend fun findExisting(keys: List<String>): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(entities: List<SuppressedKeyEntity>)

    @Query("DELETE FROM suppressed_keys WHERE key IN (:keys)")
    suspend fun deleteKeys(keys: List<String>)
}

@Dao
interface SettingsDao {
    @Query("SELECT value FROM settings WHERE key = :key")
    fun observeValue(key: String): Flow<String?>

    @Query("SELECT value FROM settings WHERE key = :key")
    suspend fun getValue(key: String): String?

    @Query("SELECT * FROM settings")
    suspend fun getAll(): List<SettingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SettingEntity)
}

@Dao
interface MetaDao {
    @Query("SELECT value FROM meta WHERE key = :key")
    suspend fun getValue(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MetaEntity)
}

@Dao
interface AccountMaintenanceDao {
    @Query("SELECT COUNT(*) FROM transactions WHERE account_id = :accountId OR transfer_account_id = :accountId")
    suspend fun countTransactionsForAccount(accountId: String): Long

    @Query("DELETE FROM transactions WHERE account_id = :accountId OR transfer_account_id = :accountId")
    suspend fun deleteTransactionsForAccount(accountId: String)

    @Query("DELETE FROM accounts WHERE id = :accountId")
    suspend fun deleteAccountById(accountId: String)

    @Query("DELETE FROM transactions WHERE source = 'email'")
    suspend fun deleteEmailTransactions()

    @Query("DELETE FROM pending_transactions WHERE source = 'email'")
    suspend fun deleteEmailPending()
}
