package dev.lockfolio.core.vault

import kotlin.io.encoding.Base64
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** The key of the vault, encrypted with one that is made from the master password. Nothing else about the password is stored. */
@Serializable
class PasswordLock(
    @Serializable(Base64Bytes::class) val salt: ByteArray,
    val argon2: Argon2Settings,
    @Serializable(Base64Bytes::class) val key: ByteArray,
) {
    /** The key of the vault, or null when the password is wrong. */
    fun open(password: Password, argon2: Argon2): ByteArray? = argon2.withKey(password, salt, this.argon2) { Sealer.open(it, key, PURPOSE) }

    companion object {
        private const val PURPOSE = "vault key, for the master password"

        fun make(vaultKey: ByteArray, password: Password, settings: Argon2Settings, argon2: Argon2): PasswordLock {
            val salt = randomBytes(SALT_BYTES)
            return PasswordLock(salt, settings, argon2.withKey(password, salt, settings) { Sealer.seal(it, vaultKey, PURPOSE) })
        }
    }
}

const val SALT_BYTES = 16

/** Lends out the key that belongs to a password, and wipes it afterwards. */
inline fun <T> Argon2.withKey(password: Password, salt: ByteArray, settings: Argon2Settings, block: (ByteArray) -> T): T {
    val key = password.asBytes { hash(it, salt, settings) }
    try {
        return block(key)
    } finally {
        key.fill(0)
    }
}

object Base64Bytes : KSerializer<ByteArray> {
    override val descriptor = PrimitiveSerialDescriptor("Base64", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: ByteArray) = encoder.encodeString(Base64.encode(value))
    override fun deserialize(decoder: Decoder) = Base64.decode(decoder.decodeString())
}
