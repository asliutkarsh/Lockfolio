package dev.paperkeep.app.ui.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.paperkeep.app.R
import dev.paperkeep.app.graph
import dev.paperkeep.app.ui.Hint
import dev.paperkeep.app.ui.Problem
import dev.paperkeep.app.ui.ScrollingColumn
import dev.paperkeep.app.ui.ScrollingPage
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
            backup.choose(null)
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
                password.forget()
                backup.password.forget()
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
        Step.BACKUP -> ScrollingPage("Restore from a backup", ::back) {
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
        Step.PASSWORD -> ScrollingPage("Master password", ::back) {
            Hint("This one password opens your vault. Choose one that you use nowhere else, and that you will still know in a year.")
            NewPasswordFields(password, "Master password") { step = Step.WARNING }
            Button({ step = Step.WARNING }, Modifier.fillMaxWidth(), enabled = password.isReady) { Text("Continue") }
        }
        Step.WARNING -> Warning(isWorking, problem, ::back) { create(password.text) }
    }
}

@Composable
private fun Welcome(onStart: () -> Unit, onRestore: () -> Unit) {
    ScrollingColumn(Modifier.safeDrawingPadding()) {
        Logo(Modifier.padding(top = 40.dp))
        Text(stringResource(R.string.app_name), Modifier.padding(top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
        Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Promise(R.drawable.ic_encrypted, "Your IDs, cards, policies and warranties in one encrypted place.")
            Promise(R.drawable.ic_offline, "It never goes online. It does not even have the permission for that, so Android itself stops it.")
            Promise(R.drawable.ic_notifications, "It reminds you before anything expires.")
        }
        Button(onStart, Modifier.fillMaxWidth()) { Text("Get started") }
        OutlinedButton(onRestore, Modifier.fillMaxWidth()) { Text("Restore from a backup") }
    }
}

@Composable
private fun Promise(icon: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun Warning(isWorking: Boolean, problem: String?, onBack: () -> Unit, onCreate: () -> Unit) {
    var isUnderstood by remember { mutableStateOf(false) }
    ScrollingPage("Before you go on", onBack) {
        Text("Nobody can reset this password", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        Text("Your master password is not stored anywhere, not even on this phone. If you forget it, everything in your vault is lost. There is no email to click on, and nobody to ask.")
        Text("If you lose the phone, only a backup brings your documents back. The app will remind you to make one.")
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(12.dp))
                .toggleable(isUnderstood, enabled = !isWorking, role = Role.Checkbox) { isUnderstood = it }.padding(vertical = 12.dp),
        ) {
            Checkbox(isUnderstood, onCheckedChange = null, enabled = !isWorking, modifier = Modifier.padding(end = 16.dp))
            Text("I understand that a forgotten password cannot be reset")
        }
        problem?.let { Problem(it) }
        if (isWorking) Working("Creating your vault") else Button(onCreate, Modifier.fillMaxWidth(), enabled = isUnderstood) { Text("Create my vault") }
    }
}
