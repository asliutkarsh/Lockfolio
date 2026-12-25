package dev.paperkeep.core.vault

import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.streamingaead.AesGcmHkdfStreamingKey
import com.google.crypto.tink.streamingaead.PredefinedStreamingAeadParameters
import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import com.google.crypto.tink.util.SecretBytes
import java.io.InputStream
import java.io.OutputStream
import java.nio.channels.SeekableByteChannel

/**
 * Encrypts files of any size, a megabyte at a time: Tink's Streaming AEAD with keys of the kind AES256_GCM_HKDF_1MB.
 * Reading fails with an IOException when the key is wrong, or when the file was changed or cut short.
 *
 * [purpose] is not stored. The same bytes have to be given again for reading.
 */
class FileCipher(key: ByteArray, private val purpose: ByteArray) {
    private val aead: StreamingAead = AesGcmHkdfStreaming.create(
        AesGcmHkdfStreamingKey.create(PredefinedStreamingAeadParameters.AES256_GCM_HKDF_1MB, SecretBytes.copyFrom(key, InsecureSecretKeyAccess.get())),
    )

    /** Closing the stream writes its end. Without that, the file counts as cut short. */
    fun encrypting(output: OutputStream): OutputStream = aead.newEncryptingStream(output, purpose)

    fun decrypting(input: InputStream): InputStream = aead.newDecryptingStream(input, purpose)

    /** For reading from the middle of a file, as PDF readers do. */
    fun decrypting(channel: SeekableByteChannel): SeekableByteChannel = aead.newSeekableDecryptingChannel(channel, purpose)
}
