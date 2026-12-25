package dev.paperkeep.app

import android.content.ContextWrapper
import android.content.Intent
import android.database.sqlite.SQLiteException
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.provider.OpenableColumns
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.paperkeep.app.capture.Import
import dev.paperkeep.app.remind.TitleSealer
import dev.paperkeep.app.vault.NativeArgon2
import dev.paperkeep.app.vault.OpenVault
import dev.paperkeep.app.vault.Pages
import dev.paperkeep.app.vault.Vault
import dev.paperkeep.app.vault.VaultDamagedException
import dev.paperkeep.app.vault.VaultDatabase
import dev.paperkeep.app.vault.VaultState
import dev.paperkeep.app.vault.sqlCipherKey
import dev.paperkeep.core.Item
import dev.paperkeep.core.ItemType
import dev.paperkeep.core.item
import dev.paperkeep.core.javaArgon2
import dev.paperkeep.core.vault.Argon2Settings
import dev.paperkeep.core.vault.Password
import dev.paperkeep.core.vault.randomBytes
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** What only a real Android can show: SQLCipher, the C code of Argon2, the Keystore, and files that are decrypted while another app reads them. */
@RunWith(AndroidJUnit4::class)
class OnDeviceTest {
    @get:Rule val folder = TemporaryFolder()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as PaperkeepApp

    /** The whole app, with nothing in it replaced, on a phone where nobody has used it yet. */
    private fun phone(name: String): AppGraph {
        val files = File(folder.root, name).apply { mkdirs() }
        return AppGraph(object : ContextWrapper(app) {
            override fun getApplicationContext() = this
            override fun getNoBackupFilesDir() = files
        })
    }

    private val passport = item(ItemType.IDENTITY, "Passport", "number" to "Z1234567") { copy(person = "Asha", notes = "In the blue folder") }

    private suspend fun Vault.create(): OpenVault {
        Password(PASSWORD).use { create(it) }
        return open
    }

    private suspend fun Vault.unlock(text: String) = Password(text).use { unlock(it) }
    private val Vault.open get() = (state.value as VaultState.Open).vault

    private suspend fun OpenVault.save(item: Item, vararg scans: Pair<String, ByteArray>): Item {
        keep(item)
        scans.forEach { (mime, bytes) -> addScan(item.id, mime) { bytes.inputStream() } }
        save(item)
        return this[item.id]!!
    }

    private fun jpeg(width: Int, height: Int, colour: Int = Color.BLUE) = ByteArrayOutputStream().also { output ->
        val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(picture).drawCircle(width / 2f, height / 2f, height / 3f, Paint().apply { color = colour })
        picture.compress(Bitmap.CompressFormat.JPEG, 90, output)
    }.toByteArray()

    @Test fun bothKindsOfArgon2Agree() {
        // From the tests of the reference implementation.
        val known = NativeArgon2.hash("password".toByteArray(), "somesalt".toByteArray(), Argon2Settings(memory = 64 * 1024, passes = 2, lanes = 1))
        assertEquals("09316115d5cf24ed5a15a31a3ba326e5cf32edc24702987c02b6566f61913cf7", known.joinToString("") { "%02x".format(it) })
        listOf(Argon2Settings.LOWEST, Argon2Settings(memory = 20_000, passes = 3, lanes = 4)).forEach { settings ->
            val salt = randomBytes(16)
            val password = "pässword".toByteArray()
            assertArrayEquals("$settings", javaArgon2.hash(password.clone(), salt, settings), NativeArgon2.hash(password.clone(), salt, settings))
        }
    }

    @Test fun theVaultIsOnlyNoiseWithoutItsKey() = runBlocking {
        val graph = phone("one")
        graph.vault.create().save(passport, "image/jpeg" to jpeg(400, 300))
        graph.vault.lock()
        assertFalse(graph.vault.unlock("not the password"))

        val files = File(folder.root, "one").walk().filter { it.isFile }.toList()
        val database = files.single { it.name == "vault.db" }
        assertEquals(1, files.count { it.parentFile!!.name == "scans" })
        files.forEach { file ->
            val text = file.readBytes().toString(Charsets.ISO_8859_1)
            listOf("SQLite format", "Z1234567", "Asha", "blue folder", "JFIF", "CREATE TABLE").forEach { assertFalse("${file.name} has $it in it", it in text) }
        }
        val wrong = VaultDatabase.encrypted(app, database, sqlCipherKey(randomBytes()))
        assertThrows(SQLiteException::class.java) { runBlocking { wrong.dao().items() } }
        wrong.close()

        assertTrue(graph.vault.unlock(PASSWORD))
        assertEquals("Z1234567", graph.vault.open.items.value.single()["number"])
        graph.vault.lock()
    }

