package dev.paperkeep.app.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.paperkeep.app.R
import dev.paperkeep.app.ui.IconAction

/**
 * One step on the way to a vault. The [actions] are at the bottom, where a thumb gets to them, and right above the keyboard while
 * that is open. If a page is too long for the screen, they come after the text. [content] gets to know how high the screen is.
 */
@Composable
fun SetupPage(onBack: (() -> Unit)?, actions: @Composable ColumnScope.() -> Unit = {}, content: @Composable ColumnScope.(Dp) -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        if (onBack != null) IconAction(R.drawable.ic_back, "Back", Modifier.padding(horizontal = 4.dp, vertical = 8.dp), onClick = onBack)
        BoxWithConstraints(Modifier.weight(1f)) {
            val screen = maxHeight
            // On a tablet the button would otherwise be far away from what it is about.
            val height = if (maxWidth < 600.dp) screen else minOf(screen, 720.dp)
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                Column(
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().heightIn(min = height).padding(horizontal = 24.dp),
                ) {
                    Column(Modifier.padding(top = if (onBack == null) 24.dp else 8.dp, bottom = 24.dp), Arrangement.spacedBy(16.dp)) { content(screen) }
                    Column(Modifier.padding(bottom = 16.dp), Arrangement.spacedBy(4.dp), content = actions)
                }
            }
        }
    }
}

/** The size of the [SetupPage] actions. Large text makes them higher. */
val WideButton = Modifier.fillMaxWidth().heightIn(min = 52.dp)

/** What a step is about. */
@Composable
fun SetupTitle(icon: Int, title: String, isWarning: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(if (isWarning) colors.tertiaryContainer else colors.primaryContainer), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(30.dp), tint = if (isWarning) colors.onTertiaryContainer else colors.onPrimaryContainer)
    }
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
}
