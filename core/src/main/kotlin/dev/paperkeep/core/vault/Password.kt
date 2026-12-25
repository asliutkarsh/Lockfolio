package dev.paperkeep.core.vault

import java.nio.CharBuffer
import java.text.Normalizer

/**
 * A password while it is needed. Close it as soon as it is not: text in a String would stay in memory until Android
 * happens to use that memory for something else.
 */
class Password(text: CharSequence) : AutoCloseable {
    private val chars = CharArray(text.length, text::get)
    val length get() = chars.size

    /** As UTF-8, wiped once [block] is done. */
    fun <T> asBytes(block: (ByteArray) -> T): T {
        // Some keyboards write é as one letter and others as two. The password has to be the same on the next phone.
        val composed = CharBuffer.wrap(chars).let { if (Normalizer.isNormalized(it, Normalizer.Form.NFC)) it else CharBuffer.wrap(Normalizer.normalize(it, Normalizer.Form.NFC)) }
        val encoded = Charsets.UTF_8.encode(composed)
        val bytes = ByteArray(encoded.remaining()).also(encoded::get)
        encoded.array().fill(0)
        try {
            return block(bytes)
        } finally {
            bytes.fill(0)
        }
    }

    infix fun matches(other: CharSequence) = other.length == chars.size && chars.indices.all { chars[it] == other[it] }

    override fun close() = chars.fill('\u0000')
}
