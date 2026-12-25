package dev.paperkeep.app.ui.setup

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.paperkeep.app.graph
import dev.paperkeep.app.ui.reason
import dev.paperkeep.app.vault.Vault
import dev.paperkeep.app.vault.VaultDamagedException
import dev.paperkeep.core.vault.Password
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/** The master password that the vault has already. After a few wrong ones there is a wait, wherever it is asked for. */
@Stable
class MasterPassword(private val vault: Vault) : Typed() {
    val text = TextFieldState()
    var problem by mutableStateOf<String?>(null)
    var wait by mutableStateOf(vault.attempts.wait())
        private set
    val canTry get() = text.text.isNotEmpty() && wait == Duration.ZERO

    /** True when it was right, and then it stays there for whatever comes next. Otherwise the field says what is wrong. */
    suspend fun check(use: suspend (Password) -> Boolean = vault::isPassword): Boolean {
        problem = null
        try {
            if (text.withPassword(use)) return true
            problem = "This is not the right password"
        } catch (_: VaultDamagedException) {
            problem = DAMAGED
        } catch (e: IOException) {
            problem = e.reason("The vault could not be opened")
        }
        forget()
        wait = vault.attempts.wait()
        return false
    }

    override fun forget() = text.forget()

    internal suspend fun countDown() {
        while (wait > Duration.ZERO) {
            delay(500.milliseconds)
            wait = vault.attempts.wait()
        }
    }

    companion object {
        const val DAMAGED = "The vault cannot be read, although there is nothing wrong with your password. Restart the phone, and try again. " +
            "If that does not help and you have a backup, delete the data of this app in the settings of Android, and then restore the backup."
    }
}

@Composable
fun rememberMasterPassword(): MasterPassword {
    val vault = LocalContext.current.graph.vault
    val password = remember { MasterPassword(vault) }
    LaunchedEffect(password.wait > Duration.ZERO) { password.countDown() }
    return password
}

@Composable
fun MasterPasswordField(password: MasterPassword, label: String = "Master password", isEnabled: Boolean = true, isLast: Boolean = true, onDone: () -> Unit = {}) {
    val waiting = password.wait.takeIf { it > Duration.ZERO }?.let { "Too many wrong passwords. Try again in ${it.text}." }
    PasswordField(password.text, label, problem = waiting ?: password.problem, isEnabled = isEnabled && waiting == null, isLast = isLast, onDone = { if (password.canTry) onDone() })
}

/** "27 seconds", "4 minutes" */
private val Duration.text: String
    get() {
        val seconds = inWholeSeconds + 1
        return if (seconds <= 90) "$seconds seconds" else "${(seconds + 59) / 60} minutes"
    }
