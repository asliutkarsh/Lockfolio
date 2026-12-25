package dev.lockfolio.app.vault

import dev.lockfolio.core.vault.FileCipher
import java.io.File
import java.io.InputStream
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files
import java.util.Collections

/** Every scan is a file of its own, encrypted with a key of its own. The keys are in the database, so without that the files are only noise. */
class ScanFiles(private val folder: File) {
    /** Files that are here already, while nothing in the database refers to them yet. */
    private val arriving = Collections.synchronizedSet(mutableSetOf<String>())

    /** Encrypts what is in [input], and says how long it was. Call [arrived] once the key is stored. */
    fun write(id: String, key: ByteArray, input: InputStream): Long {
        val file = file(id)
        folder.mkdirs()
        arriving += id
        var size = 0L
        try {
            file.replace { output -> cipher(id, key).encrypting(output.keptOpen()).use { size = input.copyTo(it) } }
        } catch (e: Exception) {
            arriving -= id
            throw e
        }
        return size
    }

    fun arrived(ids: Collection<String>) {
        arriving -= ids.toSet()
    }

    fun open(id: String, key: ByteArray): InputStream = cipher(id, key).decrypting(file(id).inputStream().buffered())

    /** For readers that jump about in a file. */
    fun channel(id: String, key: ByteArray): SeekableByteChannel = cipher(id, key).decrypting(Files.newByteChannel(file(id).toPath()))

    fun keepOnly(ids: Set<String>) {
        folder.listFiles().orEmpty().filter { file -> file.name.removeSuffix(".new").let { it !in ids && it !in arriving } }.forEach(File::delete)
    }

    /** An id can come from a backup that somebody else made, and must not lead out of the folder. */
    private fun file(id: String): File {
        require(id.isNotEmpty() && id.length <= 64 && id.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' }) { "Not an id: $id" }
        return File(folder, id)
    }

    /** Bound to its id, so nobody can swap two files without that being noticed. */
    private fun cipher(id: String, key: ByteArray) = FileCipher(key, "scan $id".toByteArray())
}
