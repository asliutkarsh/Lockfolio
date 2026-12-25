package dev.lockfolio.app.ui

import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.lockfolio.app.backup.rememberSaveAs
import dev.lockfolio.app.capture.rememberCapture
import dev.lockfolio.app.graph
import dev.lockfolio.app.ui.setup.FingerprintOffer
import dev.lockfolio.app.ui.setup.LockScreen
import dev.lockfolio.app.ui.setup.Offer
import dev.lockfolio.app.ui.setup.SetupScreen
import dev.lockfolio.app.vault.VaultState

/** Everything there is to see. [wanted] is an item that a notification was about. */
@Composable
fun LockfolioUi(wanted: String?, onOpened: () -> Unit) {
    val graph = LocalContext.current.graph
    // Not only while the app is on the screen, so that locking the vault also takes everything away that was read from it.
    val state by graph.vault.state.collectAsState()
    val navigator = rememberSaveable(saver = Navigator.Saver) { Navigator() }
    // Other apps may still have something for the vault when that is locked, so these two live outside of it.
    val capture = rememberCapture()
    val saveAs = rememberSaveAs()
    var offer by remember { mutableStateOf<Offer?>(null) }
    var isLockedByHand by remember { mutableStateOf(false) }
    LifecycleStartEffect(Unit) { onStopOrDispose { isLockedByHand = false } }

    PrivateKeyboard {
        // It also says which colour goes with the background. Without that, text is black, in the dark as well.
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when (val now = state) {
                VaultState.New -> {
                    LaunchedEffect(Unit) { offer = Offer.NEW_VAULT.takeIf { graph.fingerprintKey.isAvailable } }
                    SetupScreen()
                }
                VaultState.Locked -> LockScreen(isLockedByHand, onNewFingerprint = { isNew -> offer = if (isNew) Offer.NEW_FINGERPRINT else offer.takeIf { it == Offer.NEW_VAULT } })
                is VaultState.Open -> key(now.vault) {
                    LaunchedEffect(wanted) {
                        if (wanted == null) return@LaunchedEffect
                        navigator.restart(if (now.vault[wanted] == null) null else Screen(Place.ITEM, wanted))
                        onOpened()
                    }
                    when (val question = offer) {
                        null -> Screens(now.vault, navigator, capture, saveAs, onLock = {
                            isLockedByHand = true
                            graph.vault.lock()
                        })
                        else -> FingerprintOffer(question, onDone = { offer = null })
                    }
                }
            }
        }
    }
}

/** Asks the keyboard to learn nothing from what is typed in this app, and to keep it out of its history. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun PrivateKeyboard(content: @Composable () -> Unit) {
    InterceptPlatformTextInput(
        interceptor = { request, next ->
            next.startInputMethod(
                PlatformTextInputMethodRequest { info ->
                    request.createInputConnection(info).also { info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING }
                },
            )
        },
        content = content,
    )
}
