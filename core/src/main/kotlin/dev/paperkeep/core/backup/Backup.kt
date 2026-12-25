package dev.paperkeep.core.backup

import dev.paperkeep.core.Item
import dev.paperkeep.core.Scan
import dev.paperkeep.core.vault.Argon2
import dev.paperkeep.core.vault.Argon2Settings
import dev.paperkeep.core.vault.FileCipher
import dev.paperkeep.core.vault.Password
import dev.paperkeep.core.vault.SALT_BYTES
import dev.paperkeep.core.vault.randomBytes
import dev.paperkeep.core.vault.withKey
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.SequenceInputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * docs/backup-format.md describes these files for everybody else, and tools/open_backup.py opens them without the app.
 * Whatever changes here has to change there. A file that an older app would misread needs a higher VERSION.
 */
private val MAGIC = "VAULTBAK".toByteArray()
private const val VERSION = 1
private const val INDEX = "items.json"
private const val SCANS = "scans/"

/** The encrypted part is never shorter than its own header of 40 bytes and one tag of 16. */
private const val LEAST = 56

internal val json = Json { ignoreUnknownKeys = true }

@Serializable
data class BackupContents(
    val created: Instant,
    /** Whether the password of the file is the master password, so that a restored vault can go on with the same one. */
    val masterPassword: Boolean,
    val items: List<Item>,
)

/** Why a file cannot be read, in words for the owner. */
class BackupException(val problem: Problem, cause: Throwable? = null) : IOException(problem.text, cause) {
    enum class Problem(val text: String) {
        NOT_A_BACKUP("This file is not a backup."),
        TOO_NEW("This backup was made by a newer version of the app. Update the app, and try again."),
        WRONG_PASSWORD("This password does not open the backup."),
        DAMAGED("This backup is damaged or incomplete."),
    }
}

/** What stands unencrypted at the start of the file. */
private class Header(val argon2: Argon2Settings, val salt: ByteArray) {
    fun toBytes(): ByteArray = ByteBuffer.allocate(BYTES)
        .put(MAGIC).putInt(VERSION).putInt(argon2.memory).putInt(argon2.passes).putInt(argon2.lanes).put(salt).array()

    companion object {
        private val BYTES = MAGIC.size + 4 * Int.SIZE_BYTES + SALT_BYTES

        fun read(input: InputStream): Header {
            val bytes = ByteBuffer.wrap(input.readUpTo(BYTES))
            if (bytes.remaining() < MAGIC.size || !ByteArray(MAGIC.size).also(bytes::get).contentEquals(MAGIC)) throw BackupException(BackupException.Problem.NOT_A_BACKUP)
            if (bytes.remaining() < BYTES - MAGIC.size) throw BackupException(BackupException.Problem.DAMAGED)
            if (bytes.getInt() > VERSION) throw BackupException(BackupException.Problem.TOO_NEW)
            val settings = try {
                Argon2Settings(memory = bytes.getInt(), passes = bytes.getInt(), lanes = bytes.getInt())
            } catch (e: IllegalArgumentException) {
                throw BackupException(BackupException.Problem.DAMAGED, e)
            }
            return Header(settings, ByteArray(SALT_BYTES).also(bytes::get))
        }
    }
}

/** Writes the whole vault into one encrypted file. [open] gives what is in a scan. */
fun writeBackup(output: OutputStream, contents: BackupContents, password: Password, settings: Argon2Settings, argon2: Argon2, open: (Scan) -> InputStream) {
    val header = Header(settings, randomBytes(SALT_BYTES))
    val start = header.toBytes()
    output.write(start)
    argon2.withKey(password, header.salt, settings) { key ->
        // The key belongs to the header as well, so nobody can change that without being noticed.
        ZipOutputStream(FileCipher(key, start).encrypting(output)).use { zip ->
            fun add(name: String, level: Int, write: () -> Unit) {
                zip.setLevel(level)
                zip.putNextEntry(ZipEntry(name).apply { time = contents.created.toEpochMilliseconds() })
                write()
                zip.closeEntry()
            }
            // It comes first, because it says what to expect.
            add(INDEX, Deflater.BEST_COMPRESSION) { zip.write(json.encodeToString(contents).toByteArray()) }
            contents.items.flatMap { it.scans }.forEach { scan ->
                add(SCANS + scan.id, Deflater.NO_COMPRESSION) { open(scan).use { it.copyTo(zip) } }
            }
        }
    }
}

/**
 * Reads a backup to its very end, and says what is in it. [onScan] gets the scans one after the other. Only trust what it
 * was given once this has returned: what is wrong with a file may show last.
 */
fun readBackup(input: InputStream, password: Password, argon2: Argon2, onScan: (Scan, InputStream) -> Unit): BackupContents {
    val header = Header.read(input)
    val stream = SequenceInputStream(ByteArrayInputStream(input.readUpTo(LEAST).also { if (it.size < LEAST) throw BackupException(BackupException.Problem.DAMAGED) }), input)
    return argon2.withKey(password, header.salt, header.argon2) { key ->
        val plain = FileCipher(key, header.toBytes()).decrypting(stream).buffered()
        plain.mark(1)
        try {
            plain.read()
        } catch (e: IOException) {
            // The first megabyte tells whether the key is the right one.
            throw if (e.cause is GeneralSecurityException) BackupException(BackupException.Problem.WRONG_PASSWORD, e) else e
        }
        plain.reset()
        try {
            readContents(plain, onScan)
        } catch (e: IOException) {
            throw if (e.cause is GeneralSecurityException) BackupException(BackupException.Problem.DAMAGED, e) else e
        } catch (e: IllegalArgumentException) {
            throw BackupException(BackupException.Problem.DAMAGED, e)
        }
    }
}

private fun readContents(plain: InputStream, onScan: (Scan, InputStream) -> Unit): BackupContents {
    val zip = ZipInputStream(plain)
    if (zip.nextEntry?.name != INDEX) throw BackupException(BackupException.Problem.DAMAGED)
    val contents = json.decodeFromString<BackupContents>(zip.readBytes().decodeToString())
    val missing = contents.items.flatMap { it.scans }.associateByTo(mutableMapOf()) { SCANS + it.id }
    while (true) {
        val entry = zip.nextEntry ?: break
        // Only names that were announced count, so nothing in the file decides where something is written.
        val scan = missing.remove(entry.name) ?: continue
        onScan(scan, zip)
    }
    // The last megabyte tells whether the file is complete.
    while (plain.skip(Long.MAX_VALUE) > 0 || plain.read() >= 0) continue
    if (missing.isNotEmpty()) throw BackupException(BackupException.Problem.DAMAGED)
    return contents
}

/** Fewer bytes than [count] only at the end of the file. */
private fun InputStream.readUpTo(count: Int): ByteArray {
    val bytes = ByteArray(count)
    var length = 0
    while (length < count) {
        val read = read(bytes, length, count - length)
        if (read < 0) break
        length += read
    }
    return bytes.copyOf(length)
}
