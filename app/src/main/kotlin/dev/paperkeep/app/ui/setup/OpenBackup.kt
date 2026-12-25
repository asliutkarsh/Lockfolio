package dev.paperkeep.app.ui.setup

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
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
import dev.paperkeep.app.ui.Working
import dev.paperkeep.app.ui.reason
import dev.paperkeep.core.backup.BackupContents
import dev.paperkeep.core.day
import dev.paperkeep.core.text
import java.io.IOException
import java.time.ZoneId
import kotlinx.coroutines.launch

/** A backup file, and what is in it once the [password] was right and it turned out to be complete. */
@Stable
class ChosenBackup : Typed() {
    val password = TextFieldState()
    var file by mutableStateOf<Uri?>(null)
        private set
    var contents by mutableStateOf<BackupContents?>(null)
        internal set

    fun choose(file: Uri?) {
        this.file = file
        contents = null
        password.forget()
    }

    override fun forget() = choose(null)
}

/** Lets the owner choose a backup and type its password. Then [content] says what to do with it. */
@Composable
fun OpenBackup(backup: ChosenBackup, content: @Composable (BackupContents) -> Unit) {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    var isChecking by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(OpenDocument()) { chosen ->
        if (chosen != null) {
            problem = null
            backup.choose(chosen)
        }
    }

    fun choose() {
        // Android does not know this kind of file, and what it takes it for depends on where the file is.
        if (!graph.autoLock.trip { launcher.launch(arrayOf("*/*")) }) problem = "There is no app for choosing files on this phone"
    }

    fun check() {
        val file = backup.file ?: return
        isChecking = true
        problem = null
        scope.launch {
            try {
                backup.contents = graph.autoLock.during { backup.password.withPassword { graph.backups.check(file, it) } }
            } catch (e: IOException) {
                problem = e.reason("This file could not be read")
            } finally {
                isChecking = false
            }
        }
    }

    val contents = backup.contents
    if (contents != null) {
        val day = contents.created.day(ZoneId.systemDefault())
        Text("The backup is complete", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        Text("It is from ${day.text}, with ${contents.counts}.")
        content(contents)
    } else if (backup.file == null) {
        Hint("Choose the backup file that you have saved. Its name ends in .vault.")
        Button(::choose, Modifier.fillMaxWidth()) { Text("Choose the file") }
    } else {
        Hint("Now the password of this backup. That is the master password you had when you made it, unless you chose another one for it.")
        PasswordField(backup.password, "Password of the backup", problem = problem, isEnabled = !isChecking, onDone = { if (backup.password.text.isNotEmpty()) check() })
        if (isChecking) Working("Reading the backup") else {
            Button(::check, Modifier.fillMaxWidth(), enabled = backup.password.text.isNotEmpty()) { Text("Open the backup") }
            OutlinedButton(::choose, Modifier.fillMaxWidth()) { Text("Choose another file") }
        }
    }
}

/** "1 item and 3 scans" */
val BackupContents.counts: String get() = "${count(items.size, "item")} and ${count(items.sumOf { it.scans.size }, "scan")}"

/** "1 item", "2 items" */
fun count(count: Int, what: String) = if (count == 1) "1 $what" else "$count ${what}s"
