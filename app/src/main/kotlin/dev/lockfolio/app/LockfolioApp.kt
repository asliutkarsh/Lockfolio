package dev.lockfolio.app

import android.app.Application
import android.content.Context
import android.os.SystemClock
import android.provider.Settings.Global
import dev.lockfolio.app.backup.Backups
import dev.lockfolio.app.capture.Scanner
import dev.lockfolio.app.remind.Reminders
import dev.lockfolio.app.remind.TitleSealer
import dev.lockfolio.app.share.Clipboard
import dev.lockfolio.app.share.Shares
import dev.lockfolio.app.share.Sharing
import dev.lockfolio.app.vault.AndroidFingerprintKey
import dev.lockfolio.app.vault.Attempts
import dev.lockfolio.app.vault.AutoLock
import dev.lockfolio.app.vault.FingerprintKey
import dev.lockfolio.app.vault.NativeArgon2
import dev.lockfolio.app.vault.PlainFiles
import dev.lockfolio.app.vault.SettingsStore
import dev.lockfolio.app.vault.Uptime
import dev.lockfolio.app.vault.Vault
import dev.lockfolio.app.vault.VaultDatabase
import dev.lockfolio.core.vault.Argon2
import dev.lockfolio.core.vault.Argon2Settings
import java.io.File
import java.time.ZonedDateTime
import kotlin.time.Duration.Companion.minutes
import kotlin.time.toKotlinInstant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

open class LockfolioApp : Application() {
    val graph by lazy { makeGraph() }

    /** Tests have another one, because some of what a phone brings is missing there. */
    protected open fun makeGraph() = AppGraph(this)

    override fun onCreate() {
        super.onCreate()
        graph.clearCache()
    }
}

/** The few objects that live as long as the process. */
class AppGraph(
    context: Context,
    val now: () -> ZonedDateTime = { ZonedDateTime.now() },
    argon2: Argon2 = NativeArgon2,
    val fingerprintKey: FingerprintKey = AndroidFingerprintKey(context),
    titles: TitleSealer = TitleSealer(),
    database: (File, ByteArray) -> VaultDatabase = { file, key -> VaultDatabase.encrypted(context, file, key) },
    tune: (Argon2) -> Argon2Settings = Vault::tuned,
) {
    /** Android never copies this folder into a backup, or to another phone. */
    private val folder = context.noBackupFilesDir
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = SettingsStore(folder)
    val reminders = Reminders(context, folder, settings, { now().toLocalDate() }, titles)
    private val attempts = Attempts(folder) { Uptime(Global.getInt(context.contentResolver, Global.BOOT_COUNT, 0), SystemClock.elapsedRealtime()) }
    val vault = Vault(folder, settings, attempts, argon2, fingerprintKey, database, now, scope, tune, onItems = reminders::update)
    val autoLock = AutoLock(context, vault, settings, scope)
    val plainFiles = PlainFiles(context)
    val shares = Shares(context, plainFiles)
    val sharing = Sharing(context, shares, plainFiles)
    val clipboard = Clipboard(context, scope)
    val scanner = Scanner(context)
    val backups = Backups(context, vault, settings, argon2) { now().toInstant().toKotlinInstant() }

    /** What another run of the app may have left behind when it was cut off. */
    fun clearCache() = scope.launch(Dispatchers.IO) {
        // Android may have ended the app while the scanner was open, and then what it has just made is still wanted.
        scanner.clear(olderThan = 10.minutes)
        sharing.clear()
    }
}

val Context.graph: AppGraph get() = (applicationContext as LockfolioApp).graph
