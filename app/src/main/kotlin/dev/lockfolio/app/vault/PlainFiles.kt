package dev.lockfolio.app.vault

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel

/**
 * Opens an encrypted file for something that only reads ordinary ones, such as a PDF viewer. Android asks this app for
 * every part that is read, so what is decrypted is never written anywhere.
 */
class PlainFiles(context: Context) {
    private val storage = context.getSystemService(StorageManager::class.java)
    private val handler by lazy { Handler(HandlerThread("plain files").apply { start() }.looper) }

    fun open(channel: SeekableByteChannel): ParcelFileDescriptor = try {
        storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, Reader(channel), handler)
    } catch (e: IOException) {
        channel.close()
        throw e
    }

    private class Reader(private val channel: SeekableByteChannel) : ProxyFileDescriptorCallback() {
        override fun onGetSize() = failing { channel.size() }

        override fun onRead(offset: Long, size: Int, data: ByteArray): Int = failing {
            val part = ByteBuffer.wrap(data, 0, size)
            channel.position(offset)
            while (part.hasRemaining() && channel.read(part) >= 0) continue
            part.position()
        }

        override fun onRelease() = channel.close()

        private fun <T> failing(block: () -> T): T = try {
            block()
        } catch (e: IOException) {
            throw ErrnoException("read", OsConstants.EIO, e)
        }
    }
}
