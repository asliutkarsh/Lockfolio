package dev.lockfolio.app.vault

import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode
import com.lambdapioneer.argon2kt.Argon2Version
import dev.lockfolio.core.vault.Argon2
import dev.lockfolio.core.vault.Argon2Settings
import dev.lockfolio.core.vault.KEY_BYTES

/** The C code of Argon2's authors. */
object NativeArgon2 : Argon2 {
    private val library by lazy { Argon2Kt() }

    override fun hash(password: ByteArray, salt: ByteArray, settings: Argon2Settings): ByteArray {
        val result = library.hash(
            mode = Argon2Mode.ARGON2_ID, password = password, salt = salt, tCostInIterations = settings.passes,
            mCostInKibibyte = settings.memory, parallelism = settings.lanes, hashLengthInBytes = KEY_BYTES, version = Argon2Version.V13,
        )
        val key = result.rawHashAsByteArray()
        // The library wipes the password, but leaves the key lying around, once as bytes and once as text.
        listOf(result.rawHash, result.encodedOutput).forEach { buffer -> repeat(buffer.capacity()) { buffer.put(it, 0) } }
        return key
    }
}
