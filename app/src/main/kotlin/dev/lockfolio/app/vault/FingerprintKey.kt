package dev.lockfolio.app.vault

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A key that only works right after Android has recognised a fingerprint or a face. */
interface FingerprintKey {
    /** Whether this phone has a good enough sensor, and somebody has set it up. */
    val isAvailable: Boolean

    /** Makes a new key, and forgets the old one with everything that was encrypted with it. The cipher works after a fingerprint. */
    fun renew(): Cipher

    /** A cipher that decrypts after a fingerprint. Null when Android has thrown the key away, which it does when a fingerprint is added. */
    fun open(nonce: ByteArray): Cipher?

    fun delete()
}

class AndroidFingerprintKey(private val context: Context) : FingerprintKey {
    /** Only what Android calls strong, or Class 3. Others could be fooled more easily, and may not use such a key. */
    override val isAvailable get() = BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    private val store: KeyStore get() = KeyStore.getInstance(PROVIDER).apply { load(null) }

    override fun renew(): Cipher {
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .build()
        val key = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(spec) }.generateKey()
        return Cipher.getInstance(ALGORITHM).apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    override fun open(nonce: ByteArray): Cipher? = try {
        (store.getKey(ALIAS, null) as? SecretKey)?.let { key -> Cipher.getInstance(ALGORITHM).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce)) } }
    } catch (_: KeyPermanentlyInvalidatedException) {
        null
    } catch (_: UnrecoverableKeyException) {
        // What some phones say instead.
        null
    }

    override fun delete() {
        try {
            store.deleteEntry(ALIAS)
        } catch (_: GeneralSecurityException) {
            // It opens nothing without its copy of the vault key, which is gone.
        } catch (_: ProviderException) {
        }
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "fingerprint"
        const val ALGORITHM = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
    }
}
