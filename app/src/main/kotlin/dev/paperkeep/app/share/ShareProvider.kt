package dev.paperkeep.app.share

import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.OpenableColumns
import dev.paperkeep.app.graph
import dev.paperkeep.app.vault.PlainFiles
import java.io.FileNotFoundException
import java.nio.channels.SeekableByteChannel
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.minutes

/** What the owner has just agreed to hand to another app. That app can read it for a while, even though the vault is locked again by then. */
class Shares(private val context: Context, private val plain: PlainFiles) {
    class Share(val name: String, val mime: String, val size: Long, private val until: Long, val open: () -> SeekableByteChannel) {
        val isOver get() = SystemClock.elapsedRealtime() > until
    }

    private val shares = ConcurrentHashMap<String, Share>()

    /** An intent that lets the owner choose an app for this file. */
    fun offer(name: String, mime: String, size: Long, open: () -> SeekableByteChannel): Intent {
        shares.values.removeIf { it.isOver }
        val ticket = UUID.randomUUID().toString()
        shares[ticket] = Share(name, mime, size, SystemClock.elapsedRealtime() + VALID_FOR.inWholeMilliseconds, open)
        val uri = Uri.Builder().scheme("content").authority("${context.packageName}.share").appendPath(ticket).appendPath(name).build()
        val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        return Intent.createChooser(send, null)
    }

    operator fun get(uri: Uri): Share? = uri.pathSegments.firstOrNull()?.let(shares::get)?.takeUnless { it.isOver }

    fun open(share: Share): ParcelFileDescriptor = plain.open(share.open())

    private companion object {
        /** Mail apps only read an attachment when the mail is sent. */
        val VALID_FOR = 30.minutes
    }
}

class ShareProvider : ContentProvider() {
    private fun share(uri: Uri) = context!!.graph.shares[uri]

    override fun onCreate() = true

    override fun getType(uri: Uri): String? = share(uri)?.mime

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("This can only be read")
        val share = share(uri) ?: throw FileNotFoundException("This is not shared any more")
        return context!!.graph.shares.open(share)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val share = share(uri) ?: return null
        val columns = projection?.filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE } ?: listOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns.toTypedArray(), 1).apply { addRow(columns.map { if (it == OpenableColumns.SIZE) share.size else share.name }) }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
}
