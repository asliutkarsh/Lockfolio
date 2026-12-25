package dev.lockfolio.app.vault

import android.database.SQLException
import androidx.room.withTransaction
import dev.lockfolio.core.Item
import dev.lockfolio.core.Scan
import dev.lockfolio.core.backup.BackupContents
import dev.lockfolio.core.nextScanName
import dev.lockfolio.core.vault.randomBytes
import java.io.IOException
import java.io.InputStream
import java.nio.channels.SeekableByteChannel
import java.text.Collator
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Whatever was still going on when the vault was locked just ends. */
class VaultLockedException : CancellationException("The vault is locked")

/** What came of a backup that was taken over. [same] is how many items were here already, and just as new. */
data class Restored(val added: Int, val updated: Int, val same: Int)

/** The vault while it is open. Nothing keeps a reference to this, or to anything in it, once it is locked. */
class OpenVault private constructor(
    internal val key: ByteArray,
    private val databaseKey: ByteArray,
    private val database: VaultDatabase,
    private val files: ScanFiles,
    items: List<Item>,
    drafts: List<Item>,
    private val now: () -> Instant,
    private val onItems: (List<Item>) -> Unit,
) {
    private val dao = database.dao()
    private val turns = Mutex()
    private var isClosed = false
    private val job = SupervisorJob()

    private val mutableItems = MutableStateFlow(items.byTitle())
    val items = mutableItems.asStateFlow()

    /** Items that are being filled in, by their ids. */
    private val mutableDrafts = MutableStateFlow(drafts.associateBy { it.id })
    val drafts = mutableDrafts.asStateFlow()
    private var storedDrafts = mutableDrafts.value

    init {
        CoroutineScope(job + Dispatchers.IO).launch {
            mutableDrafts.collect {
                try {
                    inTurn { storeDrafts() }
                } catch (_: IOException) {
                    // The next change tries again. If it cannot be stored then either, saving says so.
                }
                delay(300.milliseconds)
            }
        }
    }

    operator fun get(id: String): Item? = items.value.find { it.id == id }

    /** All items, for taking them out of the vault. That must not work any more once it is locked, while [items] only shows what was there last. */
    suspend fun everything(): List<Item> = inTurn { mutableItems.value }

    /**
     * Keeps what is typed as it is typed, so that neither locking nor an empty battery loses it. The scans of a draft
     * only change with the functions for that.
     */
    fun keep(draft: Item) = mutableDrafts.update { it + (draft.id to draft.copy(scans = it[draft.id]?.scans ?: draft.scans)) }

    /** Encrypts a file, and adds it to a draft. */
    suspend fun addScan(draftId: String, mime: String, open: () -> InputStream) {
        val id = UUID.randomUUID().toString()
        val scanKey = randomBytes()
        // This can take a while, so it does not keep the vault from being locked.
        val size = withContext(Dispatchers.IO) { open().use { files.write(id, scanKey, it) } }
        inTurn {
            files.arrived(listOf(id))
            val draft = mutableDrafts.value[draftId] ?: return@inTurn sweep()
            write { putScans(listOf(ScanRow(id, scanKey))) }
            changeScans(draftId) { it + Scan(id, draft.nextScanName(), mime, size) }
            storeDrafts()
        }
    }

    fun changeScans(draftId: String, change: (List<Scan>) -> List<Scan>) = mutableDrafts.update { drafts ->
        drafts[draftId]?.let { drafts + (draftId to it.copy(scans = change(it.scans))) } ?: drafts
    }

    /** Saves a draft as the item. */
    suspend fun save(draft: Item) = inTurn {
        val item = draft.copy(scans = mutableDrafts.value[draft.id]?.scans ?: draft.scans, updated = now())
        write {
            put(listOf(item.toRow()))
            deleteDraft(item.id)
        }
        forget(item.id)
        show(mutableItems.value.filter { it.id != item.id } + item)
        sweep()
    }

    suspend fun discard(draftId: String) = inTurn {
        write { deleteDraft(draftId) }
        forget(draftId)
        sweep()
    }

    suspend fun setFavourite(id: String, isFavourite: Boolean) = inTurn {
        val item = get(id)?.copy(favourite = isFavourite, updated = now()) ?: return@inTurn
        write { put(listOf(item.toRow())) }
        show(mutableItems.value.filter { it.id != id } + item)
    }

    suspend fun delete(id: String) = inTurn {
        write {
            deleteItem(id)
            deleteDraft(id)
        }
        forget(id)
        show(mutableItems.value.filter { it.id != id })
        sweep()
    }

    /** What is in a scan, decrypted while it is read. */
    suspend fun open(scan: Scan): InputStream = files.open(scan.id, scanKey(scan))

    suspend fun channel(scan: Scan): SeekableByteChannel = files.channel(scan.id, scanKey(scan))

    /** For handing one scan to another app, which may still read it when the vault is locked. */
    suspend fun opener(scan: Scan): () -> SeekableByteChannel {
        val key = scanKey(scan)
        return { files.channel(scan.id, key) }
    }

    private suspend fun scanKey(scan: Scan): ByteArray = inTurn { dao.scanKey(scan.id) ?: throw IOException("This scan is not in the vault any more") }

    /**
     * Takes over what is in a backup, with new keys for the scans. When an item is on both sides, the one that was changed
     * later stays. If the backup turns out to be damaged, nothing changes.
     */
    suspend fun restore(read: (onScan: (Scan, InputStream) -> Unit) -> BackupContents): Restored {
        val here = inTurn { dao.scans().toSet() }
        val keys = mutableMapOf<String, ByteArray>()
        try {
            val contents = withContext(Dispatchers.IO) {
                read { scan, input ->
                    if (scan.id !in here) keys[scan.id] = randomBytes().also { files.write(scan.id, it, input) }
                }
            }
            return inTurn {
                val mine = mutableItems.value.associateBy { it.id }
                val (known, added) = contents.items.partition { it.id in mine }
                val updated = known.filter { it.updated > mine.getValue(it.id).updated }
                val taken = (added + updated).associateBy { it.id }
                write {
                    putScans(keys.map { (id, key) -> ScanRow(id, key) })
                    put(taken.values.map { it.toRow() })
                }
                show((mine + taken).values.toList())
                Restored(added.size, updated.size, known.size - updated.size)
            }
        } finally {
            files.arrived(keys.keys)
            inTurn { sweep() }
        }
    }

    /** Ends everything that is going on, and wipes the keys. */
    suspend fun close() {
        job.cancel()
        try {
            inTurn {
                try {
                    storeDrafts()
                } finally {
                    isClosed = true
                    database.close()
                }
            }
        } catch (_: IOException) {
            // The phone is full. What was typed last is lost, but the vault has to be locked in any case.
        } finally {
            key.fill(0)
            databaseKey.fill(0)
        }
    }

    /**
     * Whatever needs the database happens one after the other, and not at all once it is closed. It is finished even when
     * nobody waits for it any more.
     */
    private suspend fun <T> inTurn(block: suspend () -> T): T = withContext(NonCancellable + Dispatchers.IO) {
        turns.withLock {
            if (isClosed) throw VaultLockedException()
            try {
                block()
            } catch (e: SQLException) {
                throw IOException("The vault could not be read or written. Restart the phone, and try again.", e)
            }
        }
    }

    /** All of it or nothing. */
    private suspend fun write(change: suspend VaultDao.() -> Unit) {
        var reason: SQLException? = null
        try {
            database.withTransaction {
                try {
                    dao.change()
                } catch (e: SQLException) {
                    reason = e
                    throw e
                }
            }
        } catch (e: SQLException) {
            // On a full phone SQLite has undone everything by itself. Then ending the transaction fails as well, and that says nothing of why.
            throw reason ?: e
        }
    }

    private fun show(items: List<Item>) {
        mutableItems.value = items.byTitle()
        onItems(items)
    }

    private fun forget(draftId: String) {
        mutableDrafts.update { it - draftId }
        storedDrafts -= draftId
    }

    private suspend fun storeDrafts() {
        val drafts = mutableDrafts.value
        val changed = drafts.values.filter { storedDrafts[it.id] != it }
        if (changed.isNotEmpty()) write { changed.forEach { putDraft(DraftRow(it.id, json.encodeToString(it))) } }
        storedDrafts = drafts
    }

    /** Deletes the scans that nothing refers to any more. The key goes first, so there is never one without its file. */
    private suspend fun sweep() {
        val used = (mutableItems.value + mutableDrafts.value.values).flatMap { it.scans }.map { it.id }.toSet()
        val unused = dao.scans() - used
        if (unused.isNotEmpty()) write { unused.forEach { deleteScan(it) } }
        files.keepOnly(used)
    }

    companion object {
        /** Fails when the key is not the one of this database. */
        suspend fun open(key: ByteArray, databaseKey: ByteArray, database: VaultDatabase, files: ScanFiles, now: () -> Instant, onItems: (List<Item>) -> Unit): OpenVault {
            val items = database.dao().items().map { json.decodeFromString<Item>(it.json) }
            val drafts = database.dao().drafts().map { json.decodeFromString<Item>(it.json) }
            return OpenVault(key, databaseKey, database, files, items, drafts, now, onItems).apply {
                // Something may have been left over when the app was cut off.
                inTurn { sweep() }
            }
        }

        private fun Item.toRow() = ItemRow(id, json.encodeToString(this))

        private fun List<Item>.byTitle(): List<Item> = sortedWith(compareBy(Collator.getInstance()) { it.title })
    }
}
