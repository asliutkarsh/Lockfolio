package dev.lockfolio.app.capture

import android.content.Context
import android.webkit.MimeTypeMap
import androidx.core.net.toUri
import dev.lockfolio.app.vault.OpenVault
import dev.lockfolio.app.vault.Pages
import dev.lockfolio.core.Scan
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** A file that is about to go into the vault. One that is [temporary][isTemporary] only exists for that, and is deleted afterwards. */
@Serializable
data class Import(val uri: String, val isTemporary: Boolean = false) {
    /** Fails with an IOException that says what is wrong with the file. */
    suspend fun into(vault: OpenVault, draftId: String, context: Context) = withContext(Dispatchers.IO) {
        val mime = type(context)
        val isReadable = if (mime == Scan.PDF) open(context).use { it.startsWith("%PDF") } else Pages.isPicture { open(context) }
        if (!isReadable) throw IOException("This is neither a picture nor a PDF")
        vault.addScan(draftId, mime) { open(context) }
        if (isTemporary) uri.toUri().path?.let { File(it).delete() }
    }

    private fun type(context: Context): String {
        val uri = uri.toUri()
        return context.contentResolver.getType(uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(uri.lastPathSegment.orEmpty().substringAfterLast('.', "").lowercase())
            ?: "image/jpeg"
    }

    private fun open(context: Context): InputStream = try {
        context.contentResolver.openInputStream(uri.toUri()) ?: throw IOException("This file cannot be opened")
    } catch (e: RuntimeException) {
        // The file belongs to another app, and that can go wrong there in any way.
        throw IOException("This file cannot be opened", e)
    }

    /** Some PDFs have a few other bytes first, and readers put up with that. */
    private fun InputStream.startsWith(text: String): Boolean {
        val start = ByteArray(1024)
        val length = read(start)
        return length > 0 && text in String(start, 0, length, Charsets.ISO_8859_1)
    }
}
