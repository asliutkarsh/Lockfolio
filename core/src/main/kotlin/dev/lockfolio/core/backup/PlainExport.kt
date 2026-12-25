package dev.lockfolio.core.backup

import dev.lockfolio.core.Item
import dev.lockfolio.core.Scan
import dev.lockfolio.core.toText
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * The way out of the app: a zip with a folder for each item, a text in it, and the scans as they were. Nothing of it is
 * encrypted.
 */
fun writePlainExport(output: OutputStream, items: List<Item>, open: (Scan) -> InputStream) {
    ZipOutputStream(output).use { zip ->
        val names = Names()
        items.forEach { item ->
            val folder = names.unique("${item.type.plural}/", item.title, "/")
            zip.putNextEntry(ZipEntry(names.unique(folder, item.title, ".txt")))
            zip.write(item.toText().toByteArray())
            zip.closeEntry()
            item.scans.forEach { scan ->
                zip.putNextEntry(ZipEntry(names.unique(folder, scan.name, ".${scan.extension}")))
                open(scan).use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }
}

val Scan.extension: String
    get() = when (mime) {
        Scan.PDF -> "pdf"
        "image/jpeg" -> "jpg"
        else -> mime.substringAfter('/', "").filter { it.isLetterOrDigit() }.ifEmpty { "bin" }
    }

val Scan.fileName: String get() = "${fileName(name)}.$extension"

/** A name that Windows, macOS and Android all take. */
fun fileName(text: String): String = text.map { if (it in "\\/:*?\"<>|" || it.isISOControl()) ' ' else it }.joinToString("")
    .replace(Regex(" +"), " ").trim(' ', '.').take(80).trim(' ', '.').ifEmpty { "Untitled" }

private class Names {
    private val taken = mutableSetOf<String>()

    /** Two items can have the same title. To some computers, two that differ only in capitals are the same as well. */
    fun unique(folder: String, name: String, end: String): String =
        generateSequence(1) { it + 1 }.map { folder + fileName(name) + (if (it == 1) "" else " ($it)") + end }.first { taken.add(it.lowercase()) }
}
