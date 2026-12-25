package dev.paperkeep.app.vault

import android.database.SQLException
import dev.paperkeep.core.Item
import dev.paperkeep.core.vault.Argon2
import dev.paperkeep.core.vault.Argon2Settings
import dev.paperkeep.core.vault.Base64Bytes
import dev.paperkeep.core.vault.Password
import dev.paperkeep.core.vault.PasswordLock
import dev.paperkeep.core.vault.SALT_BYTES
import dev.paperkeep.core.vault.randomBytes
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.time.DateTimeException
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import javax.crypto.Cipher
import kotlin.time.Duration
import kotlin.time.measureTime
import kotlin.time.toKotlinInstant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

sealed interface VaultState {
    /** There is no vault on this phone yet. */
    data object New : VaultState
    data object Locked : VaultState
    class Open(val vault: OpenVault) : VaultState
}

/** Whether a fingerprint opens the vault right now. */
sealed interface FingerprintUnlock {
    data object Off : FingerprintUnlock

    /** The [cipher] works once the fingerprint was recognised. */
    class Ready(val cipher: Cipher) : FingerprintUnlock

    /** The owner has not typed the password for so long that it could be forgotten. */
    data object PasswordDue : FingerprintUnlock

    /** Somebody has added a fingerprint to the phone. That one must not open the vault, so the password has to. */
    data object NewFingerprint : FingerprintUnlock
}

/** The password was right, and still the vault does not open. */
class VaultDamagedException(cause: Throwable? = null) : IOException("The vault on this phone is damaged", cause)

/** What can be read before the vault is open: its key, encrypted in one way or two. */
@Serializable
private class VaultFile(val version: Int, val password: PasswordLock, val fingerprint: FingerprintLock? = null)

@Serializable
private class FingerprintLock(@Serializable(Base64Bytes::class) val nonce: ByteArray, @Serializable(Base64Bytes::class) val key: ByteArray)

/**
 * One random key encrypts everything. The master password and the fingerprint are two ways to get at that key, and
 * without either of them nobody can, this app included.
 */
