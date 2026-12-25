package dev.paperkeep.app.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.paperkeep.app.graph
import dev.paperkeep.app.ui.Hint
import dev.paperkeep.app.ui.ScrollingPage
import dev.paperkeep.app.ui.Working
import dev.paperkeep.app.ui.setup.MasterPasswordField
import dev.paperkeep.app.ui.setup.NewPassword
import dev.paperkeep.app.ui.setup.NewPasswordFields
import dev.paperkeep.app.ui.setup.forget
import dev.paperkeep.app.ui.setup.rememberMasterPassword
import dev.paperkeep.app.ui.setup.withPassword
import kotlinx.coroutines.launch

@Composable
fun PasswordScreen(onBack: () -> Unit, onBackup: () -> Unit) {
    val vault = LocalContext.current.graph.vault
    val scope = rememberCoroutineScope()
    val old = rememberMasterPassword()
    val new = remember { NewPassword() }
    var isWorking by remember { mutableStateOf(false) }
    var isDone by remember { mutableStateOf(false) }

    fun change() {
        if (!old.canTry || !new.isReady || isWorking) return
        isWorking = true
        scope.launch {
            isDone = old.check { typed -> new.text.withPassword { vault.changePassword(typed, it) } }
            isWorking = false
            if (isDone) {
                old.text.forget()
                new.forget()
            }
        }
    }

    ScrollingPage("Master password", onBack) {
        if (isDone) {
            Text("Your master password is changed", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Text("Backups that you made before still open with the old one. It is best to make a new backup now, so that there is only one password to remember.")
            Button(onBackup, Modifier.fillMaxWidth()) { Text("Back up now") }
            TextButton(onBack, Modifier.fillMaxWidth()) { Text("Later") }
            return@ScrollingPage
        }
        MasterPasswordField(old, "Master password now", isEnabled = !isWorking, isLast = false)
        NewPasswordFields(new, "New master password", isEnabled = !isWorking, onDone = ::change)
        Hint("Nobody can reset it. If you forget it, everything in your vault is lost.")
        if (isWorking) Working("Changing the password") else Button(::change, Modifier.fillMaxWidth(), enabled = old.canTry && new.isReady) { Text("Change the password") }
    }
}
