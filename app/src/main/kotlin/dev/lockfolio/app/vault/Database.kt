package dev.lockfolio.app.vault

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import java.io.File
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/** An item as JSON, the way it is in backups too. So a new field in the app does not need a new column here. */
@Entity(tableName = "items")
class ItemRow(@PrimaryKey val id: String, val json: String)

/** An item that is being filled in, and not saved yet. */
@Entity(tableName = "drafts")
class DraftRow(@PrimaryKey val id: String, val json: String)

/** The key that one scan is encrypted with. */
@Entity(tableName = "scans")
class ScanRow(@PrimaryKey val id: String, val key: ByteArray)

@Dao
interface VaultDao {
    @Query("SELECT * FROM items")
    suspend fun items(): List<ItemRow>

    @Upsert
    suspend fun put(items: List<ItemRow>)

    @Query("DELETE FROM items WHERE id = :id")
    suspend fun deleteItem(id: String)

    @Query("SELECT * FROM drafts")
    suspend fun drafts(): List<DraftRow>

    @Upsert
    suspend fun putDraft(draft: DraftRow)

    @Query("DELETE FROM drafts WHERE id = :id")
    suspend fun deleteDraft(id: String)

    @Query("SELECT id FROM scans")
    suspend fun scans(): List<String>

    @Query("SELECT `key` FROM scans WHERE id = :id")
    suspend fun scanKey(id: String): ByteArray?

    @Upsert
    suspend fun putScans(scans: List<ScanRow>)

    @Query("DELETE FROM scans WHERE id = :id")
    suspend fun deleteScan(id: String)
}

/** Every version of this is in app/schemas, and MigrationTest opens them all. */
@Database(entities = [ItemRow::class, DraftRow::class, ScanRow::class], version = 1)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun dao(): VaultDao

    companion object {
        /** Opens the file with SQLCipher. [key] is what [sqlCipherKey] gives, and has to stay as it is until the database is closed. */
        fun encrypted(context: Context, file: File, key: ByteArray): VaultDatabase {
            System.loadLibrary("sqlcipher")
            return builder(context, file).openHelperFactory(SupportOpenHelperFactory(key, null, false)).build()
        }

        /** Without a log that is written ahead, everything is in this one file once it is closed. */
        fun builder(context: Context, file: File) =
            Room.databaseBuilder(context, VaultDatabase::class.java, file.path).setJournalMode(JournalMode.TRUNCATE)
    }
}

/** `x'0123…'` tells SQLCipher that this is a key already. It would first make one from anything else, which takes long. */
fun sqlCipherKey(key: ByteArray): ByteArray {
    // Not by way of a String, because that could not be wiped.
    fun digit(value: Int) = "0123456789abcdef"[value].code.toByte()
    val text = ByteArray(2 * key.size + 3)
    text[0] = 'x'.code.toByte()
    text[1] = '\''.code.toByte()
    key.forEachIndexed { i, byte ->
        text[2 * i + 2] = digit(byte.toInt() shr 4 and 15)
        text[2 * i + 3] = digit(byte.toInt() and 15)
    }
    text[text.lastIndex] = '\''.code.toByte()
    return text
}
