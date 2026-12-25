package dev.lockfolio.app.capture

import android.app.Activity
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.lockfolio.app.graph
import dev.lockfolio.app.ui.reason
import dev.lockfolio.app.vault.OpenVault
import dev.lockfolio.app.vault.json
import java.io.IOException
import kotlinx.serialization.Serializable

/** Files on their way into the draft of an item. There is nothing secret in where they are. */
@Serializable
data class Arriving(val draftId: String = "", val imports: List<Import> = emptyList())

/**
 * Gets scans, photos and files from other apps. While those are open the vault may be locked, or Android may end this
 * app. So what they give is remembered until it is in the vault.
 */
class Capture(private val context: Context, private val state: ArrivingState) {
    internal var launchScanner: suspend (Activity) -> Boolean = { false }
    internal var launchPhotos: () -> Boolean = { false }
    internal var launchFiles: () -> Boolean = { false }

    val arriving get() = state.value

    /** False when this phone has no scanner. */
    suspend fun scan(activity: Activity, draftId: String): Boolean {
        state.value = Arriving(draftId)
        return launchScanner(activity)
    }

    /** False when nothing on this phone can do that. */
    fun pickPhotos(draftId: String): Boolean {
        state.value = Arriving(draftId)
        return launchPhotos()
    }

    /** The same for files. */
    fun pickFiles(draftId: String): Boolean {
        state.value = Arriving(draftId)
        return launchFiles()
    }

    internal fun arrived(imports: List<Import>) {
        state.value = state.value.copy(imports = state.value.imports + imports)
    }

    /** Takes in what is there for this draft. Gives the reason when something could not be read. */
    suspend fun takeIn(vault: OpenVault, draftId: String): String? {
        var problem: String? = null
        while (true) {
            val import = arriving.takeIf { it.draftId == draftId }?.imports?.firstOrNull() ?: break
            try {
                import.into(vault, draftId, context)
            } catch (e: IOException) {
                problem = e.reason("This file could not be read")
            }
            // Only now, so that locking in between does not lose it.
            state.value = arriving.copy(imports = arriving.imports.drop(1))
        }
        // What waits for another draft is still needed.
        if (arriving.imports.isEmpty()) context.graph.scanner.clear()
        return problem
    }
}

class ArrivingState(value: Arriving) {
    var value by mutableStateOf(value)

    companion object {
        val Saver = Saver<ArrivingState, String>(save = { json.encodeToString(it.value) }, restore = { ArrivingState(json.decodeFromString(it)) })
    }
}

@Composable
fun rememberCapture(): Capture {
    val context = LocalContext.current.applicationContext
    val graph = context.graph
    val state = rememberSaveable(saver = ArrivingState.Saver) { ArrivingState(Arriving()) }
    val capture = remember { Capture(context, state) }
    val scanner = rememberLauncherForActivityResult(StartIntentSenderForResult()) { if (it.resultCode == Activity.RESULT_OK) capture.arrived(graph.scanner.result(it.data)) else graph.scanner.clear() }
    val photos = rememberLauncherForActivityResult(PickMultipleVisualMedia()) { uris -> capture.arrived(uris.map { Import(it.toString()) }) }
    val files = rememberLauncherForActivityResult(OpenMultipleDocuments()) { uris -> capture.arrived(uris.map { Import(it.toString()) }) }
    capture.launchScanner = { activity ->
        graph.scanner.intent(activity)?.let { graph.autoLock.trip { scanner.launch(IntentSenderRequest.Builder(it).build()) } } == true
    }
    capture.launchPhotos = { graph.autoLock.trip { photos.launch(PickVisualMediaRequest(ImageOnly)) } }
    capture.launchFiles = { graph.autoLock.trip { files.launch(arrayOf("application/pdf", "image/*")) } }
    return capture
}
