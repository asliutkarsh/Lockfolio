package dev.lockfolio.app

import android.content.Context
import android.content.ContextWrapper
import androidx.work.testing.WorkManagerTestInitHelper
import dev.lockfolio.app.remind.TitleSealer
import dev.lockfolio.app.vault.FingerprintKey
import dev.lockfolio.app.vault.OpenVault
import dev.lockfolio.app.vault.Vault
import dev.lockfolio.app.vault.VaultDatabase
import dev.lockfolio.app.vault.VaultState
import dev.lockfolio.core.javaArgon2
import dev.lockfolio.core.vault.Argon2Settings
import dev.lockfolio.core.vault.Password
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.robolectric.RuntimeEnvironment

/**
 * The app, except for what only a phone has. Here the clock stands still, Argon2 is another implementation, and the
 * database is an ordinary one. What is encrypted by SQLCipher and by the Keystore is for the tests on a phone.
 */
class TestApp : LockfolioApp() {
    var now: ZonedDateTime = ZonedDateTime.of(2026, 12, 25, 9, 30, 0, 0, ZoneId.of("Asia/Kolkata"))
    val fingerprint = FakeFingerprintKey()
    private lateinit var database: VaultDatabase

    override fun onCreate() {
        WorkManagerTestInitHelper.initializeTestWorkManager(this)
        super.onCreate()
    }

    override fun makeGraph() = graph(this)

    /** What Android starts after it has ended the app: everything new, on the same files. */
    fun afterRestart() = graph(this)

    /** The app on a phone where nobody has used it yet. */
    fun onAnotherPhone(name: String): AppGraph {
        val folder = File(cacheDir, name).apply { mkdirs() }
        return graph(object : ContextWrapper(this) {
            override fun getApplicationContext() = this
            override fun getNoBackupFilesDir() = folder
        })
    }

    /** From now on, the open database cannot get any larger. */
    fun fillUp() = database.openHelper.writableDatabase.query("PRAGMA max_page_count = 1").use { it.moveToFirst() }

    private fun graph(context: Context) = AppGraph(
        context, { now }, javaArgon2, fingerprint, TitleSealer { TITLES },
        database = { file, _ -> VaultDatabase.builder(context, file).build().also { database = it } },
        tune = { Argon2Settings.LOWEST },
    )

    companion object {
        private val TITLES = KeyGenerator.getInstance("AES").generateKey()
        val instance get() = RuntimeEnvironment.getApplication() as TestApp
    }
}

/** A fingerprint that is always recognised. */
class FakeFingerprintKey : FingerprintKey {
    override var isAvailable = true
    private var key: SecretKey? = null

    override fun renew(): Cipher {
        key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        return cipher().apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    override fun open(nonce: ByteArray): Cipher? = key?.let { cipher().apply { init(Cipher.DECRYPT_MODE, it, GCMParameterSpec(128, nonce)) } }

    override fun delete() {
        key = null
    }

    /** Android throws the key away when somebody adds a fingerprint. */
    fun addFinger() = delete()

    private fun cipher() = Cipher.getInstance("AES/GCM/NoPadding")
}

const val PASSWORD = "correct horse battery"

suspend fun Vault.create(password: String, fill: suspend (OpenVault) -> Unit = {}): OpenVault {
    Password(password).use { create(it, fill) }
    return open
}

suspend fun Vault.unlock(password: String): Boolean = Password(password).use { unlock(it) }

val Vault.open: OpenVault get() = (state.value as VaultState.Open).vault
