package dev.paperkeep.app.backup

import android.content.Context
import android.net.Uri
import dev.paperkeep.app.vault.OpenVault
import dev.paperkeep.app.vault.Restored
import dev.paperkeep.app.vault.SettingsStore
import dev.paperkeep.app.vault.Vault
import dev.paperkeep.core.Item
import dev.paperkeep.core.Scan
import dev.paperkeep.core.backup.BackupContents
import dev.paperkeep.core.backup.readBackup
import dev.paperkeep.core.backup.writeBackup
import dev.paperkeep.core.backup.writePlainExport
import dev.paperkeep.core.vault.Argon2
import dev.paperkeep.core.vault.Password
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/** Writes backups to where the owner wants them, and reads them again. Everything fails with an IOException that can be shown. */
class Backups(private val context: Context, private val vault: Vault, private val settings: SettingsStore, private val argon2: Argon2, private val now: () -> Instant) {

    /** Writes everything into one file, and then reads that to its end. It only counts as a backup when it could be restored. */
    suspend fun write(open: OpenVault, file: Uri, password: Password, isMasterPassword: Boolean): BackupContents = writing(file) {
        val contents = BackupContents(now(), isMasterPassword, open.everything())
        val scans = open.reader()
        output(file).use { writeBackup(it, contents, password, vault.argon2Settings(), argon2, scans) }
        if (read(file, password) != contents) throw IOException("The backup does not have everything in it. Try another place for it.")
        settings.change { copy(lastBackup = contents.created) }
        contents
    }

    /** Reads a backup to its end without keeping anything, to see whether it is complete and what is in it. */
    suspend fun check(file: Uri, password: Password): BackupContents = withContext(Dispatchers.IO) { read(file, password) }

    suspend fun restore(open: OpenVault, file: Uri, password: Password): Restored =
        open.restore { onScan -> input(file).use { readBackup(it, password, argon2, onScan) } }

    /** Everything as ordinary files in a ZIP, without any encryption. */
    suspend fun export(open: OpenVault, file: Uri): List<Item> = writing(file) {
        val items = open.everything()
        val scans = open.reader()
        output(file).use { writePlainExport(it, items, scans) }
        items
    }

    private fun read(file: Uri, password: Password): BackupContents = input(file).use { input ->
        readBackup(input, password, argon2) { scan, plain ->
            if (plain.count() != scan.size) throw IOException("A scan in the backup is not complete. Try another place for it.")
        }
    }

    private suspend fun <T> writing(file: Uri, block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: Throwable) {
            // Half a backup would only look like one.
            deleteFile(context, file)
            throw e
        }
    }

    private fun input(file: Uri): InputStream = reaching { context.contentResolver.openInputStream(file) }.buffered()

    /** "wt", because "w" leaves the end of a longer file that was there before. */
    private fun output(file: Uri): OutputStream = reaching { context.contentResolver.openOutputStream(file, "wt") }.buffered()

    private fun <T : Any> reaching(open: () -> T?): T = try {
        open() ?: throw IOException("This file cannot be opened")
    } catch (e: RuntimeException) {
        // The place for it belongs to another app, and that can go wrong there in any way.
        throw IOException("This file cannot be opened", e)
    }
}

/** For code that knows nothing of coroutines, on a thread that may wait. It ends with the next scan when the owner does not want to go on. */
private suspend fun OpenVault.reader(): (Scan) -> InputStream {
    val work = currentCoroutineContext()
    return { scan ->
        work.ensureActive()
        runBlocking { open(scan) }
    }
}

private fun InputStream.count(): Long {
    val part = ByteArray(1 shl 16)
    return generateSequence { read(part).takeIf { it >= 0 } }.sumOf { it.toLong() }
}
