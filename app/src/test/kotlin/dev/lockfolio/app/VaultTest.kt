package dev.lockfolio.app

import dev.lockfolio.app.ui.reason
import dev.lockfolio.app.vault.FingerprintUnlock
import dev.lockfolio.app.vault.OpenVault
import dev.lockfolio.app.vault.Vault
import dev.lockfolio.app.vault.VaultLockedException
import dev.lockfolio.app.vault.VaultState
import dev.lockfolio.core.Item
import dev.lockfolio.core.ItemType
import dev.lockfolio.core.Scan
import dev.lockfolio.core.item
import dev.lockfolio.core.vault.Password
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.Duration
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
class VaultTest {
    private val app = TestApp.instance
    private val vault = app.graph.vault
    private val folder = app.noBackupFilesDir
    private val scans get() = File(folder, "scans").list().orEmpty().toSet()
    private val passport = item(ItemType.IDENTITY, "Passport", "number" to "Z1234567")

    private fun afterRestart(): Vault = app.afterRestart().vault

    private suspend fun OpenVault.scan(id: String, bytes: ByteArray, mime: String = "image/jpeg"): Scan {
        addScan(id, mime) { bytes.inputStream() }
        return drafts.value.getValue(id).scans.last()
    }

    @Test fun `only the right password opens the vault`() = runBlocking {
        assertEquals(VaultState.New, vault.state.value)
        vault.create(PASSWORD).save(passport)
        vault.lock()
        assertEquals(VaultState.Locked, vault.state.value)
        assertFalse(vault.unlock("correct horse"))
        assertEquals(VaultState.Locked, vault.state.value)
        assertTrue(vault.unlock(PASSWORD))
        assertEquals("Z1234567", vault.open.items.value.single()["number"])
        vault.lock()

        val later = afterRestart()
        assertEquals(VaultState.Locked, later.state.value)
        assertTrue(later.unlock(PASSWORD))
        assertEquals("Passport", later.open.items.value.single().title)
    }

    @Test fun `what lies around outside the database gives nothing away`() = runBlocking {
        app.graph.settings.change { copy(titlesInNotifications = true) }
        val open = vault.create(PASSWORD)
        val expiring = item(ItemType.IDENTITY, "Passport", "number" to "Z1234567", "expiry" to "2027-06-01") { copy(id = "7f0c", person = "Asha") }
        open.keep(expiring)
        val secret = "a very private scan".repeat(100).toByteArray()
        open.scan(expiring.id, secret)
        open.save(expiring)
        vault.lock()

        val files = folder.walk().filter { it.isFile && !it.name.startsWith("vault.db") }.toList()
        assertTrue(files.map { it.name }.containsAll(listOf("vault.json", "settings.json", "reminders.json")))
        assertEquals(1, scans.size)
        files.forEach { file ->
            val text = file.readBytes().toString(Charsets.ISO_8859_1)
            listOf("Passport", "Z1234567", "Asha", "private", PASSWORD, "Identity").forEach { assertFalse("${file.name} has $it in it", it in text) }
        }
    }

    @Test fun `after a few wrong passwords there is a wait, and a restart does not shorten it`() = runBlocking {
        vault.create(PASSWORD)
        vault.lock()
        repeat(5) {
            assertEquals(0.seconds, vault.attempts.wait())
            assertFalse(vault.unlock("wrong password $it"))
        }
        assertTrue(vault.attempts.wait() > 20.seconds)
        assertFalse("Even the right one has to wait", vault.unlock(PASSWORD))
        assertTrue(afterRestart().attempts.wait() > 20.seconds)

        ShadowSystemClock.advanceBy(Duration.ofMinutes(1))
        assertFalse(vault.unlock("wrong again"))
        val longer = vault.attempts.wait()
        assertTrue("Every further one makes it longer: $longer", longer > 50.seconds)
        ShadowSystemClock.advanceBy(Duration.ofMinutes(10))
        assertTrue(vault.unlock(PASSWORD))
        assertEquals("And then it starts afresh", 0.seconds, vault.attempts.wait())
    }

    @Test fun `asking for the password again gives nobody more attempts`() = runBlocking {
        vault.create(PASSWORD)
        repeat(5) { assertFalse(Password("wrong").use { vault.isPassword(it) }) }
        assertFalse(Password(PASSWORD).use { vault.isPassword(it) })
        assertTrue(vault.attempts.wait() > 0.minutes)
    }

