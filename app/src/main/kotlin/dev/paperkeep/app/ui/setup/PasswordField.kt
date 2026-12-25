package dev.paperkeep.app.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.paperkeep.app.R
import dev.paperkeep.app.ui.IconAction
import dev.paperkeep.app.ui.Problem
import dev.paperkeep.core.vault.Password
import dev.paperkeep.core.vault.Strength
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

/** Lends out what was typed as a password, and wipes that copy afterwards. */
suspend fun <T> TextFieldState.withPassword(block: suspend (Password) -> T): T = Password(text).use { block(it) }

/** Also forgets what could be brought back with undo. */
fun TextFieldState.forget() {
    clearText()
    undoState.clearHistory()
}

/** Something that was typed, and must not stay in memory any longer than the screen that remembers it. */
abstract class Typed : RememberObserver {
    abstract fun forget()

    final override fun onRemembered() {}
    final override fun onForgotten() = forget()
    final override fun onAbandoned() = forget()
}

/** Neither Android nor the keyboard gets to keep what is typed in here. */
@Composable
fun PasswordField(state: TextFieldState, label: String, modifier: Modifier = Modifier, problem: String? = null, isEnabled: Boolean = true, isLast: Boolean = true, onDone: () -> Unit = {}) {
    var isVisible by remember { mutableStateOf(false) }
    // Compose would tell accessibility services what is behind the dots, unlike the password fields of Android itself.
    val told = Modifier.semantics { if (!isVisible) editableText = AnnotatedString("•".repeat(state.text.length)) }
    OutlinedSecureTextField(
        state = state,
        modifier = modifier.fillMaxWidth().then(told),
        enabled = isEnabled,
        label = { Text(label) },
        isError = problem != null,
        supportingText = problem?.let { { Problem(it) } },
        trailingIcon = { IconAction(if (isVisible) R.drawable.ic_hide else R.drawable.ic_show, if (isVisible) "Hide the password" else "Show the password") { isVisible = !isVisible } },
        textObfuscationMode = if (isVisible) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = if (isLast) ImeAction.Done else ImeAction.Next),
        onKeyboardAction = { default -> if (isLast) onDone() else default() },
    )
}

/** A new password, typed twice. */
@Stable
class NewPassword : Typed() {
    val text = TextFieldState()
    val again = TextFieldState()
    var strength by mutableStateOf(Strength.TOO_SHORT)
        internal set
    val isSame get() = text.text.contentEquals(again.text)
    val isReady get() = text.text.length >= Strength.SHORTEST && isSame

    override fun forget() {
        text.forget()
        again.forget()
    }
}

@Composable
fun NewPasswordFields(password: NewPassword, label: String, isEnabled: Boolean = true, onDone: () -> Unit) {
    LaunchedEffect(password) {
        // Counting guesses is too slow to do it while the keyboard waits.
        snapshotFlow { password.text.text }.collectLatest { password.strength = withContext(Dispatchers.Default) { Strength.of(it) } }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PasswordField(password.text, label, isEnabled = isEnabled, isLast = false)
        if (password.text.text.isNotEmpty()) StrengthMeter(password.strength)
        // Nobody wants to hear that it is wrong while they are still typing.
        val isWrong = password.again.text.length >= password.text.text.length && !password.isSame
        PasswordField(password.again, "The same once more", problem = "This is not the same".takeIf { isWrong }, isEnabled = isEnabled, onDone = { if (password.isReady) onDone() })
    }
}

@Composable
private fun StrengthMeter(strength: Strength) {
    val colors = MaterialTheme.colorScheme
    val color = when (strength) {
        Strength.TOO_SHORT, Strength.WEAK -> colors.error
        Strength.FAIR -> colors.tertiary
        Strength.GOOD, Strength.STRONG -> colors.primary
    }
    val advice = when (strength) {
        Strength.TOO_SHORT -> "Use ${Strength.SHORTEST} characters or more."
        Strength.WEAK -> "A thief could guess this. Four words that have nothing to do with each other are strong, and easy to keep in mind."
        Strength.FAIR -> "One more word would make it a lot stronger."
        Strength.GOOD, Strength.STRONG -> null
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp).clearAndSetSemantics {
            contentDescription = listOfNotNull("Strength: ${strength.title}", advice).joinToString(". ")
            liveRegion = LiveRegionMode.Polite
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(4) { i -> Box(Modifier.weight(1f).height(6.dp).background(if (i < strength.ordinal) color else colors.surfaceVariant, CircleShape)) }
        }
        Text(strength.title, Modifier.padding(top = 6.dp), color = color, style = MaterialTheme.typography.labelLarge)
        if (advice != null) Text(advice, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}
