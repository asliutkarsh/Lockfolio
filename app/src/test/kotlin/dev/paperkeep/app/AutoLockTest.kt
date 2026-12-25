package dev.paperkeep.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Looper
import dev.paperkeep.app.vault.LockAfter
import dev.paperkeep.app.vault.VaultState
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class AutoLockTest {
    private val app = TestApp.instance
    private val vault = app.graph.vault
    private val lock = app.graph.autoLock
    private val isOpen get() = vault.state.value is VaultState.Open

    private fun pass(minutes: Double) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds((minutes * 60).toLong()))

    private fun lockAfter(choice: LockAfter) = app.graph.settings.change { copy(lockAfter = choice) }

    @Before fun openVault() {
        lock.returned()
        runBlocking { vault.create(PASSWORD) }
        pass(0.0)
    }

    @Test fun `leaving the app locks the vault`() {
        lock.left()
        assertFalse(isOpen)
    }

    @Test fun `leaving while the password is being checked locks it too`() {
        listOf(LockAfter.LEAVING, LockAfter.ONE_MINUTE).forEach { choice ->
            vault.lock()
            lock.returned()
            lockAfter(choice)
            lock.left()
            runBlocking { vault.unlock(PASSWORD) }
            pass(1.1)
            assertFalse("$choice", isOpen)
        }
    }

    @Test fun `while the owner chooses a photo it stays open, but not for ever`() {
        lock.trip {}
        lock.covered()
        lock.left()
        pass(8.0)
        assertTrue(isOpen)
        lock.returned()
        lock.uncovered()
        lock.trip {}
        lock.covered()
        lock.left()
        pass(11.0)
        assertFalse(isOpen)
    }

    @Test fun `a slow phone may take long to show what was opened`() {
        lock.trip {}
        // The owner taps again, because nothing seems to happen.
        lock.touched()
        lock.covered()
        pass(0.5)
        lock.left()
        assertTrue(isOpen)
    }

    @Test fun `opening something a while ago is no excuse for leaving now`() {
        lock.trip {}
        pass(0.5)
        lock.covered()
        lock.left()
        assertFalse(isOpen)
    }

    @Test fun `neither is something that has only covered the app for a moment`() {
        lock.trip {}
        lock.covered()
        lock.uncovered()
        lock.covered()
        lock.left()
        assertFalse(isOpen)
    }

    @Test fun `neither is something that this phone cannot open`() {
        assertFalse(lock.trip { throw ActivityNotFoundException() })
        lock.covered()
        lock.left()
        assertFalse(isOpen)
    }

    @Test fun `after asking for notifications, their settings can be opened right away`() {
        // Android asks in a small window. Its answer comes shortly before the app is in front again.
        lock.covered()
        assertTrue(lock.trip {})
        lock.uncovered()
        lock.covered()
        lock.left()
        assertTrue(isOpen)
    }

    @Test fun `doing nothing locks it as well`() {
        pass(4.0)
        lock.touched()
        pass(4.0)
        assertTrue(isOpen)
        pass(2.0)
        assertFalse(isOpen)
    }

    @Test fun `with more time, a short look at another app does not lock it`() {
        lockAfter(LockAfter.ONE_MINUTE)
        lock.returned()
        lock.left()
        pass(0.8)
        assertTrue(isOpen)
        lock.returned()
        pass(0.8)
        assertTrue(isOpen)
        lock.left()
        pass(1.1)
        assertFalse(isOpen)
    }

    @Test fun `less time than before counts from now on`() {
        lock.trip {}
        lock.covered()
        lock.left()
        pass(0.5)
        lockAfter(LockAfter.ONE_MINUTE)
        lock.returned()
        pass(1.1)
        assertFalse(isOpen)
    }

    @Test fun `switching the screen off locks it, whatever the setting`() {
        lockAfter(LockAfter.FIFTEEN_MINUTES)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        pass(0.0)
        assertFalse(isOpen)
    }

    @Test fun `a backup is finished first`() {
        val written = CompletableDeferred<Unit>()
        @Suppress("OPT_IN_USAGE")
        val backup = GlobalScope.launch(Dispatchers.Main.immediate) { lock.during { written.await() } }
        lock.left()
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        pass(20.0)
        assertTrue(isOpen)
        written.complete(Unit)
        pass(0.0)
        assertTrue(backup.isCompleted)
        assertFalse(isOpen)
    }

    @Test fun `an owner who is back by then can go on after the backup`() {
        val written = CompletableDeferred<Unit>()
        @Suppress("OPT_IN_USAGE")
        GlobalScope.launch(Dispatchers.Main.immediate) { lock.during { written.await() } }
        lock.left()
        pass(1.0)
        lock.returned()
        written.complete(Unit)
        pass(0.0)
        assertTrue(isOpen)
    }
}
