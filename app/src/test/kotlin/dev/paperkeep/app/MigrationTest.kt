package dev.paperkeep.app

import android.database.sqlite.SQLiteDatabase
import dev.paperkeep.app.vault.DraftRow
import dev.paperkeep.app.vault.ItemRow
import dev.paperkeep.app.vault.ScanRow
import dev.paperkeep.app.vault.VaultDatabase
import dev.paperkeep.core.Item
import dev.paperkeep.core.ItemType
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Opens a vault as every earlier version of the app has left it. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val context = TestApp.instance
    private val schemas = File("schemas/${VaultDatabase::class.java.name}").listFiles()!!.sortedBy { it.nameWithoutExtension.toInt() }

    /** What version 1 has written. It must be readable for ever, so this text never changes. */
    private val passport = """{"id":"7f0c","type":"identity","title":"Passport","person":"Asha","tags":["travel"],"favourite":true,"fields":[""" +
        """{"key":"number","label":"Number","value":"Z1234567","secret":true},{"key":"expiry","label":"Expiry date","type":"date","value":"2030-01-31","due":true}],""" +
        """"notes":"In the blue folder","scans":[{"id":"a1","name":"Front","mime":"image/jpeg","size":3}],"remindDays":[90,7],"created":"2026-01-01T00:00:00Z","updated":"2026-02-01T00:00:00Z"}"""

    /** The statements that an earlier version ran, from the schema it was released with. */
    private fun SQLiteDatabase.create(schema: File) {
        val content = Json.parseToJsonElement(schema.readText()).jsonObject.getValue("database").jsonObject
        content.getValue("entities").jsonArray.map { it.jsonObject }.forEach { table ->
            (listOf(table) + table["indices"]?.jsonArray.orEmpty().map { it.jsonObject }).forEach {
                execSQL(it.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table.getValue("tableName").jsonPrimitive.content))
            }
        }
        content.getValue("setupQueries").jsonArray.forEach { execSQL(it.jsonPrimitive.content) }
        version = schema.nameWithoutExtension.toInt()
    }

    @Test fun `every earlier version of the vault still opens`() = runBlocking {
        schemas.forEach { schema ->
            val file = File(context.cacheDir, "old-${schema.nameWithoutExtension}.db")
            SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
                old.create(schema)
                old.execSQL("INSERT INTO items (id, json) VALUES ('7f0c', ?)", arrayOf(passport))
                old.execSQL("INSERT INTO drafts (id, json) VALUES ('7f0c', ?)", arrayOf(passport))
                old.execSQL("INSERT INTO scans (id, `key`) VALUES ('a1', x'0102')")
            }
            val database = VaultDatabase.builder(context, file).build()
            try {
                val dao = database.dao()
                val item = Json.decodeFromString<Item>(dao.items().single().json)
                assertEquals(ItemType.IDENTITY, item.type)
                assertEquals("Z1234567", item["number"])
                assertEquals("2030-01-31", item["expiry"])
                assertEquals(listOf(90, 7), item.remindDays)
                assertEquals("a1", item.scans.single().id)
                assertEquals(passport, dao.drafts().single().json)
                assertArrayEquals(byteArrayOf(1, 2), dao.scanKey("a1"))
                dao.put(listOf(ItemRow("new", "{}")))
                dao.putDraft(DraftRow("new", "{}"))
                dao.putScans(listOf(ScanRow("new", ByteArray(32))))
                assertEquals(2, dao.items().size)
            } finally {
                database.close()
            }
        }
    }

    @Test fun `the version of the database is in the repository`() = assertEquals((1..schemas.size).toList(), schemas.map { it.nameWithoutExtension.toInt() })
}
