package com.mizuq.data.spike

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mizuq.data.crypto.KeystoreKeyManager
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@Entity(tableName = "spike_notes")
internal data class SpikeNoteEntity(
    @PrimaryKey val id: String,
    val secretMarker: String,
)

@Dao
internal interface SpikeNoteDao {
    @Insert
    fun insert(note: SpikeNoteEntity)

    @Query("SELECT secretMarker FROM spike_notes WHERE id = :id")
    fun getMarker(id: String): String?
}

@Database(entities = [SpikeNoteEntity::class], version = 1, exportSchema = false)
internal abstract class SpikeDatabase : RoomDatabase() {
    abstract fun noteDao(): SpikeNoteDao
}

/**
 * Step 9a real-device spike verifying:
 * - Android Keystore AES-256-GCM wrapping/unwrapping of a random 256-bit DB key
 * - Room + SQLCipher (`net.zetetic:sqlcipher-android`) open, write, close, reopen
 * - Ciphertext at rest (no plaintext marker on disk; plain SQLite cannot open it)
 * - Wrong key cannot open the encrypted database
 */
@RunWith(AndroidJUnit4::class)
class SqlCipherSpikeTest {
    @Test
    fun roomWithSqlCipherAndKeystoreEncryptsAtRestAndPersistsAcrossReopen() {
        System.loadLibrary("sqlcipher")
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "mizuq_sqlcipher_spike.db"
        val keyManager =
            KeystoreKeyManager(
                context = context,
                keyAlias = "mizuq_spike_wrapping_key_v1",
                wrappedKeyFileName = "mizuq_spike_db_key.bin",
            )
        val dbFile: File = context.getDatabasePath(dbName)
        context.deleteDatabase(dbName)
        keyManager.clearWrappedKey()

        val marker = "MIZUQ_SECRET_PLAINTEXT_CANARY_948271"

        try {
            // 1. Create DB with freshly generated Keystore-wrapped 256-bit key.
            val key1 = keyManager.getOrCreateDatabaseKey()
            val db1 =
                Room
                    .databaseBuilder(context, SpikeDatabase::class.java, dbName)
                    .openHelperFactory(SupportOpenHelperFactory(key1))
                    .build()
            db1.noteDao().insert(SpikeNoteEntity(id = "n1", secretMarker = marker))
            assertEquals(marker, db1.noteDao().getMarker("n1"))
            db1.close()

            // 2. Verify raw file on disk contains no plaintext canary.
            assertTrue("Encrypted DB file must exist", dbFile.isFile && dbFile.length() > 0L)
            val rawBytes = dbFile.readBytes()
            val asLatin1 = String(rawBytes, Charsets.ISO_8859_1)
            assertFalse("Plaintext canary must not appear in encrypted DB bytes", asLatin1.contains(marker))

            // 3. Verify standard unencrypted Android SQLite cannot read the DB.
            val plainReadFailed =
                try {
                    SQLiteDatabase
                        .openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
                        .use { plain ->
                            plain.rawQuery("SELECT * FROM spike_notes", null).use { it.count }
                        }
                    false
                } catch (_: Exception) {
                    true
                }
            assertTrue("Unencrypted SQLite must fail to read SQLCipher DB", plainReadFailed)

            // 4. Verify wrong key fails to open/query the DB.
            val wrongKey = ByteArray(32) { 0x42 }
            val wrongKeyFailed =
                try {
                    val wrongDb =
                        Room
                            .databaseBuilder(context, SpikeDatabase::class.java, dbName)
                            .openHelperFactory(SupportOpenHelperFactory(wrongKey))
                            .build()
                    try {
                        wrongDb.noteDao().getMarker("n1")
                        false
                    } finally {
                        wrongDb.close()
                    }
                } catch (_: Exception) {
                    true
                }
            assertTrue("Wrong SQLCipher key must fail to read DB", wrongKeyFailed)

            // 5. Reopen using unwrapped Keystore key and verify data persists.
            val key2 = keyManager.getOrCreateDatabaseKey()
            val db2 =
                Room
                    .databaseBuilder(context, SpikeDatabase::class.java, dbName)
                    .openHelperFactory(SupportOpenHelperFactory(key2))
                    .build()
            assertEquals(marker, db2.noteDao().getMarker("n1"))
            db2.close()
        } finally {
            context.deleteDatabase(dbName)
            keyManager.clearWrappedKey()
        }
    }
}
