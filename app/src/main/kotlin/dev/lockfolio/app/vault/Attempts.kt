package dev.lockfolio.app.vault

import dev.lockfolio.core.vault.waitAfter
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.serialization.Serializable

/** The time since the phone was started, which nobody can change in the settings. [boot] counts how often it was. */
class Uptime(val boot: Int, val millis: Long)

/** Counts wrong passwords. Neither closing the app nor restarting the phone makes the wait any shorter. */
class Attempts(folder: File, private val uptime: () -> Uptime) {
    @Serializable
    private data class Wrong(val count: Int = 0, val boot: Int = 0, val at: Long = 0)

    private val file = JsonFile(File(folder, "attempts.json"), Wrong.serializer())

    /** How long the owner has to wait before the next one. */
    fun wait(): Duration {
        val wrong = file.read() ?: return Duration.ZERO
        val now = uptime()
        // After a restart it is not known how long the phone was off, so the wait begins again.
        val waited = if (wrong.boot == now.boot) now.millis - wrong.at else now.millis
        return (waitAfter(wrong.count) - waited.milliseconds).coerceAtLeast(Duration.ZERO)
    }

    /** Counts an attempt as a wrong one before it is made. Whoever closes the app in between would otherwise get it for free. */
    fun begin() {
        val now = uptime()
        file.write(Wrong((file.read()?.count ?: 0) + 1, now.boot, now.millis))
    }

    fun succeeded() {
        file.file.delete()
    }
}
