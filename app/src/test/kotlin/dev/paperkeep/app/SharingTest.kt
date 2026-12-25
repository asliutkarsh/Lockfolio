package dev.paperkeep.app

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import android.provider.OpenableColumns
import dev.paperkeep.app.capture.Arriving
import dev.paperkeep.app.capture.ArrivingState
import dev.paperkeep.app.capture.Capture
import dev.paperkeep.app.capture.Import
import dev.paperkeep.core.ItemType
import dev.paperkeep.core.Scan
import dev.paperkeep.core.item
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.time.Duration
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

/** What comes into the vault from other apps, and what goes out to them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SharingTest {
    private val app = TestApp.instance
    private val graph = app.graph
    private val clipboard = app.getSystemService(ClipboardManager::class.java)
    private val clip get() = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
    private val licence = item(ItemType.IDENTITY, "Licence", "number" to "DL-42")

    private fun pass(time: Duration) = shadowOf(Looper.getMainLooper()).idleFor(time)

    @Test fun `what is copied is gone after half a minute`() {
        graph.clipboard.copy("Z1234567")
        assertEquals("Z1234567", clip)
        assertTrue(clipboard.primaryClipDescription!!.extras.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE))
        pass(Duration.ofSeconds(20))
        graph.clipboard.copy("DL-42")
        pass(Duration.ofSeconds(20))
        assertEquals("The time starts again with every copy", "DL-42", clip)
        pass(Duration.ofSeconds(11))
        assertEquals("", clip)
    }

    @Test fun `what somebody else has copied since then stays`() {
        graph.clipboard.copy("Z1234567")
        clipboard.setPrimaryClip(ClipData.newPlainText("mail", "Dear Asha"))
        pass(Duration.ofSeconds(40))
        assertEquals("Dear Asha", clip)
    }

    @Test fun `an app that gets a scan can read its name, and only for a while`() = runBlocking {
        val open = graph.vault.create(PASSWORD)
        open.keep(licence)
        open.addScan(licence.id, "image/jpeg") { byteArrayOf(1, 2, 3).inputStream() }
        open.save(licence)
        val item = open[licence.id]!!
        val chooser = graph.sharing.scan(open, item, item.scans.single())
        val uri = stream(chooser)
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
        assertEquals("image/jpeg", app.contentResolver.getType(uri))
        app.contentResolver.query(uri, null, null, null, null)!!.use {
            it.moveToFirst()
            assertEquals("Licence - Front.jpg", it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)))
            assertEquals(3, it.getLong(it.getColumnIndexOrThrow(OpenableColumns.SIZE)))
        }
        // The owner is in the other app by now, so the vault is locked.
        graph.vault.lock()
        assertArrayEquals(byteArrayOf(1, 2, 3), graph.shares[uri]!!.open().use { channel -> java.nio.channels.Channels.newInputStream(channel).readBytes() })

        assertThrows(FileNotFoundException::class.java) { app.contentResolver.openFileDescriptor(uri, "w") }
        assertNull("A guess leads nowhere", graph.shares[uri.buildUpon().path("0/Licence.jpg").build()])
        pass(Duration.ofMinutes(31))
        assertNull(app.contentResolver.getType(uri))
        assertThrows(FileNotFoundException::class.java) { app.contentResolver.openFileDescriptor(uri, "r") }
        Unit
    }

    @Suppress("DEPRECATION")
    private fun stream(chooser: Intent): Uri = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!.getParcelableExtra(Intent.EXTRA_STREAM)!!

    private fun jpeg() = ByteArrayOutputStream().also { output ->
        Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }.compress(Bitmap.CompressFormat.JPEG, 90, output)
    }.toByteArray()

    private fun file(name: String, bytes: ByteArray) = File(app.cacheDir, name).apply { writeBytes(bytes) }

    @Test fun `pictures and PDFs come in, and what the scanner has left behind goes away`() = runBlocking {
        val open = graph.vault.create(PASSWORD)
        open.keep(licence)
        val photo = file("photo.jpg", jpeg())
        val scanned = file("scan.pdf", "%PDF-1.7 and so on".toByteArray())
        Import(Uri.fromFile(photo).toString()).into(open, licence.id, app)
        Import(Uri.fromFile(scanned).toString(), isTemporary = true).into(open, licence.id, app)
        val scans = open.drafts.value.getValue(licence.id).scans
        assertEquals(listOf("image/jpeg", Scan.PDF), scans.map { it.mime })
        assertEquals(listOf("Front", "Back"), scans.map { it.name })
        assertArrayEquals(photo.readBytes(), open.open(scans[0]).use { it.readBytes() })
        assertTrue("The owner's own photo is not for the app to delete", photo.exists())
        assertFalse(scanned.exists())
    }

    @Test fun `a scan that waits for one item is not cleared away by another`() = runBlocking {
        val open = graph.vault.create(PASSWORD)
        open.keep(licence)
        val scanned = File(app.cacheDir, "mlkit_docscan_ui_client/1.jpg").apply { parentFile!!.mkdirs() }.apply { writeBytes(jpeg()) }
        val capture = Capture(app, ArrivingState(Arriving(licence.id, listOf(Import(Uri.fromFile(scanned).toString(), isTemporary = true)))))
        assertNull(capture.takeIn(open, "another item"))
        assertTrue(scanned.exists())
        assertNull(capture.takeIn(open, licence.id))
        assertEquals(listOf("Front"), open.drafts.value.getValue(licence.id).scans.map { it.name })
        assertFalse(scanned.exists())
    }

    @Test fun `something else than a picture is not taken for one`() = runBlocking {
        val open = graph.vault.create(PASSWORD)
        open.keep(licence)
        listOf("letter.docx", "photo.jpg", "paper.pdf", "empty.png").forEach { name ->
            val uri = Uri.fromFile(file(name, if (name.startsWith("empty")) ByteArray(0) else "not at all".toByteArray()))
            val e = assertThrows(name, IOException::class.java) { runBlocking { Import(uri.toString()).into(open, licence.id, app) } }
            assertEquals("This is neither a picture nor a PDF", e.message)
        }
        assertThrows(IOException::class.java) { runBlocking { Import("file:///no/such/file.jpg").into(open, licence.id, app) } }
        assertEquals(emptyList<Scan>(), open.drafts.value.getValue(licence.id).scans)
    }
}
