package dev.lockfolio.core.vault

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

const val KEY_BYTES = 32

private val random = SecureRandom()

fun randomBytes(count: Int = KEY_BYTES) = ByteArray(count).also(random::nextBytes)

/**
 * AES-256-GCM, for something as short as another key. What is sealed for one purpose only opens for the same one.
 * The result is the nonce, the encrypted bytes and the tag, in this order.
 */
object Sealer {
    fun seal(key: ByteArray, secret: ByteArray, purpose: String): ByteArray {
        val nonce = randomBytes(NONCE_BYTES)
        return nonce + cipher(Cipher.ENCRYPT_MODE, key, nonce, purpose).doFinal(secret)
    }

    /** Null when the key is another one, or when somebody has changed what was sealed. */
    fun open(key: ByteArray, sealed: ByteArray, purpose: String): ByteArray? {
        if (sealed.size < NONCE_BYTES) return null
        return try {
            cipher(Cipher.DECRYPT_MODE, key, sealed.copyOf(NONCE_BYTES), purpose).doFinal(sealed, NONCE_BYTES, sealed.size - NONCE_BYTES)
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray, purpose: String) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        updateAAD(purpose.toByteArray())
    }

    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
}
