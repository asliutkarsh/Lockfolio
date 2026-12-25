package dev.paperkeep.app.ui.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.paperkeep.app.R
import dev.paperkeep.app.graph
import dev.paperkeep.app.ui.Hint
import dev.paperkeep.app.ui.Problem
import dev.paperkeep.app.ui.Sheet
import dev.paperkeep.app.ui.Working
import dev.paperkeep.app.ui.reason
import dev.paperkeep.app.vault.VaultDamagedException
import java.io.IOException
import kotlinx.coroutines.launch

private enum class Step { WELCOME, BACKUP, PASSWORD, WARNING }

/** Makes a vault: an empty one, or one with everything from a backup. What is typed here is in memory only. */
@Composable
fun SetupScreen() {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(Step.WELCOME) }
    val password = remember { NewPassword() }
    val backup = remember { ChosenBackup() }
    var isWorking by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun back() {
        if (isWorking) return
        problem = null
        step = when (step) {
            Step.WARNING -> Step.PASSWORD
            Step.PASSWORD -> if (backup.contents == null) Step.WELCOME else Step.BACKUP
            else -> Step.WELCOME
        }
        if (step == Step.WELCOME) {
            password.forget()
            backup.forget()
        }
    }

    fun create(master: TextFieldState) {
        isWorking = true
        problem = null
        scope.launch {
            try {
                master.withPassword { typed ->
                    graph.vault.create(typed) { vault ->
                        val contents = backup.contents ?: return@create
                        backup.password.withPassword { graph.backups.restore(vault, backup.file!!, it) }
                        // The owner has a backup already: this one.
                        graph.settings.change { copy(lastBackup = contents.created) }
                    }
                }
            } catch (_: VaultDamagedException) {
                problem = "The vault could not be created. Is there enough space left on this phone?"
            } catch (e: IOException) {
                problem = e.reason("The vault could not be created")
            } finally {
                isWorking = false
            }
        }
    }

    BackHandler(enabled = step != Step.WELCOME, ::back)

    when (step) {
        Step.WELCOME -> Welcome(onStart = { step = Step.PASSWORD }, onRestore = { step = Step.BACKUP })
        Step.BACKUP -> SetupPage(::back) {
            SetupTitle(R.drawable.ic_backup, "Restore from a backup")
            OpenBackup(backup) { contents ->
                Hint(if (contents.masterPassword) "Its password will be the master password of your new vault." else "It has a password of its own. Next you choose the master password for your new vault.")
                problem?.let { Problem(it) }
                when {
                    isWorking -> Working("Restoring your vault")
                    contents.masterPassword -> Button({ create(backup.password) }, Modifier.fillMaxWidth()) { Text("Restore everything") }
                    else -> Button({ step = Step.PASSWORD }, Modifier.fillMaxWidth()) { Text("Continue") }
                }
            }
        }
        Step.PASSWORD -> SetupPage(
            ::back,
            actions = { Button({ step = Step.WARNING }, WideButton, enabled = password.isReady) { Text("Continue") } },
        ) {
            SetupTitle(R.drawable.ic_lock, "Choose a master password")
            Text("This one password opens your vault. Choose one that you use nowhere else, and that you will still know in a year.")
            NewPasswordFields(password, "Master password") { step = Step.WARNING }
        }
        Step.WARNING -> Warning(isWorking, problem, ::back) { create(password.text) }
    }
}

@Composable
private fun Warning(isWorking: Boolean, problem: String?, onBack: () -> Unit, onCreate: () -> Unit) {
    var isUnderstood by remember { mutableStateOf(false) }
    SetupPage(
        onBack,
        actions = {
            problem?.let { Problem(it) }
            if (isWorking) {
                Working("Creating your vault", WideButton)
            } else {
                Button(onCreate, WideButton, enabled = isUnderstood) { Text("Create my vault") }
            }
        },
    ) {
        SetupTitle(R.drawable.ic_warning, "Nobody can reset this password", isWarning = true)
        Text("Your master password is not stored anywhere, not even on this phone. If you forget it, everything in your vault is lost. There is no email to click on, and nobody to ask.")
        Text("If you lose the phone, only a backup brings your documents back. The app will remind you to make one.")
        Sheet {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().toggleable(isUnderstood, enabled = !isWorking, role = Role.Checkbox) { isUnderstood = it }.padding(16.dp),
            ) {
                Checkbox(isUnderstood, onCheckedChange = null, enabled = !isWorking, modifier = Modifier.padding(end = 16.dp))
                Text("I understand that a forgotten password cannot be reset")
            }
        }
    }
}
