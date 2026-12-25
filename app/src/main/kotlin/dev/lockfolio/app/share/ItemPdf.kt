package dev.lockfolio.app.share

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfDocument.PageInfo
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.withTranslation
import dev.lockfolio.app.vault.Pages
import dev.lockfolio.core.Item
import dev.lockfolio.core.dues
import dev.lockfolio.core.text
import java.io.OutputStream

/** An item as a PDF that any app can open: first what was typed in, then a page for each page of the scans. */
class ItemPdf(private val pages: Pages) {
    private class Line(val label: String?, val text: String, val paint: TextPaint, val space: Float)

    /** Without [withSecrets], the hidden fields are left out. */
    suspend fun write(output: OutputStream, item: Item, withSecrets: Boolean) {
        val document = PdfDocument()
        try {
            writeText(document, item, withSecrets)
            item.scans.forEach { scan ->
                repeat(pages.count(scan)) { page -> writePicture(document, pages.picture(scan, page, PIXELS)) }
            }
            document.writeTo(output)
        } finally {
            document.close()
        }
    }

    private fun writeText(document: PdfDocument, item: Item, withSecrets: Boolean) {
        val fields = item.fields.filter { withSecrets || !it.secret }
        val lines = buildList {
            add(Line(null, item.title, TITLE, 2f))
            add(Line(null, listOf(item.type.title, item.person).filter { it.isNotBlank() }.joinToString(" · "), SMALL, 20f))
            fields.forEach { add(Line(it.label, it.text, TEXT, 10f)) }
            item.dues.filter { due -> item.fields.none { it.label == due.label } }.forEach { add(Line(it.label, it.date.text, TEXT, 10f)) }
            if (item.notes.isNotBlank()) add(Line("Notes", item.notes.trim(), TEXT, 10f))
        }
        var page: PdfDocument.Page? = null
        var y = 0f
        fun draw(text: String, paint: TextPaint, space: Float) {
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, (WIDTH - 2 * MARGIN).toInt()).build()
            // A long note is cut into lines, so that it can go over several pages.
            for (line in 0 until layout.lineCount) {
                val top = layout.getLineTop(line)
                val height = layout.getLineBottom(line) - top
                if (page == null || y + height > HEIGHT - MARGIN) {
                    page?.let(document::finishPage)
                    page = document.startPage(PageInfo.Builder(WIDTH.toInt(), HEIGHT.toInt(), document.pages.size + 1).create())
                    y = MARGIN
                }
                page!!.canvas.withTranslation(MARGIN, y - top) {
                    clipRect(0f, top.toFloat(), WIDTH, (top + height).toFloat())
                    layout.draw(this)
                }
                y += height
            }
            y += space
        }
        lines.forEach { line ->
            line.label?.let { draw(it, SMALL, 0f) }
            draw(line.text, line.paint, line.space)
        }
        page?.let(document::finishPage)
    }

    private fun writePicture(document: PdfDocument, picture: Bitmap) {
        val isWide = picture.width > picture.height
        val width = if (isWide) HEIGHT else WIDTH
        val height = if (isWide) WIDTH else HEIGHT
        val page = document.startPage(PageInfo.Builder(width.toInt(), height.toInt(), document.pages.size + 1).create())
        val scale = minOf((width - 2 * EDGE) / picture.width, (height - 2 * EDGE) / picture.height)
        val left = (width - picture.width * scale) / 2
        val top = (height - picture.height * scale) / 2
        page.canvas.drawBitmap(picture, null, RectF(left, top, left + picture.width * scale, top + picture.height * scale), Paint(Paint.FILTER_BITMAP_FLAG))
        document.finishPage(page)
    }

    private companion object {
        /** A4, in the points that PDFs are measured in. */
        const val WIDTH = 595f
        const val HEIGHT = 842f
        const val MARGIN = 56f
        const val EDGE = 28f

        /** Enough to read small print, without making the file too large to send. */
        const val PIXELS = 1600

        fun paint(size: Float, color: Int, face: Typeface = Typeface.DEFAULT) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = face
        }

        val TITLE = paint(22f, Color.BLACK, Typeface.DEFAULT_BOLD)
        val TEXT = paint(12f, Color.BLACK)
        val SMALL = paint(10f, Color.DKGRAY)
    }
}
