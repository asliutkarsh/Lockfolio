package dev.lockfolio.app.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import dev.lockfolio.app.backup.SaveAs
import dev.lockfolio.app.capture.Capture
import dev.lockfolio.app.graph
import dev.lockfolio.app.ui.edit.EditScreen
import dev.lockfolio.app.ui.item.ItemScreen
import dev.lockfolio.app.ui.scan.ScansScreen
import dev.lockfolio.app.ui.settings.BackupScreen
import dev.lockfolio.app.ui.settings.ExportScreen
import dev.lockfolio.app.ui.settings.LicencesScreen
import dev.lockfolio.app.ui.settings.PasswordScreen
import dev.lockfolio.app.ui.settings.RestoreScreen
import dev.lockfolio.app.ui.settings.SettingsScreen
import dev.lockfolio.app.vault.OpenVault
import dev.lockfolio.app.vault.Pages
import dev.lockfolio.core.isWorthSaving
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The screens of the open vault. */
@Composable
fun Screens(vault: OpenVault, navigator: Navigator, capture: Capture, saveAs: SaveAs, onLock: () -> Unit) {
    val graph = LocalContext.current.graph
    val pages = remember(vault) { Pages(vault, graph.plainFiles) }
    // What the owner looks for is as private as what they find, so it is neither in the stack nor stored.
    var filter by remember { mutableStateOf(Filter()) }
    val stack = navigator.stack
    val screen = navigator.screen
    val onBack = navigator::back
    val onList = { new: Filter ->
        filter = new
        navigator.open(Screen(Place.LIST))
    }

    LaunchedEffect(stack) {
        // Somebody who opens a form and leaves it as it was has not begun anything.
        vault.drafts.value.values.filter { draft -> stack.none { it.id == draft.id } && !draft.isWorthSaving(vault[draft.id]) }.forEach { vault.discardIfPossible(it.id) }
    }

    val kept = rememberSaveableStateHolder()
    val known = remember { mutableSetOf<Screen>() }
    LaunchedEffect(stack) {
        (known - stack.toSet()).forEach { kept.removeState(it.toString()) }
        known += stack
    }

    val state = remember { SeekableTransitionState(screen) }
    LaunchedEffect(screen) { state.animateTo(screen) }
    val scope = rememberCoroutineScope()
    val depth = { shown: Screen -> stack.lastIndexOf(shown).let { if (it < 0) stack.size else it } }

    rememberTransition(state, "screens").AnimatedContent(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).ignoreTaps { state.currentState != state.targetState },
        transitionSpec = {
            // The deeper screen moves on top of the other one, which stays put. A back gesture so uncovers what is below.
            val change =
                if (depth(targetState) >= depth(initialState)) fadeIn(tween(200)) + scaleIn(tween(200), 0.96f) togetherWith ExitTransition.KeepUntilTransitionsFinished
                else EnterTransition.None togetherWith fadeOut(tween(100, delayMillis = 150)) + scaleOut(tween(250), 0.85f)
            change.apply { targetContentZIndex = depth(targetState).toFloat() }
        },
    ) { shown ->
        // Before the screen, so that a screen with something to lose can ask first.
        PredictiveBackHandler(enabled = shown == screen && stack.size > 1) { gesture ->
            try {
                gesture.collect { state.seekTo(it.progress, stack[stack.lastIndex - 1]) }
                onBack()
            } catch (e: CancellationException) {
                scope.launch { state.animateTo(screen) }
                throw e
            }
        }
        kept.SaveableStateProvider(shown.toString()) {
            when (shown.place) {
                Place.HOME -> HomeScreen(vault, navigator, onList, onLock)
                Place.LIST -> ListScreen(vault, filter, onFilter = { filter = it }, onItem = { navigator.open(Screen(Place.ITEM, it)) }, onBack)
                Place.ITEM -> ItemScreen(vault, shown.id, pages, navigator, onTag = { onList(Filter(tag = it)) })
                Place.EDIT -> EditScreen(vault, shown.id, pages, capture, navigator)
                Place.SCANS -> ScansScreen(vault, shown.id, shown.scan, pages, onBack)
                Place.SETTINGS -> SettingsScreen(vault, navigator)
                Place.PASSWORD -> PasswordScreen(onBack, onBackup = { navigator.replace(Screen(Place.BACKUP)) })
                Place.BACKUP -> BackupScreen(vault, saveAs, onBack)
                Place.RESTORE -> RestoreScreen(vault, onBack)
                Place.EXPORT -> ExportScreen(vault, saveAs, onBack)
                Place.LICENCES -> LicencesScreen(onBack)
            }
        }
    }
}

/** While one screen gives way to another, neither takes a tap. The second half of a double tap would otherwise go back once more, or copy something. */
private fun Modifier.ignoreTaps(isMoving: () -> Boolean) = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (isMoving()) event.changes.forEach { it.consume() }
        }
    }
}
