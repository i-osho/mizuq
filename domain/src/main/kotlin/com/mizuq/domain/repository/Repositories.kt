/*
 * Pure domain repository interfaces implemented by `:data`.
 */
package com.mizuq.domain.repository

import com.mizuq.domain.model.Account
import com.mizuq.domain.model.AccountBalance
import com.mizuq.domain.model.AccountId
import com.mizuq.domain.model.Category
import com.mizuq.domain.model.CategoryId
import com.mizuq.domain.model.CategoryOverride
import com.mizuq.domain.model.ParsedTxn
import com.mizuq.domain.model.PendingTransaction
import com.mizuq.domain.model.Transaction
import com.mizuq.domain.model.TxId
import kotlinx.coroutines.flow.Flow

/** Outcome of ingesting a single [ParsedTxn] through dedupe and account auto-linking. */
public sealed interface IngestResult {
    /** Inserted as a new ledger transaction. */
    public data class Inserted(
        public val transaction: Transaction,
    ) : IngestResult

    /** Merged into an existing ledger transaction (e.g. matching RRN/ref or fallback window). */
    public data class Merged(
        public val transaction: Transaction,
    ) : IngestResult

    /** Stored with `possibleDuplicateOf` pointing at a resembling manual transaction. */
    public data class FlaggedPossibleDuplicate(
        public val transaction: Transaction,
        public val manualTxId: TxId,
    ) : IngestResult

    /** Queued in `pending_transactions` because no account matched (or source requires inbox review). */
    public data class QueuedPending(
        public val pending: PendingTransaction,
    ) : IngestResult

    /** Skipped as an exact duplicate (same `rawTextHash` or existing pending match). */
    public data object DuplicateSkipped : IngestResult

    /** Skipped because its hash or reference exists in `suppressed_keys`. */
    public data object SuppressedSkipped : IngestResult
}

/** Persistence contract for [Account] records and computed account balances. */
public interface AccountRepository {
    public fun observeAccounts(includeArchived: Boolean = false): Flow<List<Account>>

    public fun observeBalances(includeArchived: Boolean = false): Flow<List<AccountBalance>>

    public suspend fun getAccount(id: AccountId): Account?

    public suspend fun findByBankAndTail(
        bank: String,
        accountTail: String,
    ): Account?

    public suspend fun upsertAccount(account: Account)

    public suspend fun setArchived(
        id: AccountId,
        archived: Boolean,
        updatedAt: Long,
    )

    public suspend fun computeBalances(includeArchived: Boolean = false): List<AccountBalance>
}

/** Persistence contract for [Category] definitions and user merchant overrides. */
public interface CategoryRepository {
    public fun observeCategories(includeArchived: Boolean = false): Flow<List<Category>>

    public suspend fun getCategory(id: CategoryId): Category?

    public suspend fun upsertCategory(category: Category)

    public suspend fun upsertCategories(categories: List<Category>)

    public suspend fun setArchived(
        id: CategoryId,
        archived: Boolean,
    )

    public suspend fun getOverride(merchant: String): CategoryOverride?

    public suspend fun getAllOverrides(): List<CategoryOverride>

    public suspend fun setOverride(override: CategoryOverride)

    public suspend fun deleteOverride(merchant: String)
}

/** Persistence contract for ledger [Transaction] records and atomic ingestion. */
public interface TransactionRepository {
    public fun observeTransactions(
        accountId: AccountId? = null,
        categoryId: CategoryId? = null,
        limit: Int = 500,
    ): Flow<List<Transaction>>

    public suspend fun getTransaction(id: TxId): Transaction?

    public suspend fun insertManual(transaction: Transaction)

    public suspend fun updateTransaction(transaction: Transaction)

    /**
     * Re-inserts a previously deleted [transaction]. When [unsuppressAutoKeys] is true, any
     * `rawTextHash` or `dedupeKey` belonging to it is removed from `suppressed_keys`.
     */
    public suspend fun restoreDeletedTransaction(
        transaction: Transaction,
        unsuppressAutoKeys: Boolean,
    )

    /**
     * Deletes a transaction. When [suppressRescan] is true and the transaction came from an
     * automatic source (SMS/EMAIL), its `rawTextHash` and `dedupeKey` are added to
     * `suppressed_keys` inside the same database transaction.
     */
    public suspend fun deleteTransaction(
        id: TxId,
        suppressRescan: Boolean,
        nowEpochMillis: Long,
    ): Transaction?

