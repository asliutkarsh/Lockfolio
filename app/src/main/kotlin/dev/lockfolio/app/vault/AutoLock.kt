package dev.lockfolio.app.vault

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import dev.lockfolio.app.graph
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Locks the vault when the owner leaves the app, does nothing for a while, or switches the screen off. All of this is for the main thread. */
class AutoLock(private val context: Context, private val vault: Vault, private val settings: SettingsStore, scope: CoroutineScope) {
    private val deadline = MutableStateFlow(now())
    private var opened: Duration? = null
    private var isTrip = false
    private var isAway = false
    private var holds = 0
    private var isDue = false

    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val alarm get() = PendingIntent.getBroadcast(context, 0, Intent(context, LockReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
    private val idle get() = settings.settings.value.lockAfter.idle

    init {
        scope.launch(Dispatchers.Main.immediate) { vault.state.collectLatest { if (it is VaultState.Open) watch() } }
    }

    private suspend fun watch() {
        // The owner may be gone already by the time that the password was checked.
        if (isAway) left() else touched()
        val screenOff = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = lock()
        }
        context.registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
        try {
            // It can also move to an earlier time, so nobody may sleep until the old one.
            deadline.collectLatest {
                while (true) {
                    check()
                    delay((it - now()).coerceAtLeast(1.seconds))
                }
            }
        } finally {
            context.unregisterReceiver(screenOff)
            alarms.cancel(alarm)
        }
    }

    /** The owner did something, so the time starts again. */
    fun touched() {
        deadline.value = now() + idle
    }

    /**
     * Opens something from where the owner comes back, such as the scanner. That is not leaving, so the vault stays open for
     * a while. False when nothing on this phone can do it.
     */
    fun trip(open: () -> Unit): Boolean {
        try {
            open()
        } catch (_: ActivityNotFoundException) {
            return false
        }
        opened = now()
        return true
    }

    /**
     * Something is in front of the app, even if it is only a small window. Android tells this right after it was opened. Until
     * the app is off the screen, a slow phone may take a long time.
     */
    fun covered() {
        isTrip = opened?.let { now() - it < 10.seconds } == true
        opened = null
    }

    /** Nothing is in front of the app any more. */
    fun uncovered() {
        isTrip = false
    }

    /** The app is not on the screen any more. */
    fun left() {
        isAway = true
        deadline.value = now() + if (isTrip) TRIP else idle
        if (vault.state.value !is VaultState.Open) return
        if (settings.settings.value.lockAfter == LockAfter.LEAVING && !isTrip) return lock()
        // Android may freeze the app before that, and the alarm wakes it up.
        alarms.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline.value.inWholeMilliseconds, alarm)
    }

    fun returned() {
        isAway = false
        alarms.cancel(alarm)
        check()
        touched()
    }

    fun check() {
        if (now() >= deadline.value) lock()
    }

    /** Work that must not be cut off, like writing a backup. If the vault should have been locked meanwhile, that happens afterwards. */
    suspend fun <T> during(work: suspend () -> T): T = withContext(Dispatchers.Main.immediate) {
        holds++
        try {
            work()
        } finally {
            holds--
            touched()
            if (isDue && isAway) vault.lock()
            isDue = false
        }
    }

    private fun lock() {
        if (holds == 0) return vault.lock()
        isDue = true
        deadline.value = now() + idle
    }

    private fun now(): Duration = SystemClock.elapsedRealtime().milliseconds

    private companion object {
        /** Enough for scanning a long document, or for looking for a file. */
        val TRIP = 10.minutes
    }
}

class LockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = context.graph.autoLock.check()
}
