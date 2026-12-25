package dev.paperkeep.app.vault

import java.io.File
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

/** When the vault locks by itself. [idle] is how long the owner can do nothing before that. */
@Serializable
enum class LockAfter(val title: String, val idle: Duration) {
    LEAVING("When I leave the app", 5.minutes),
    ONE_MINUTE("After 1 minute", 1.minutes),
    FIVE_MINUTES("After 5 minutes", 5.minutes),
    FIFTEEN_MINUTES("After 15 minutes", 15.minutes),
}

/** This is kept outside the vault, so nothing in here may tell what is in it. */
@Serializable
data class Settings(
    val lockAfter: LockAfter = LockAfter.LEAVING,
    /** Whether new cards have a field for the security code. */
    val securityCodes: Boolean = false,
    /** Whether notifications say which item they are about. */
    val titlesInNotifications: Boolean = false,
    val lastBackup: Instant? = null,
    /** The day on which the owner last typed the master password, such as `2026-12-25`. */
    val passwordDay: String? = null,
)

class SettingsStore(folder: File) {
    private val file = JsonFile(File(folder, "settings.json"), Settings.serializer())
    private val state = MutableStateFlow(file.read() ?: Settings())
    val settings = state.asStateFlow()

    @Synchronized
    fun change(change: Settings.() -> Settings) {
        val new = state.value.change()
        if (new == state.value) return
        state.value = new
        try {
            file.write(new)
        } catch (_: IOException) {
            // The phone is full. It still counts until the app ends, and nothing in here is worth stopping the owner for.
        }
    }
}