    /**
     * Atomically deduplicates, categorizes, and stores or queues a [ParsedTxn].
     */
    public suspend fun ingestParsed(
        parsed: ParsedTxn,
        normalizedMerchant: String?,
        resolvedCategoryId: CategoryId?,
        forceInbox: Boolean = false,
        nowEpochMillis: Long,
    ): IngestResult

    /**
     * Applies [categoryId] with `USER_OVERRIDE` provenance to every transaction matching [merchant]
     * and persists the override atomically.
     */
    public suspend fun applyCategoryOverrideToMerchant(
        merchant: String,
        categoryId: CategoryId,
        nowEpochMillis: Long,
    )

    /** Resolves a `possibleDuplicateOf` pair by keeping the manual transaction and dropping the auto copy. */
    public suspend fun mergePossibleDuplicateIntoManual(
        autoTxId: TxId,
        nowEpochMillis: Long,
    )

    /** Resolves a `possibleDuplicateOf` pair by clearing the flag so both entries remain. */
    public suspend fun keepBothPossibleDuplicate(
        autoTxId: TxId,
        nowEpochMillis: Long,
    )
}

/** Focused read/lookup queries for duplicate review, merchant autocomplete, and category suggestions. */
public interface TransactionLookupRepository {
    public fun observePossibleDuplicates(): Flow<List<Transaction>>

    public suspend fun getTransactionsByIds(ids: List<TxId>): List<Transaction>

    public suspend fun getDistinctMerchants(limit: Int = 200): List<String>

    public suspend fun getRecentCategoryIds(
        kind: com.mizuq.domain.model.TxKind,
        limit: Int = 5,
    ): List<CategoryId>
}

/** Persistence contract for the pending inbox (`pending_transactions`). */
public interface PendingTransactionRepository {
    public fun observePending(): Flow<List<PendingTransaction>>

    public suspend fun getPending(id: TxId): PendingTransaction?

    /**
     * Moves a pending item into [accountId] inside a single transaction. If [alwaysLinkBankTail]
     * is true and the item has both bank and tail, saves that mapping on the target account.
     */
    public suspend fun linkToAccount(
        pendingId: TxId,
        accountId: AccountId,
        normalizedMerchant: String?,
        categoryId: CategoryId?,
        alwaysLinkBankTail: Boolean,
        nowEpochMillis: Long,
    ): IngestResult

    /** Links a group of pending inbox items atomically to [accountId] with optional `(bank, tail)` save. */
    public suspend fun linkBatchToAccount(
        items: List<PendingLinkRequest>,
        accountId: AccountId,
        alwaysLinkBankTail: Boolean,
        nowEpochMillis: Long,
    ): Int

    /** Dismisses a pending item and records its keys in `suppressed_keys` so re-scans skip it. */
    public suspend fun dismissPending(
        pendingId: TxId,
        nowEpochMillis: Long,
    )
}

/** Per-item resolved metadata used during bulk linking from the Inbox. */
public data class PendingLinkRequest(
    public val pendingId: TxId,
    public val normalizedMerchant: String?,
    public val categoryId: CategoryId?,
)

/** Persistence contract for user settings (`settings` table). */
public interface SettingsRepository {
    public fun observeBoolean(
        key: String,
        defaultValue: Boolean,
    ): Flow<Boolean>

    public suspend fun getBoolean(
        key: String,
        defaultValue: Boolean,
    ): Boolean

    public suspend fun setBoolean(
        key: String,
        value: Boolean,
    )

    public fun observeString(key: String): Flow<String?>

    public suspend fun getString(key: String): String?

    public suspend fun setString(
        key: String,
        value: String,
    )

    public suspend fun getAllSettings(): Map<String, String>
}

/** Persistence contract for internal metadata (`meta` table). */
public interface MetaRepository {
    public suspend fun getValue(key: String): String?

    public suspend fun setValue(
        key: String,
        value: String,
    )
}

/** Destructive account maintenance and full local ledger reset operations. */
public interface AccountMaintenanceRepository {
    public suspend fun countTransactionsForAccount(accountId: AccountId): Long

    /** Atomically deletes [accountId] and every transaction referencing it as source or transfer destination. */
    public suspend fun deleteAccountAndTransactions(accountId: AccountId)

    /** Atomically removes all transactions and pending inbox items imported from `Source.EMAIL`. */
    public suspend fun deleteEmailImportedTransactions()

    /** Atomically clears every user table in the local encrypted database. */
    public suspend fun wipeAllData()
}
