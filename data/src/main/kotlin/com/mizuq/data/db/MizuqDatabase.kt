package com.mizuq.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/**
 * Primary encrypted Room database for mizuq (schema version 1).
 *
 * - Always backed by SQLCipher (`net.zetetic:sqlcipher-android`).
 * - Destructive fallback migrations are strictly forbidden.
 * - DB triggers enforce amount and transfer invariants that Room annotations cannot express.
 */
@Database(
    entities = [
        AccountEntity::class,
        CategoryEntity::class,
        TransactionEntity::class,
        PendingTransactionEntity::class,
        CategoryOverrideEntity::class,
        SuppressedKeyEntity::class,
        SettingEntity::class,
        MetaEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class MizuqDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao

    abstract fun categoryDao(): CategoryDao

    abstract fun transactionDao(): TransactionDao

    abstract fun transactionLookupDao(): TransactionLookupDao

    abstract fun pendingTransactionDao(): PendingTransactionDao

    abstract fun suppressedKeyDao(): SuppressedKeyDao

    abstract fun settingsDao(): SettingsDao

    abstract fun metaDao(): MetaDao

    abstract fun statsDao(): StatsDao

    abstract fun backupReadDao(): BackupReadDao

    abstract fun backupMergeDao(): BackupMergeDao

    abstract fun backupInsertDao(): BackupInsertDao

    abstract fun backupClearDao(): BackupClearDao

    abstract fun accountMaintenanceDao(): AccountMaintenanceDao

    companion object {
        const val DEFAULT_DB_NAME: String = "mizuq.db"

        /** Explicit non-destructive migration adding covering index for monthly/overview stats queries. */
        val MIGRATION_1_2: Migration =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS idx_tx_stats_cover " +
                            "ON transactions(occurred_at, account_id, kind, amount_paise)",
                    )
                }
            }

        /** Explicit non-destructive migration adding credit card billing cycle and reminder columns. */
        val MIGRATION_2_3: Migration =
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE accounts ADD COLUMN billing_cycle_start_day INTEGER")
                    db.execSQL("ALTER TABLE accounts ADD COLUMN due_days_after_cycle_end INTEGER")
                    db.execSQL(
                        "ALTER TABLE accounts ADD COLUMN repayment_reminder_enabled INTEGER NOT NULL DEFAULT 0",
                    )
                    db.execSQL("ALTER TABLE accounts ADD COLUMN repayment_reminder_days_before INTEGER")
                }
            }

        /**
         * Opens (or creates) an encrypted [MizuqDatabase] using [keyBytes].
         * Callers must never fall back to unencrypted storage or destructive migrations.
         */
        fun openEncrypted(
            context: Context,
            keyBytes: ByteArray,
            dbName: String = DEFAULT_DB_NAME,
        ): MizuqDatabase {
            System.loadLibrary("sqlcipher")
            val factory = SupportOpenHelperFactory(keyBytes.copyOf())
            return Room
                .databaseBuilder(context.applicationContext, MizuqDatabase::class.java, dbName)
                .openHelperFactory(factory)
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .addCallback(InvariantTriggersCallback)
                .build()
        }

        /**
         * Installs SQLite triggers enforcing transaction invariants on INSERT and UPDATE.
         */
        fun installInvariantTriggers(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS trg_tx_invariants_insert
                BEFORE INSERT ON transactions
                BEGIN
                    SELECT CASE
                        WHEN NEW.amount_paise < 0 THEN RAISE(ABORT, 'amount_paise must be >= 0')
                        WHEN NEW.kind = 'transfer' AND NEW.transfer_account_id IS NULL
                            THEN RAISE(ABORT, 'transfer requires transfer_account_id')
                        WHEN NEW.kind != 'transfer' AND NEW.transfer_account_id IS NOT NULL
                            THEN RAISE(ABORT, 'non-transfer cannot have transfer_account_id')
                        WHEN NEW.kind = 'transfer' AND NEW.transfer_account_id = NEW.account_id
                            THEN RAISE(ABORT, 'transfer accounts must differ')
                    END;
                END
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS trg_tx_invariants_update
                BEFORE UPDATE ON transactions
                BEGIN
                    SELECT CASE
                        WHEN NEW.amount_paise < 0 THEN RAISE(ABORT, 'amount_paise must be >= 0')
                        WHEN NEW.kind = 'transfer' AND NEW.transfer_account_id IS NULL
                            THEN RAISE(ABORT, 'transfer requires transfer_account_id')
                        WHEN NEW.kind != 'transfer' AND NEW.transfer_account_id IS NOT NULL
                            THEN RAISE(ABORT, 'non-transfer cannot have transfer_account_id')
                        WHEN NEW.kind = 'transfer' AND NEW.transfer_account_id = NEW.account_id
                            THEN RAISE(ABORT, 'transfer accounts must differ')
                    END;
                END
                """.trimIndent(),
            )
        }

        private object InvariantTriggersCallback : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                installInvariantTriggers(db)
            }

            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                db.execSQL("PRAGMA foreign_keys = ON;")
                db.query("PRAGMA cache_size = -16384;").close()
                db.query("PRAGMA temp_store = MEMORY;").close()
            }
        }
    }
}
