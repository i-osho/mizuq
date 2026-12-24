package com.mizuq.data.backup

import androidx.room.withTransaction
import com.mizuq.data.db.MetaEntity
import com.mizuq.data.db.MizuqDatabase
import com.mizuq.data.db.SettingEntity
import com.mizuq.data.db.SuppressedKeyEntity
import com.mizuq.data.repo.toDomain
import com.mizuq.data.repo.toEntity
import com.mizuq.domain.backup.BackupAccount
import com.mizuq.domain.backup.BackupCategory
import com.mizuq.domain.backup.BackupCategoryOverride
import com.mizuq.domain.backup.BackupPendingTransaction
import com.mizuq.domain.backup.BackupRepository
import com.mizuq.domain.backup.BackupSnapshot
import com.mizuq.domain.backup.BackupSuppressedKey
import com.mizuq.domain.backup.BackupTransaction
import com.mizuq.domain.backup.RestoreMode
import com.mizuq.domain.model.MetaKeys

/**
 * Room-backed [BackupRepository] performing logical snapshot export and atomic
 * single-transaction Replace or Merge restore.
 */
class BackupRepositoryImpl(
    private val db: MizuqDatabase,
) : BackupRepository {
    private val readDao = db.backupReadDao()
    private val mergeDao = db.backupMergeDao()
    private val insertDao = db.backupInsertDao()
    private val clearDao = db.backupClearDao()
    private val metaDao = db.metaDao()

    override suspend fun exportSnapshot(
        includePending: Boolean,
        exportedAtEpochMillis: Long,
    ): BackupSnapshot {
        val snapshot =
            db.withTransaction {
                val accounts = readDao.getAllAccounts().map { BackupAccount.fromDomain(it.toDomain()) }
                val categories = readDao.getAllCategories().map { BackupCategory.fromDomain(it.toDomain()) }
                val transactions = readDao.getAllTransactions().map { BackupTransaction.fromDomain(it.toDomain()) }
                val overrides =
                    readDao.getAllCategoryOverrides().map { BackupCategoryOverride.fromDomain(it.toDomain()) }
                val suppressed = readDao.getAllSuppressedKeys().map { BackupSuppressedKey(it.key, it.createdAt) }
                val settings = readDao.getAllSettings().associate { it.key to it.value }
                val pending =
                    if (includePending) {
                        readDao
                            .getAllPendingTransactions()
                            .map { BackupPendingTransaction.fromDomain(it.toDomain()) }
                    } else {
                        emptyList()
                    }
                BackupSnapshot(
                    schemaVersion = BackupSnapshot.CURRENT_SCHEMA_VERSION,
                    exportedAtEpochMillis = exportedAtEpochMillis,
                    accounts = accounts,
                    categories = categories,
                    transactions = transactions,
                    categoryOverrides = overrides,
                    suppressedKeys = suppressed,
                    settings = settings,
                    pendingTransactions = pending,
                )
            }
        return snapshot.sanitizedForExport()
    }

    override suspend fun restoreSnapshot(
        snapshot: BackupSnapshot,
        mode: RestoreMode,
    ) {
        val clean = snapshot.sanitizedForRestore()
        val accounts = clean.accounts.map { it.toDomain().toEntity() }
        val categories = clean.categories.map { it.toDomain().toEntity() }
        val transactions = clean.transactions.map { it.toDomain().toEntity() }
        val overrides = clean.categoryOverrides.map { it.toDomain().toEntity() }
        val suppressed = clean.suppressedKeys.map { SuppressedKeyEntity(it.key, it.createdAt) }
        val settings = clean.settings.map { (k, v) -> SettingEntity(k, v) }
        val pending = clean.pendingTransactions.map { it.toDomain().toEntity() }

        db.withTransaction {
            when (mode) {
                RestoreMode.REPLACE -> {
                    clearDao.clearPending()
                    clearDao.clearTransactions()
                    clearDao.clearCategoryOverrides()
                    clearDao.clearSuppressedKeys()
                    clearDao.clearCategories()
                    clearDao.clearAccounts()
                    clearDao.clearSettings()

                    // Insert parent tables first to satisfy foreign keys and triggers atomically.
                    insertDao.insertAccountsAbort(accounts)
                    insertDao.insertCategoriesAbort(categories)
                    insertDao.insertTransactionsAbort(transactions)
                    insertDao.insertCategoryOverridesAbort(overrides)
                    insertDao.insertSuppressedKeysAbort(suppressed)
                    insertDao.insertSettingsAbort(settings)
                    insertDao.insertPendingAbort(pending)
                }

                RestoreMode.MERGE -> {
                    mergeDao.insertAccountsIgnore(accounts)
                    mergeDao.insertCategoriesIgnore(categories)
                    mergeDao.insertTransactionsIgnore(transactions)
                    mergeDao.insertCategoryOverridesIgnore(overrides)
                    mergeDao.insertSuppressedKeysIgnore(suppressed)
                    mergeDao.insertSettingsIgnore(settings)
                    mergeDao.insertPendingIgnore(pending)
                }
            }
        }
    }

    override suspend fun recordLastBackupAt(epochMillis: Long) {
        metaDao.upsert(MetaEntity(key = MetaKeys.LAST_BACKUP_AT, value = epochMillis.toString()))
    }

    override suspend fun getLastBackupAt(): Long? = metaDao.getValue(MetaKeys.LAST_BACKUP_AT)?.toLongOrNull()
}
