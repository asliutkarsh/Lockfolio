package dev.lockfolio.core.backup

import dev.lockfolio.core.Field
import dev.lockfolio.core.FieldType
import dev.lockfolio.core.Item
import dev.lockfolio.core.ItemType
import dev.lockfolio.core.Scan
import dev.lockfolio.core.backup.BackupException.Problem
import dev.lockfolio.core.item
import dev.lockfolio.core.javaArgon2
import dev.lockfolio.core.vault.Argon2Settings
import dev.lockfolio.core.vault.Password
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlin.random.Random
import kotlin.time.Instant
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupTest {
    private val files = mapOf(
        "11111111-front" to Random(1).nextBytes(1_600_000),
        "22222222-policy" to "%PDF-1.7 not really".toByteArray(),
        "33333333-empty" to ByteArray(0),
    )

    private fun scan(id: String, name: String, mime: String) = Scan(id, name, mime, files.getValue(id).size.toLong())

    /** One of everything, so that nothing can get lost on the way without a test noticing. */
    private val contents = BackupContents(
        created = Instant.parse("2026-12-25T06:30:00Z"),
        masterPassword = true,
        items = listOf(
            item(ItemType.IDENTITY, "Passport", "kind" to "Passport", "number" to "Z1234567", "expiry" to "2027-03-14") {
                copy(person = "Asha", tags = listOf("travel"), favourite = true, scans = listOf(scan("11111111-front", "Front", "image/jpeg")), remindDays = listOf(90, 14))
            },
            item(ItemType.INSURANCE, "Health", "insurer" to "Zürich ₹ 保険") { copy(notes = "Line one\nLine two", scans = listOf(scan("22222222-policy", "Policy", Scan.PDF), scan("33333333-empty", "Page 2", "image/png"))) },
            item(ItemType.CUSTOM, "Locker") { copy(fields = listOf(Field(label = "Combination", value = "12-34-56", secret = true), Field(label = "Paid until", type = FieldType.DATE, value = "2027-01-01", due = true)), remindDays = emptyList()) },
        ),
    )

    private fun write(contents: BackupContents = this.contents, open: (Scan) -> InputStream = { files.getValue(it.id).inputStream() }): ByteArray =
        ByteArrayOutputStream().also { writeBackup(it, contents, Password("correct horse"), Argon2Settings.LOWEST, javaArgon2, open) }.toByteArray()

    private fun read(file: ByteArray, password: String = "correct horse"): Pair<BackupContents, Map<String, ByteArray>> {
        val scans = mutableMapOf<String, ByteArray>()
        return readBackup(ByteArrayInputStream(file), Password(password), javaArgon2) { scan, stream -> scans[scan.id] = stream.readBytes() } to scans
    }

    private fun problem(file: ByteArray, password: String = "correct horse") = assertThrows(BackupException::class.java) { read(file, password) }.problem

    @Test fun `everything comes back out of a backup`() {
        val file = write()
        // The script for opening backups without the app has to get along with this one, see tools/test_open_backup.py.
        File("build/backup-now.vault").writeBytes(file)
        val (restored, scans) = read(file)
        assertEquals(contents, restored)
        assertEquals(files.keys, scans.keys)
        files.forEach { (id, bytes) -> assertArrayEquals(id, bytes, scans[id]) }
    }

    @Test fun `an empty vault has a backup as well`() {
        val empty = contents.copy(items = emptyList())
        assertEquals(empty, read(write(empty)).first)
    }

    @Test fun `nothing can be read without the password`() {
        val file = write()
        assertEquals(Problem.WRONG_PASSWORD, problem(file, "correct horsf"))
        val text = file.toString(Charsets.ISO_8859_1)
        listOf("Passport", "Z1234567", "items.json", "Asha", "%PDF").forEach { assertFalse(it, it in text) }
    }

    @Test fun `two backups of the same vault look different`() = assertFalse(write().contentEquals(write()))

    @Test fun `any change to the file is found`() {
        val file = write()
        fun changed(i: Int) = file.copyOf().also { it[i] = (it[i] + 1).toByte() }
        assertEquals("The name of the format", Problem.NOT_A_BACKUP, problem(changed(3)))
        assertEquals("The version", Problem.TOO_NEW, problem(changed(11)))
        assertEquals("The number of passes", Problem.WRONG_PASSWORD, problem(changed(19)))
        assertEquals("The salt", Problem.WRONG_PASSWORD, problem(changed(30)))
        assertEquals("The first megabyte", Problem.WRONG_PASSWORD, problem(changed(5000)))
        assertEquals("Further on", Problem.DAMAGED, problem(changed(1_300_000)))
        assertEquals("The last byte", Problem.DAMAGED, problem(changed(file.lastIndex)))
    }

    @Test fun `a file that was cut short is found, wherever that happened`() {
        val file = write()
        assertEquals(Problem.NOT_A_BACKUP, problem(ByteArray(0)))
        assertEquals(Problem.NOT_A_BACKUP, problem(file.copyOf(6)))
        listOf(20, 40, 60, 95, 1_048_700, 1_500_000, file.size - 1).forEach { assertEquals("$it bytes", Problem.DAMAGED, problem(file.copyOf(it))) }
        assertEquals("Within the first megabyte it cannot be told from a wrong password", Problem.WRONG_PASSWORD, problem(file.copyOf(500_000)))
    }

    @Test fun `something else is not mistaken for a backup`() = assertEquals(Problem.NOT_A_BACKUP, problem("PK and so on, a zip perhaps".toByteArray()))

    @Test fun `settings that no phone can handle are refused before they are tried`() {
        val file = write().also { it[12] = 0x7f }
        assertEquals(Problem.DAMAGED, problem(file))
    }

    @Test fun `a scan that cannot be read makes no half backup`() {
        assertThrows(IOException::class.java) { write { throw IOException("Gone") } }
    }

    /** This file was written once, by the first version of the format, and stays as it is. Every later version of the app has to open it. */
    @Test fun `a backup from the first version still opens`() {
        val fixture = File("src/test/resources/backup-v1.vault")
        val (restored, scans) = read(fixture.readBytes())
        assertEquals(listOf("Passport", "Everyday card", "Car", "Fridge", "Locker"), restored.items.map(Item::title))
        assertEquals("Z1234567", restored.items.first()["number"])
        assertEquals(restored.items.flatMap { it.scans }.associate { it.id to it.size }, scans.mapValues { it.value.size.toLong() })
    }

    @Test fun `the plain export has a folder for each item, with names that every computer takes`() {
        val twice = contents.items + contents.items.first().copy(id = "other", title = "passport", scans = emptyList()) + item(ItemType.NOTE, "a/b: c?") + item(ItemType.NOTE, "..")
        val zip = ByteArrayOutputStream().also { writePlainExport(it, twice) { scan -> files.getValue(scan.id).inputStream() } }.toByteArray()
        val entries = ZipInputStream(ByteArrayInputStream(zip)).use { input -> generateSequence { input.nextEntry }.map { it.name to input.readBytes() }.toMap() }
        assertEquals(
            listOf(
                "Identity documents/Passport/Passport.txt", "Identity documents/Passport/Front.jpg",
                "Insurance policies/Health/Health.txt", "Insurance policies/Health/Policy.pdf", "Insurance policies/Health/Page 2.png",
                "Everything else/Locker/Locker.txt", "Identity documents/passport (2)/passport.txt",
                "Secure notes/a b c/a b c.txt", "Secure notes/Untitled/Untitled.txt",
            ),
            entries.keys.toList(),
        )
        assertArrayEquals(files["11111111-front"], entries["Identity documents/Passport/Front.jpg"])
        assert("Combination: 12-34-56" in entries.getValue("Everything else/Locker/Locker.txt").decodeToString())
    }
}
