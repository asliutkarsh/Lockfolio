package dev.paperkeep.app.vault

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import dev.paperkeep.app.graph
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
    private var tripStart: Duration? = null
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
        tripStart = null
        deadline.value = now() + idle
    }

    /** The app is about to open something itself, such as the scanner, from where the owner comes back. */
    fun expectReturn() {
        tripStart = now()
    }

    /** The app is not on the screen any more. */
    fun left() {
        isAway = true
        val isTrip = tripStart?.let { now() - it < 10.seconds } == true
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
