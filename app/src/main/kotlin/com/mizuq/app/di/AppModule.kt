package com.mizuq.app.di

import android.content.Context
import com.mizuq.data.MizuqDataStore
import com.mizuq.data.crypto.KeystoreKeyManager
import com.mizuq.domain.backup.BackupCodec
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
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Storage, repository, and backup bindings backed by the encrypted `:data` store. */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun provideKeystoreKeyManager(
        @ApplicationContext context: Context,
    ): KeystoreKeyManager = KeystoreKeyManager(context)

    @Provides
    @Singleton
    fun provideDataStore(
        @ApplicationContext context: Context,
        keyManager: KeystoreKeyManager,
    ): MizuqDataStore = MizuqDataStore.openEncrypted(context, keyManager)

    @Provides
    @Singleton
    fun provideAccountRepository(store: MizuqDataStore): AccountRepository = store.accounts

    @Provides
    @Singleton
    fun provideAccountMaintenanceRepository(store: MizuqDataStore): AccountMaintenanceRepository =
        store.accountMaintenance

    @Provides
    @Singleton
    fun provideCategoryRepository(store: MizuqDataStore): CategoryRepository = store.categories

    @Provides
    @Singleton
    fun provideTransactionRepository(store: MizuqDataStore): TransactionRepository = store.transactions

    @Provides
    @Singleton
    fun provideTransactionLookupRepository(store: MizuqDataStore): TransactionLookupRepository =
        store.transactionLookups

    @Provides
    @Singleton
    fun providePendingTransactionRepository(store: MizuqDataStore): PendingTransactionRepository =
        store.pendingTransactions

    @Provides
    @Singleton
    fun provideSettingsRepository(store: MizuqDataStore): SettingsRepository = store.settings

    @Provides
    @Singleton
    fun provideMetaRepository(store: MizuqDataStore): MetaRepository = store.meta

    @Provides
    @Singleton
    fun provideStatsRepository(store: MizuqDataStore): StatsRepository = store.stats

    @Provides
    @Singleton
    fun provideBackupRepository(store: MizuqDataStore): BackupRepository = store.backup

    @Provides
    @Singleton
    fun provideBackupCrypto(store: MizuqDataStore): BackupCrypto = store.backupCrypto

    @Provides
    @Singleton
    fun provideBackupCodec(crypto: BackupCrypto): BackupCodec = BackupCodec(crypto)
}