    @Test fun `a changed password is the only one that works`() = runBlocking {
        vault.create(PASSWORD).save(passport)
        assertFalse(vault.change("something else", "new password"))
        assertTrue(vault.change(PASSWORD, "new password"))
        vault.lock()
        assertFalse(vault.unlock(PASSWORD))
        assertTrue(vault.unlock("new password"))
        assertEquals(1, vault.open.items.value.size)
    }

    private suspend fun Vault.change(old: String, new: String) = Password(old).use { typed -> Password(new).use { changePassword(typed, it) } }

    @Test fun `a fingerprint opens the vault, until one is added to the phone`() = runBlocking {
        vault.create(PASSWORD).save(passport)
        assertEquals(FingerprintUnlock.Off, vault.fingerprintUnlock())
        assertTrue(vault.addFingerprint(vault.newFingerprintCipher()!!))
        vault.lock()
        assertTrue(vault.unlock((vault.fingerprintUnlock() as FingerprintUnlock.Ready).cipher))
        assertEquals(1, vault.open.items.value.size)

        // Another password has nothing to do with the fingerprint.
        assertTrue(vault.change(PASSWORD, "new password"))
        vault.lock()
        assertTrue(vault.unlock((vault.fingerprintUnlock() as FingerprintUnlock.Ready).cipher))
        vault.lock()

        app.fingerprint.addFinger()
        assertEquals(FingerprintUnlock.NewFingerprint, vault.fingerprintUnlock())
        assertTrue(vault.unlock("new password"))
        assertTrue(vault.addFingerprint(vault.newFingerprintCipher()!!))
        vault.lock()
        assertTrue("A fresh key works again", vault.unlock((vault.fingerprintUnlock() as FingerprintUnlock.Ready).cipher))

        vault.removeFingerprint()
        vault.lock()
        assertEquals(FingerprintUnlock.Off, vault.fingerprintUnlock())
        assertFalse(afterRestart().hasFingerprint.value)
    }

    @Test fun `every two weeks the fingerprint is not enough`() = runBlocking {
        vault.create(PASSWORD)
        vault.addFingerprint(vault.newFingerprintCipher()!!)
        vault.lock()
        app.now = app.now.plusDays(13)
        assertTrue(vault.unlock((vault.fingerprintUnlock() as FingerprintUnlock.Ready).cipher))
        vault.lock()
        app.now = app.now.plusDays(1)
        assertEquals("The fingerprint of yesterday does not count", FingerprintUnlock.PasswordDue, vault.fingerprintUnlock())
        assertTrue(vault.unlock(PASSWORD))
        vault.lock()
        assertTrue(vault.fingerprintUnlock() is FingerprintUnlock.Ready)
        app.now = app.now.minusYears(1)
        assertEquals("Nor does a clock that was put back", FingerprintUnlock.PasswordDue, vault.fingerprintUnlock())
    }

    @Test fun `a phone without a sensor does not offer it`() = runBlocking {
        vault.create(PASSWORD)
        vault.addFingerprint(vault.newFingerprintCipher()!!)
        app.fingerprint.isAvailable = false
        assertEquals(FingerprintUnlock.Off, vault.fingerprintUnlock())
    }

    @Test fun `a vault that could not be filled was never there`() = runBlocking {
        assertThrows(IOException::class.java) {
            runBlocking {
                vault.create(PASSWORD) { open ->
                    open.save(passport)
                    throw IOException("The backup is damaged")
                }
            }
        }
        assertEquals(VaultState.New, vault.state.value)
        assertEquals(VaultState.New, afterRestart().state.value)
        assertEquals(emptyList<Item>(), vault.create(PASSWORD).items.value)
    }

    @Test fun `what is typed is still there after locking, and after the battery was empty`() = runBlocking {
        val open = vault.create(PASSWORD)
        open.keep(passport.copy(title = "Pass"))
        open.scan(passport.id, byteArrayOf(1, 2, 3))
        open.keep(passport)
        vault.lock()
        vault.unlock(PASSWORD)
        assertNull("It is not saved", vault.open[passport.id])
        val draft = vault.open.drafts.value.getValue(passport.id)
        assertEquals("Passport", draft.title)
        assertEquals(listOf("Front"), draft.scans.map { it.name })
        assertArrayEquals(byteArrayOf(1, 2, 3), vault.open.open(draft.scans.single()).use { it.readBytes() })

        vault.open.save(draft)
        assertEquals(emptyMap<String, Item>(), vault.open.drafts.value)
        vault.lock()
        vault.unlock(PASSWORD)
        assertEquals(draft.scans, vault.open[passport.id]!!.scans)
        assertEquals(emptyMap<String, Item>(), vault.open.drafts.value)
    }

