package dev.paperkeep.app

import android.net.Uri
import dev.paperkeep.app.vault.OpenVault
import dev.paperkeep.app.vault.Restored
import dev.paperkeep.app.vault.VaultState
import dev.paperkeep.core.Item
import dev.paperkeep.core.ItemType
import dev.paperkeep.core.Scan
import dev.paperkeep.core.item
import dev.paperkeep.core.vault.Password
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile
import kotlin.random.Random
import kotlin.time.toKotlinInstant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BackupsTest {
    private val app = TestApp.instance
    private val here = app.graph
    private val there = app.onAnotherPhone("new phone")
    private val file = File(app.cacheDir, "paperkeep.vault")
    private val uri = Uri.fromFile(file)

    private val passport = item(ItemType.IDENTITY, "Passport", "number" to "Z1234567", "expiry" to "2030-01-31") { copy(person = "Asha", tags = listOf("travel")) }
    private val card = item(ItemType.CARD, "Everyday card", "number" to "4111111111111111")
    private val picture = Random.nextBytes(2_500_000)

    private suspend fun OpenVault.save(item: Item, vararg scans: ByteArray) {
        keep(item)
        scans.forEach { addScan(item.id, "image/jpeg") { it.inputStream() } }
        save(item)
    }

    private suspend fun AppGraph.backUp(password: String = PASSWORD, isMaster: Boolean = true) = Password(password).use { backups.write(vault.open, uri, it, isMaster) }
    private suspend fun AppGraph.restore(password: String = PASSWORD) = Password(password).use { backups.restore(vault.open, uri, it) }
    private suspend fun AppGraph.check(password: String = PASSWORD) = Password(password).use { backups.check(uri, it) }

    @Test fun `a backup from one phone restores everything on a new one`() = runBlocking {
        val old = here.vault.create(PASSWORD)
        old.save(passport, picture, byteArrayOf(1, 2, 3))
        old.save(card)
        assertNull(here.settings.settings.value.lastBackup)
        here.backUp()
        assertEquals(app.now.toInstant().toKotlinInstant(), here.settings.settings.value.lastBackup)

        // The way that Setup does it.
        val contents = there.check()
        assertTrue(contents.masterPassword)
        assertEquals(2, contents.items.size)
        assertEquals(VaultState.New, there.vault.state.value)
        val new = there.vault.create(PASSWORD) { assertEquals(Restored(2, 0, 0), Password(PASSWORD).use { typed -> there.backups.restore(it, uri, typed) }) }
        assertEquals(old.items.value, new.items.value)
        val (front, back) = new[passport.id]!!.scans
        assertArrayEquals(picture, new.open(front).use { it.readBytes() })
        assertArrayEquals(byteArrayOf(1, 2, 3), new.open(back).use { it.readBytes() })

        // With new keys, so nothing on the new phone can be opened with something from the old one.
        val sealed = File(app.noBackupFilesDir, "scans/${front.id}").readBytes()
        assertFalse(sealed.contentEquals(File(app.cacheDir, "new phone/scans/${front.id}").readBytes()))
        there.vault.lock()
        assertTrue(there.vault.unlock(PASSWORD))
        assertEquals(2, there.vault.open.items.value.size)
    }

    @Test fun `a backup can have a password of its own`() = runBlocking {
        here.vault.create(PASSWORD).save(card)
        here.backUp("for the bank safe", isMaster = false)
        val e = assertThrows(IOException::class.java) { runBlocking { there.check(PASSWORD) } }
        assertTrue(e.message!!, "password" in e.message!!)
        assertFalse(there.check("for the bank safe").masterPassword)
    }

    @Test fun `restoring into a vault that is in use loses nothing`() = runBlocking {
        val mine = here.vault.create(PASSWORD)
        mine.save(passport, picture)
        mine.save(card)
        here.backUp()

        // After the backup, one item changes, one is new, and one is deleted by mistake.
        app.now = app.now.plusDays(1)
        mine.save(mine[passport.id]!!.copy(title = "Old passport"))
        val note = item(ItemType.NOTE, "Wi-Fi") { copy(notes = "The router is in the attic") }
        mine.save(note)
        mine.delete(card.id)
        assertEquals(Restored(added = 1, updated = 0, same = 1), here.restore())
        assertEquals(listOf("Everyday card", "Old passport", "Wi-Fi"), mine.items.value.map { it.title })

        // The other way round, what is newer in the backup wins.
        val other = there.vault.create(PASSWORD)
        there.restore()
        assertEquals("Passport", other[passport.id]!!.title)
        here.backUp()
        assertEquals(Restored(added = 1, updated = 1, same = 1), there.restore())
        assertEquals("Old passport", other[passport.id]!!.title)
        assertArrayEquals(picture, other.open(other[passport.id]!!.scans.single()).use { it.readBytes() })
    }

    @Test fun `a damaged backup changes nothing`() = runBlocking {
        here.vault.create(PASSWORD).save(passport, picture)
        here.backUp()
        file.writeBytes(file.readBytes().dropLast(1000).toByteArray())
        assertThrows(IOException::class.java) { runBlocking { there.check() } }
        assertThrows(IOException::class.java) { runBlocking { there.vault.create(PASSWORD) { open -> Password(PASSWORD).use { there.backups.restore(open, uri, it) } } } }
        assertEquals(VaultState.New, there.vault.state.value)

        val open = there.vault.create(PASSWORD)
        open.save(card)
        assertThrows(IOException::class.java) { runBlocking { there.restore() } }
        assertEquals(listOf(card.title), open.items.value.map { it.title })
        assertEquals("No scan of it is left behind", emptyList<String>(), File(app.cacheDir, "new phone/scans").list().orEmpty().toList())
    }

    @Test fun `a backup that cannot be written is not one`() = runBlocking {
        here.vault.create(PASSWORD).save(passport)
        val nowhere = Uri.fromFile(File(app.cacheDir, "no such folder/paperkeep.vault"))
        assertThrows(IOException::class.java) { runBlocking { Password(PASSWORD).use { here.backups.write(here.vault.open, nowhere, it, true) } } }
        assertNull(here.settings.settings.value.lastBackup)
    }

    @Test fun `drafts are not in a backup`() = runBlocking {
        val open = here.vault.create(PASSWORD)
        open.keep(passport)
        open.save(card)
        assertEquals(listOf(card.title), here.backUp().items.map { it.title })
    }

    @Test fun `an export can be read without the app`() = runBlocking {
        val open = here.vault.create(PASSWORD)
        open.save(passport, picture)
        open.save(card)
        val zip = File(app.cacheDir, "export.zip")
        assertEquals(2, here.backups.export(open, Uri.fromFile(zip)).size)
        ZipFile(zip).use { files ->
            val names = files.entries().asSequence().map { it.name }.toList()
            val text = names.single { it.endsWith("/Passport.txt") }
            assertTrue("Z1234567" in files.getInputStream(files.getEntry(text)).reader().readText())
            val front = names.single { it.endsWith("Front.jpg") }
            assertArrayEquals(picture, files.getInputStream(files.getEntry(front)).readBytes())
        }
        assertNull("It does not count as a backup", here.settings.settings.value.lastBackup)
    }

    @Test fun `a scan that is in the backup and here already is not stored twice`() = runBlocking {
        val open = here.vault.create(PASSWORD)
        open.save(passport, picture)
        here.backUp()
        here.restore()
        assertEquals(1, File(app.noBackupFilesDir, "scans").list()!!.size)
        val scan: Scan = open[passport.id]!!.scans.single()
        assertNotNull(open.open(scan).use { it.read() })
    }
}