class Vault(
    private val folder: File,
    private val settings: SettingsStore,
    val attempts: Attempts,
    private val argon2: Argon2,
    private val fingerprintKey: FingerprintKey,
    private val database: (File, ByteArray) -> VaultDatabase,
    private val now: () -> ZonedDateTime,
    private val scope: CoroutineScope,
    private val tune: (Argon2) -> Argon2Settings = ::tuned,
    private val onItems: (List<Item>) -> Unit = {},
) {
    private val file = JsonFile(File(folder, "vault.json"), VaultFile.serializer())
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(if (file.file.exists()) VaultState.Locked else VaultState.New)
    val state = mutableState.asStateFlow()

    /** Makes a new vault, and opens it. If anything fails, [fill] included, it is as if nothing had happened. */
    suspend fun create(password: Password, fill: suspend (OpenVault) -> Unit = {}) = mutex.withLock {
        check(mutableState.value == VaultState.New) { "There is a vault already" }
        withContext(Dispatchers.Default) {
            erase()
            val key = randomBytes()
            val vault = open(key)
            try {
                fill(vault)
                passwordWasTyped()
                // Only this makes it a vault. Whatever is here without it is cleared away before the next attempt.
                file.write(VaultFile(VERSION, PasswordLock.make(key, password, tune(argon2), argon2)))
            } catch (e: Throwable) {
                withContext(NonCancellable) {
                    vault.close()
                    erase()
                }
                throw e
            }
            show(vault)
        }
    }

    /** False when the password is wrong, or when it is too early for another attempt. */
    suspend fun unlock(password: Password): Boolean = mutex.withLock {
        if (mutableState.value is VaultState.Open) return true
        withContext(Dispatchers.Default) {
            val key = keyFor(password) ?: return@withContext false
            show(open(key))
            true
        }
    }

    /** Whether this is the master password. Somebody who holds the open phone must not get more guesses than on the lock screen. */
    suspend fun isPassword(password: Password): Boolean = mutex.withLock {
        withContext(Dispatchers.Default) { keyFor(password)?.fill(0) != null }
    }

    suspend fun changePassword(old: Password, new: Password): Boolean = mutex.withLock {
        withContext(Dispatchers.Default) {
            val key = keyFor(old) ?: return@withContext false
            // Everything stays encrypted with the same key. Only the way to it changes.
            file.write(VaultFile(VERSION, PasswordLock.make(key, new, tune(argon2), argon2), stored().fingerprint))
            key.fill(0)
            true
        }
    }

    private fun keyFor(password: Password): ByteArray? {
        if (attempts.wait() > Duration.ZERO) return null
        attempts.begin()
        val key = stored().password.open(password, argon2) ?: return null
        attempts.succeeded()
        passwordWasTyped()
        return key
    }

    private fun passwordWasTyped() = settings.change { copy(passwordDay = now().toLocalDate().toString()) }

    /** The settings of Argon2 that suit this phone. */
    fun argon2Settings(): Argon2Settings = stored().password.argon2

    // Fingerprint

    private val mutableHasFingerprint = MutableStateFlow(file.read()?.fingerprint != null)
    val hasFingerprint = mutableHasFingerprint.asStateFlow()

    suspend fun fingerprintUnlock(): FingerprintUnlock = withContext(Dispatchers.IO) {
        val lock = file.read()?.fingerprint
        when {
            lock == null || !fingerprintKey.isAvailable -> FingerprintUnlock.Off
            isPasswordDue() -> FingerprintUnlock.PasswordDue
            else -> try {
                fingerprintKey.open(lock.nonce)?.let(FingerprintUnlock::Ready) ?: FingerprintUnlock.NewFingerprint
            } catch (_: GeneralSecurityException) {
                FingerprintUnlock.Off
            } catch (_: ProviderException) {
                FingerprintUnlock.Off
            }
        }
    }

    private fun isPasswordDue(): Boolean = try {
        val last = LocalDate.parse(settings.settings.value.passwordDay ?: return true)
        // A date in the future is one from before the clock was corrected.
        ChronoUnit.DAYS.between(last, now().toLocalDate()) !in 0 until PASSWORD_DAYS
    } catch (_: DateTimeException) {
        true
    }

    /** With the cipher of [FingerprintUnlock.Ready], after the fingerprint. False when that did not work. */
    suspend fun unlock(cipher: Cipher): Boolean = mutex.withLock {
        if (mutableState.value is VaultState.Open) return true
        withContext(Dispatchers.Default) {
            val lock = stored().fingerprint ?: return@withContext false
            val key = usingKeystore { cipher.apply { updateAAD(PURPOSE) }.doFinal(lock.key) } ?: return@withContext false
            show(open(key))
            true
        }
    }

    /** For [addFingerprint], after the fingerprint. Null when the phone cannot make such a key. */
    suspend fun newFingerprintCipher(): Cipher? = withContext(Dispatchers.IO) { usingKeystore { fingerprintKey.renew() } }

    suspend fun addFingerprint(cipher: Cipher): Boolean = mutex.withLock {
        val vault = (mutableState.value as? VaultState.Open)?.vault ?: return false
        withContext(Dispatchers.Default) {
            val sealed = usingKeystore { cipher.apply { updateAAD(PURPOSE) }.doFinal(vault.key) } ?: return@withContext false
            file.write(VaultFile(VERSION, stored().password, FingerprintLock(cipher.iv, sealed)))
            mutableHasFingerprint.value = true
            true
        }
    }

    suspend fun removeFingerprint() = mutex.withLock {
        withContext(Dispatchers.IO) {
            // Without its key, the copy that is still in the file opens nothing.
            fingerprintKey.delete()
            mutableHasFingerprint.value = false
            file.write(VaultFile(VERSION, stored().password))
        }
    }

    private fun <T> usingKeystore(block: () -> T): T? = try {
        block()
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: ProviderException) {
        null
    }

    // Opening and closing

    /** Hides everything at once, and then wipes the key. */
    fun lock() {
        val open = mutableState.value as? VaultState.Open ?: return
        mutableState.value = VaultState.Locked
        // It takes its turn right away, so that nobody can open the vault before it is closed.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { mutex.withLock { open.vault.close() } }
    }

    private suspend fun open(key: ByteArray): OpenVault {
        val databaseKey = sqlCipherKey(key)
        val database = database(File(folder, DATABASE), databaseKey)
        return try {
            OpenVault.open(key, databaseKey, database, ScanFiles(File(folder, SCANS)), { now().toInstant().toKotlinInstant() }, onItems)
        } catch (e: Exception) {
            database.close()
            key.fill(0)
            databaseKey.fill(0)
            throw when (e) {
                is CancellationException, is IOException -> e
                // Room and SQLCipher report a file that they cannot read in many ways, and a damaged item is an IllegalArgumentException.
                is SQLException, is IllegalStateException, is IllegalArgumentException -> VaultDamagedException(e)
                else -> e
            }
        }
    }

    private fun show(vault: OpenVault) {
        mutableState.value = VaultState.Open(vault)
        onItems(vault.items.value)
    }

    private fun stored(): VaultFile = file.read()?.takeIf { it.version == VERSION } ?: throw VaultDamagedException()

    private fun erase() {
        folder.listFiles().orEmpty().filter { it.name.startsWith(DATABASE) || it.name == SCANS }.forEach { it.deleteRecursively() }
    }

    companion object {
        private const val VERSION = 1
        private const val DATABASE = "vault.db"
        private const val SCANS = "scans"
        private val PURPOSE = "vault key, for the fingerprint".toByteArray()

        /** Even with a fingerprint, the owner types the password this often. Without practice it would be forgotten, and nothing brings it back. */
        const val PASSWORD_DAYS = 14

        /** About half a second on this phone, whichever it is. The better of two runs counts, because the first one also loads the library. */
        fun tuned(argon2: Argon2): Argon2Settings {
            val salt = randomBytes(SALT_BYTES)
            return Argon2Settings.tuned { settings -> List(2) { measureTime { argon2.hash(salt, salt, settings).fill(0) } }.min() }
        }
    }
}
