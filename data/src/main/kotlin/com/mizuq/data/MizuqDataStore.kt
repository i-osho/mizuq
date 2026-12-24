package com.mizuq.data

import android.content.Context
import com.mizuq.data.backup.BackupRepositoryImpl
import com.mizuq.data.backup.LazysodiumBackupCrypto
import com.mizuq.data.crypto.KeystoreKeyManager
import com.mizuq.data.db.MizuqDatabase
import com.mizuq.data.repo.AccountMaintenanceRepositoryImpl
import com.mizuq.data.repo.AccountRepositoryImpl
import com.mizuq.data.repo.CategoryRepositoryImpl
import com.mizuq.data.repo.MetaRepositoryImpl
import com.mizuq.data.repo.PendingTransactionRepositoryImpl
import com.mizuq.data.repo.SettingsRepositoryImpl
import com.mizuq.data.repo.StatsRepositoryImpl
import com.mizuq.data.repo.TransactionLookupRepositoryImpl
import com.mizuq.data.repo.TransactionRepositoryImpl
import com.mizuq.domain.backup.BackupCrypto
import com.mizuq.domain.backup.BackupRepository
import com.mizuq.domain.repository.AccountMaintenanceRepository
import com.mizuq.domain.repository.AccountRepository
import com.mizuq.domain.repository.CategoryRepository
import com.mizuq.domain.repository.MetaRepository
import com.mizuq.domain.repository.PendingTransactionRepository
import com.mizuq.domain.repository.SettingsRepository
import com.mizuq.domain.repository.TransactionLookupRepository
import com.mizuq.domain.repository.TransactionRepository
import com.mizuq.domain.stats.StatsRepository

/**
 * Encapsulates the encrypted Room/SQLCipher database and exposes only pure domain interfaces
 * so modules outside `:data` never depend on Room or SQLite types directly.
 */
class MizuqDataStore private constructor(
    private val db: MizuqDatabase,
) {
    val accounts: AccountRepository = AccountRepositoryImpl(db)
    val accountMaintenance: AccountMaintenanceRepository = AccountMaintenanceRepositoryImpl(db)
    val categories: CategoryRepository = CategoryRepositoryImpl(db)
    val transactions: TransactionRepository = TransactionRepositoryImpl(db)
    val transactionLookups: TransactionLookupRepository = TransactionLookupRepositoryImpl(db)
    val pendingTransactions: PendingTransactionRepository = PendingTransactionRepositoryImpl(db)
    val settings: SettingsRepository = SettingsRepositoryImpl(db)
    val meta: MetaRepository = MetaRepositoryImpl(db)
    val stats: StatsRepository = StatsRepositoryImpl(db)
    val backup: BackupRepository = BackupRepositoryImpl(db)
    val backupCrypto: BackupCrypto = LazysodiumBackupCrypto()

    /** Closes the underlying encrypted database handle. */
    fun close() {
        db.close()
    }

    companion object {
        /** Opens (or creates) the encrypted local ledger using an Android Keystore wrapped key. */
        fun openEncrypted(
            context: Context,
            keyManager: KeystoreKeyManager = KeystoreKeyManager(context),
            dbName: String = MizuqDatabase.DEFAULT_DB_NAME,
        ): MizuqDataStore {
            val key = keyManager.getOrCreateDatabaseKey()
            val db =
                try {
                    MizuqDatabase.openEncrypted(context, key, dbName)
                } finally {
                    key.fill(0)
                }
            return MizuqDataStore(db)
        }
    }
}
