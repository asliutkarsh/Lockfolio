package dev.paperkeep.app.vault

import java.io.File
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/** Replaces a file as a whole. Even if the phone loses power meanwhile, there is either the old one or the new one afterwards. */
fun File.replace(write: (OutputStream) -> Unit) {
    val new = File("$path.new")
    try {
        FileOutputStream(new).use {
            write(it)
            it.fd.sync()
        }
        Files.move(new.toPath(), toPath(), StandardCopyOption.ATOMIC_MOVE)
    } catch (e: Exception) {
        new.delete()
        throw e
    }
    try {
        // The new name is not on the disk before the folder is.
        FileChannel.open(parentFile!!.toPath(), StandardOpenOption.READ).use { it.force(true) }
    } catch (_: IOException) {
        // Not every file system can do this. The file itself is safe already.
    }
}

/** Something small that has to be known while the vault is locked. */
class JsonFile<T>(val file: File, private val serializer: KSerializer<T>) {
    /** Null when there is no such file, or none that can be read. */
    fun read(): T? = try {
        json.decodeFromString(serializer, file.readText())
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    fun write(value: T) = file.replace { it.write(json.encodeToString(serializer, value).toByteArray()) }
}

/** For writers that close what they write to, when there is still something to do with it. */
fun OutputStream.keptOpen(): OutputStream = object : FilterOutputStream(this) {
    override fun write(bytes: ByteArray, offset: Int, length: Int) = out.write(bytes, offset, length)
    override fun close() = flush()
}

internal val json = Json { ignoreUnknownKeys = true }