    /** SQLite and Room start with an empty file when one is broken, unless somebody stops them. Here that would throw away what may still be saved. */
    @Test fun aDamagedVaultIsNeverThrownAway() = runBlocking {
        val graph = phone("one")
        val open = graph.vault.create()
        repeat(20) { i -> open.save(item(ItemType.NOTE, "Note $i") { copy(notes = "word ".repeat(500)) }) }
        open.save(passport, "image/jpeg" to jpeg(400, 300))
        graph.vault.lock()
        val database = File(folder.root, "one/vault.db")
        val good = database.readBytes()

        listOf(100, good.size / 2, good.size - 100).forEach { place ->
            RandomAccessFile(database, "rw").use {
                it.seek(place.toLong())
                it.write(ByteArray(50) { 7 })
            }
            val broken = database.readBytes()
            assertThrows("At $place", VaultDamagedException::class.java) { runBlocking { graph.vault.unlock(PASSWORD) } }
            assertEquals(VaultState.Locked, graph.vault.state.value)
            assertArrayEquals("At $place", broken, database.readBytes())
            assertEquals(1, File(folder.root, "one/scans").list()!!.size)
            database.writeBytes(good)
        }
        assertTrue(graph.vault.unlock(PASSWORD))
        assertEquals(21, graph.vault.open.items.value.size)
        graph.vault.lock()
    }

    @Test fun aBackupFromOnePhoneRestoresEverythingOnANewOne() = runBlocking {
        val old = phone("old")
        val new = phone("new")
        val file = Uri.fromFile(File(folder.root, "paperkeep.vault"))
        val picture = jpeg(1200, 900)
        val saved = old.vault.create().save(passport, "image/jpeg" to picture)
        Password(PASSWORD).use { old.backups.write(old.vault.open, file, it, isMasterPassword = true) }
        Password(PASSWORD).use { typed -> new.vault.create(typed) { vault -> Password(PASSWORD).use { new.backups.restore(vault, file, it) } } }
        assertEquals(listOf(saved), new.vault.open.items.value)
        assertArrayEquals(picture, new.vault.open.open(saved.scans.single()).use { it.readBytes() })
        new.vault.lock()
        assertTrue(new.vault.unlock(PASSWORD))
        listOf(old, new).forEach { it.vault.lock() }
    }

    @Test fun aSharedPdfHasEverythingInItAndCanComeBackIn() = runBlocking {
        val vault = app.graph.vault.takeIf { it.state.value == VaultState.New } ?: phone("one").vault
        val open = vault.create()
        val item = open.save(passport, "image/jpeg" to jpeg(900, 600), "image/jpeg" to jpeg(600, 900))
        // Shares are handed out by the app itself, so this one has to go through it.
        val uri = stream(app.graph.sharing.item(open, item, withSecrets = true))
        // A mail app only reads the first one when the mail is sent, and there can be a second one by then.
        stream(app.graph.sharing.item(open, item, withSecrets = false))
        app.contentResolver.query(uri, null, null, null, null)!!.use {
            it.moveToFirst()
            assertEquals("Passport.pdf", it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)))
        }

        val note = item(ItemType.NOTE, "Copy")
        open.keep(note)
        Import(uri.toString()).into(open, note.id, app)
        val scan = open.drafts.value.getValue(note.id).scans.single()
        assertTrue(scan.isPdf)
        val pages = Pages(open, app.graph.plainFiles)
        assertEquals("One of text, and one for each picture", 3, pages.count(scan))
        val picture = pages.picture(scan, 1, 800)
        assertEquals(800, picture.width)
        val middle = picture.getPixel(picture.width / 2, picture.height / 2)
        assertTrue("The blue circle is there", Color.blue(middle) > 200 && Color.red(middle) < 60)
        vault.lock()
    }

    @Suppress("DEPRECATION")
    private fun stream(chooser: Intent): Uri = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!.getParcelableExtra(Intent.EXTRA_STREAM)!!

    @Test fun titlesAreEncryptedByTheKeystore() {
        val sealed = TitleSealer().seal("Passport", "item 1")!!
        assertFalse("Passport" in sealed.toString(Charsets.ISO_8859_1))
        assertEquals("Passport", TitleSealer().open(sealed, "item 1"))
        assertNull("It belongs to one item", TitleSealer().open(sealed, "item 2"))
    }

    @Test fun aKeyForFingerprintsNeedsOne() = runBlocking {
        val graph = phone("one")
        graph.vault.create()
        val cipher = graph.vault.newFingerprintCipher()
        if (graph.fingerprintKey.isAvailable) {
            assertNotNull(cipher)
            assertFalse("Nobody has touched the sensor", graph.vault.addFingerprint(cipher!!))
        } else {
            assertNull(cipher)
        }
        assertFalse(graph.vault.hasFingerprint.value)
        graph.vault.lock()
    }

    private companion object {
        const val PASSWORD = "correct horse battery"
    }
}
