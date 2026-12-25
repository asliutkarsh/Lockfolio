package dev.lockfolio.app.ui.settings

import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.lockfolio.app.backup.SaveAs
import dev.lockfolio.app.graph
import dev.lockfolio.app.ui.Hint
import dev.lockfolio.app.ui.Problem
import dev.lockfolio.app.ui.ScrollingPage
import dev.lockfolio.app.ui.SwitchRow
import dev.lockfolio.app.ui.Working
import dev.lockfolio.app.ui.reason
import dev.lockfolio.app.ui.setup.MasterPasswordField
import dev.lockfolio.app.ui.setup.NewPassword
import dev.lockfolio.app.ui.setup.NewPasswordFields
import dev.lockfolio.app.ui.setup.count
import dev.lockfolio.app.ui.setup.counts
import dev.lockfolio.app.ui.setup.forget
import dev.lockfolio.app.ui.setup.rememberMasterPassword
import dev.lockfolio.app.ui.setup.withPassword
import dev.lockfolio.app.vault.OpenVault
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Something that leaves the vault as a file. It takes the master password again, because whoever holds the open phone for
 * a minute must not be able to carry everything away.
 */
private class Writing {
    var isChecking by mutableStateOf(false)
    var job by mutableStateOf<Job?>(null)
    var problem by mutableStateOf<String?>(null)
    var done by mutableStateOf<String?>(null)
    val isBusy get() = isChecking || job != null
}

private const val NO_FILES = "There is no app for saving files on this phone"

@Composable
fun BackupScreen(vault: OpenVault, saveAs: SaveAs, onBack: () -> Unit) {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    val master = rememberMasterPassword()
    val own = remember { NewPassword() }
    var hasOwn by remember { mutableStateOf(false) }
    val writing = remember { Writing() }
    val isReady = master.canTry && (!hasOwn || own.isReady) && !writing.isBusy
    DisposableEffect(Unit) { onDispose { saveAs.forget() } }

    fun write(file: Uri) {
        writing.job = scope.launch {
            try {
                val contents = graph.autoLock.during { (if (hasOwn) own.text else master.text).withPassword { graph.backups.write(vault, file, it, isMasterPassword = !hasOwn) } }
                writing.done = contents.counts
                master.text.forget()
                own.forget()
            } catch (e: IOException) {
                writing.problem = e.reason("The backup could not be written there")
            } finally {
                writing.job = null
            }
        }
    }

    fun start() {
        if (!isReady) return
        writing.isChecking = true
        writing.problem = null
        scope.launch {
            val isRight = master.check()
            writing.isChecking = false
            if (isRight && !saveAs.ask("lockfolio-${graph.now().toLocalDate()}.vault", "application/octet-stream", ::write)) writing.problem = NO_FILES
        }
    }

    ScrollingPage("Back up", onBack) {
        val done = writing.done
        if (done != null) {
            Text("Your backup is complete", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Text("It has $done in it. The file was read again to its end, to be sure of that.")
            Text("Keep it somewhere else than on this phone: on a USB stick, on another computer, or in a cloud drive. Without its password nobody can read it, and that is true for you as well.")
            Button(onBack, Modifier.fillMaxWidth()) { Text("Done") }
            return@ScrollingPage
        }
        Text("Everything in your vault goes into one encrypted file. With that file and its password you can restore it all on any phone.")
        MasterPasswordField(master, isEnabled = !writing.isBusy, isLast = !hasOwn, onDone = ::start)
        SwitchRow("Another password for this backup", "Otherwise it opens with your master password", hasOwn) { if (!writing.isBusy) hasOwn = it }
        if (hasOwn) NewPasswordFields(own, "Password of the backup", isEnabled = !writing.isBusy, onDone = ::start)
        writing.problem?.let { Problem(it) }
        Progress(writing, "Writing the backup, and reading it again") { Button(::start, Modifier.fillMaxWidth(), enabled = isReady) { Text("Choose where to save it") } }
        Hint("The app never uploads anything itself. Where the file goes is up to you and to the app that you save it with.")
    }
}

/** Everything as files that any computer can read. It is the way out of this app. */
@Composable
fun ExportScreen(vault: OpenVault, saveAs: SaveAs, onBack: () -> Unit) {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    val master = rememberMasterPassword()
    val writing = remember { Writing() }
    DisposableEffect(Unit) { onDispose { saveAs.forget() } }

    fun write(file: Uri) {
        writing.job = scope.launch {
            try {
                writing.done = graph.autoLock.during { graph.backups.export(vault, file) }.let { count(it.size, "item") }
            } catch (e: IOException) {
                writing.problem = e.reason("The files could not be written there")
            } finally {
                writing.job = null
            }
        }
    }

    fun start() {
        if (!master.canTry || writing.isBusy) return
        writing.isChecking = true
        writing.problem = null
        scope.launch {
            val isRight = master.check()
            master.text.forget()
            writing.isChecking = false
            if (isRight && !saveAs.ask("lockfolio-export-${graph.now().toLocalDate()}.zip", "application/zip", ::write)) writing.problem = NO_FILES
        }
    }

    ScrollingPage("Export everything", onBack) {
        val done = writing.done
        if (done != null) {
            Text("Everything is exported", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Text("There are $done in the file. Delete it as soon as you do not need it any more, and empty the bin after that.")
            Button(onBack, Modifier.fillMaxWidth()) { Text("Done") }
            return@ScrollingPage
        }
        Text("This is not a backup", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        Text("It writes a ZIP with one folder for each item: a text file with every field, the hidden ones too, and all scans. It is there so that you can always leave this app, or print everything.")
        Problem("Nothing in it is encrypted. Whoever gets hold of the file can read all of it, and so can other apps on this phone.")
        MasterPasswordField(master, isEnabled = !writing.isBusy, onDone = ::start)
        writing.problem?.let { Problem(it) }
        Progress(writing, "Writing the files") { Button(::start, Modifier.fillMaxWidth(), enabled = master.canTry) { Text("Export without encryption") } }
    }
}

@Composable
private fun Progress(writing: Writing, text: String, button: @Composable () -> Unit) {
    val job = writing.job
    when {
        writing.isChecking -> Working("Checking the password")
        job != null -> {
            Working(text)
            TextButton({ job.cancel() }) { Text("Stop") }
        }
        else -> button()
    }
}
