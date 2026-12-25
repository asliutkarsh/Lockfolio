package dev.paperkeep.app.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import dev.paperkeep.app.ui.Problem
import dev.paperkeep.app.ui.ScrollingPage
import dev.paperkeep.app.ui.Working
import dev.paperkeep.app.ui.reason
import dev.paperkeep.app.ui.setup.ChosenBackup
import dev.paperkeep.app.ui.setup.OpenBackup
import dev.paperkeep.app.ui.setup.count
import dev.paperkeep.app.ui.setup.forget
import dev.paperkeep.app.ui.setup.withPassword
import dev.paperkeep.app.vault.OpenVault
import dev.paperkeep.app.vault.Restored
import java.io.IOException
import kotlinx.coroutines.launch

/** Adds what is in a backup to the vault that is open. */
@Composable
fun RestoreScreen(vault: OpenVault, onBack: () -> Unit) {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    val backup = remember { ChosenBackup() }
    var isWorking by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var restored by remember { mutableStateOf<Restored?>(null) }

    fun restore() {
        val file = backup.file ?: return
        isWorking = true
        problem = null
        scope.launch {
            try {
                restored = graph.autoLock.during { backup.password.withPassword { graph.backups.restore(vault, file, it) } }
                backup.password.forget()
            } catch (e: IOException) {
                problem = e.reason("This backup could not be read")
            } finally {
                isWorking = false
            }
        }
    }

    ScrollingPage("Restore from a backup", onBack) {
        val done = restored
        if (done != null) {
            Text("The backup is restored", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Text(done.text)
            Button(onBack, Modifier.fillMaxWidth()) { Text("Done") }
            return@ScrollingPage
        }
        OpenBackup(backup) {
            Hint("Nothing is deleted from this vault. If an item is here and in the backup, the one that you changed last stays.")
            problem?.let { Problem(it) }
            if (isWorking) Working("Restoring") else Button(::restore, Modifier.fillMaxWidth()) { Text("Add it to my vault") }
        }
    }
}

private val Restored.text: String
    get() = listOfNotNull(
        "${count(added, "item")} came back.".takeIf { added > 0 },
        "${count(updated, "item")} had a newer version in the backup, which is here now.".takeIf { updated > 0 },
        "${count(same, "item")} did not change.".takeIf { same > 0 },
    ).joinToString(" ").ifEmpty { "There was nothing in it." }
