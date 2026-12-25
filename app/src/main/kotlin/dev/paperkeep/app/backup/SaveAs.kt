package dev.paperkeep.app.backup

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dev.paperkeep.app.graph
import dev.paperkeep.app.vault.VaultState

/**
 * Asks where to save a file. Android makes an empty one there at once. If nobody is there any more to write into it,
 * because the vault was locked meanwhile, it goes away again. It would look like a backup, and it is none.
 */
class SaveAs(private val context: Context) {
    internal var launch: (NewFile) -> Boolean = { false }
    private var onChosen: ((Uri) -> Unit)? = null

    /** False when nothing on this phone can do that. */
    fun ask(name: String, mime: String, onChosen: (Uri) -> Unit): Boolean {
        this.onChosen = onChosen
        return launch(NewFile(name, mime))
    }

    /** The screen that has asked is gone. */
    fun forget() {
        onChosen = null
    }

    internal fun chosen(file: Uri?) {
        val waiting = onChosen
        onChosen = null
        if (file == null) return
        // The vault may have been locked at this very moment, and the screen that has asked does not know that yet.
        if (waiting != null && context.graph.vault.state.value is VaultState.Open) waiting(file) else deleteFile(context, file)
    }
}

/** This has to live outside the screens of the vault, to notice when the vault is locked. */
@Composable
fun rememberSaveAs(): SaveAs {
    val context = LocalContext.current.applicationContext
    val saveAs = remember { SaveAs(context) }
    val launcher = rememberLauncherForActivityResult(CreateFile, saveAs::chosen)
    saveAs.launch = { context.graph.autoLock.trip { launcher.launch(it) } }
    return saveAs
}

internal class NewFile(val name: String, val mime: String)

/** Android's own contract for this only knows one kind of file. */
private object CreateFile : ActivityResultContract<NewFile, Uri?>() {
    override fun createIntent(context: Context, input: NewFile): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(input.mime).putExtra(Intent.EXTRA_TITLE, input.name)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = intent?.data.takeIf { resultCode == Activity.RESULT_OK }
}

internal fun deleteFile(context: Context, file: Uri) {
    try {
        DocumentsContract.deleteDocument(context.contentResolver, file)
    } catch (_: Exception) {
        // Not every place for files can do that, and each has its own way of saying so.
    }
}