    @Test fun `scans go away with whatever they belong to`() = runBlocking {
        val open = vault.create(PASSWORD)
        open.keep(passport)
        val front = open.scan(passport.id, Random.nextBytes(3_000_000))
        val back = open.scan(passport.id, Random.nextBytes(10))
        assertEquals(listOf("Front", "Back"), open.drafts.value.getValue(passport.id).scans.map { it.name })
        assertEquals(3_000_000L, front.size)
        open.save(passport)
        assertEquals(setOf(front.id, back.id), scans)

        open.keep(open[passport.id]!!)
        open.changeScans(passport.id) { it - back }
        assertEquals("Until it is saved, the item needs both", setOf(front.id, back.id), scans)
        open.discard(passport.id)
        assertEquals(2, open[passport.id]!!.scans.size)
        open.keep(open[passport.id]!!)
        open.changeScans(passport.id) { it - back }
        open.save(open[passport.id]!!)
        assertEquals(setOf(front.id), scans)

        open.delete(passport.id)
        assertEquals(emptySet<String>(), scans)
        assertThrows(IOException::class.java) { runBlocking { open.open(front) } }
        Unit
    }

    @Test fun `a full phone loses nothing that was saved, and says what is wrong`() = runBlocking {
        val open = vault.create(PASSWORD)
        open.save(passport)
        app.fillUp()
        val long = item(ItemType.NOTE, "A long story") { copy(notes = "word ".repeat(50_000)) }
        val e = assertThrows(IOException::class.java) { runBlocking { open.save(long) } }
        assertEquals("There is no space left on this phone. Make some, and try again.", e.reason(""))
        assertEquals(listOf("Passport"), open.items.value.map { it.title })

        // Neither typing nor locking may fail because of it.
        open.keep(long)
        vault.lock()
        assertTrue(vault.unlock(PASSWORD))
        assertTrue("The key is wiped", open.key.all { it == 0.toByte() })
        assertEquals("Z1234567", vault.open.items.value.single()["number"])
        vault.open.save(long)
        assertEquals(2, vault.open.items.value.size)
    }

    @Test fun `a scan that breaks off leaves nothing behind`() = runBlocking {
        val open = vault.create(PASSWORD)
        open.keep(passport)
        val broken = object : InputStream() {
            var left = 3_000_000
            override fun read() = if (left-- > 0) 1 else throw IOException("The other app has gone away")
        }
        assertThrows(IOException::class.java) { runBlocking { open.addScan(passport.id, "image/jpeg") { broken } } }
        assertEquals(emptySet<String>(), scans)
        assertEquals(emptyList<Scan>(), open.drafts.value.getValue(passport.id).scans)
    }

    @Test fun `files that were left over are cleared away`() = runBlocking {
        vault.create(PASSWORD).save(passport)
        vault.lock()
        File(folder, "scans").mkdirs()
        File(folder, "scans/half-a-file.new").writeText("x")
        File(folder, "scans/nobody-knows-me").writeText("x")
        vault.unlock(PASSWORD)
        assertEquals(emptySet<String>(), scans)
    }

    @Test fun `nothing works any more once the vault is locked`() = runBlocking {
        val open = vault.create(PASSWORD)
        open.keep(passport)
        val scan = open.scan(passport.id, byteArrayOf(1))
        open.save(passport)
        vault.lock()
        vault.unlock(PASSWORD)
        listOf<suspend () -> Unit>({ open.everything() }, { open.save(passport) }, { open.delete(passport.id) }, { open.open(scan) }, { open.setFavourite(passport.id, true) }).forEach { late ->
            assertThrows(VaultLockedException::class.java) { runBlocking { late() } }
        }
        assertEquals(1, vault.open.items.value.size)
        assertTrue("The key is wiped", open.key.all { it == 0.toByte() })
    }

    @Test fun `favourites and titles keep the list in order`() = runBlocking {
        val open = vault.create(PASSWORD)
        listOf("élan", "Zebra", "apple").forEach { open.save(item(ItemType.NOTE, it)) }
        assertEquals(listOf("apple", "élan", "Zebra"), open.items.value.map { it.title })
        app.now = app.now.plusHours(1)
        open.setFavourite("id-of-Zebra", true)
        val zebra = open["id-of-Zebra"]!!
        assertTrue(zebra.favourite)
        assertTrue("The next backup is newer", zebra.updated > open["id-of-apple"]!!.updated)
    }
}
