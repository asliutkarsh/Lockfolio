package dev.paperkeep.app.ui

import android.database.sqlite.SQLiteFullException
import android.system.ErrnoException
import android.system.OsConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.paperkeep.app.R
import dev.paperkeep.core.ItemType
import java.io.IOException

/** On a tablet or a phone lying down, lines would otherwise get too long to read. */
val PAGE_WIDTH = 640.dp

/** A screen that was opened from another one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(
    title: String,
    onBack: () -> Unit,
    snackbar: SnackbarHostState? = null,
    isClose: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { if (isClose) IconAction(R.drawable.ic_close, "Close", onClick = onBack) else IconAction(R.drawable.ic_back, "Back", onClick = onBack) },
                actions = actions,
            )
        },
        snackbarHost = { snackbar?.let { SnackbarHost(it, Modifier.imePadding()) } },
        content = content,
    )
}

/** A page of text and fields that scrolls, and makes room for the keyboard. */
@Composable
fun ScrollingPage(
    title: String,
    onBack: () -> Unit,
    snackbar: SnackbarHostState? = null,
    isClose: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Page(title, onBack, snackbar, isClose, actions) { padding -> ScrollingColumn(Modifier.consumeWindowInsets(padding), padding, content) }
}

@Composable
fun ScrollingColumn(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(), content: @Composable ColumnScope.() -> Unit) {
    Box(modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.widthIn(max = PAGE_WIDTH).fillMaxWidth().padding(padding).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            content = content,
        )
    }
}

@Composable
fun IconAction(icon: Int, label: String, modifier: Modifier = Modifier, tint: Color? = null, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = modifier) {
        if (tint == null) Icon(painterResource(icon), contentDescription = label) else Icon(painterResource(icon), contentDescription = label, tint = tint)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 8.dp).semantics { heading() },
    )
}

/** Something to tap in a list. [mark] is a word about its state. */
@Composable
fun PageRow(title: String, text: String?, modifier: Modifier = Modifier, mark: String? = null, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(vertical = 8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (text != null) Hint(text)
        }
        if (mark != null) Text(mark, Modifier.padding(start = 12.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
    }
}

/** Smaller text that explains something. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier, textAlign: TextAlign? = null) {
    Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = textAlign, style = MaterialTheme.typography.bodyMedium)
}

/** What has gone wrong. A screen reader says it as soon as it appears. */
@Composable
fun Problem(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}

/** What to tell the owner. Android says about a full phone "write failed: ENOSPC", and nobody should have to look that up. */
fun IOException.reason(otherwise: String): String {
    val isFull = generateSequence<Throwable>(this) { it.cause }.any { it is SQLiteFullException || it is ErrnoException && it.errno == OsConstants.ENOSPC }
    return if (isFull) "There is no space left on this phone. Make some, and try again." else message ?: otherwise
}

/** A sheet of paper that holds things which belong together. */
@Composable
fun Sheet(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        content = content,
    )
}

/** Something the owner should know about, with up to two things to do. */
@Composable
fun Banner(
    icon: Int,
    text: String,
    action: String?,
    modifier: Modifier = Modifier,
    secondAction: String? = null,
    onSecondAction: () -> Unit = {},
    onAction: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = if (action == null) 14.dp else 4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(end = 8.dp)) {
                Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
            Row(Modifier.align(Alignment.End)) {
                val buttons = ButtonDefaults.textButtonColors(contentColor = colors.onTertiaryContainer)
                if (secondAction != null) TextButton(onSecondAction, colors = buttons) { Text(secondAction) }
                if (action != null) TextButton(onAction, colors = buttons) { Text(action) }
            }
        }
    }
}

/** The sign of a type of item, on its own colour. */
@Composable
fun TypeIcon(type: ItemType, size: Dp = 40.dp) {
    val tint = type.tint
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(tint.paper), contentAlignment = Alignment.Center) {
        Icon(painterResource(type.icon), contentDescription = null, Modifier.size(size * 0.58f), tint = tint.ink)
    }
}

/** A question before something that cannot be undone, or that has consequences. */
@Composable
fun Question(
    title: String,
    text: String?,
    action: String,
    onDismiss: () -> Unit,
    isEnabled: Boolean = true,
    isDangerous: Boolean = false,
    content: (@Composable () -> Unit)? = null,
    onAction: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                text?.let { Text(it) }
                content?.invoke()
            }
        },
        confirmButton = {
            TextButton(onAction, enabled = isEnabled, colors = if (isDangerous) ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error) else ButtonDefaults.textButtonColors()) { Text(action) }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

/** While something takes a moment. */
@Composable
fun Working(text: String, modifier: Modifier = Modifier) {
    Row(modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Something to switch on or off. The whole row does it. */
@Composable
fun SwitchRow(title: String, text: String?, isOn: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().toggleable(isOn, role = Role.Switch, onValueChange = onChange).heightIn(min = 56.dp).padding(vertical = 8.dp),
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (text != null) Hint(text)
        }
        Switch(isOn, onCheckedChange = null)
    }
}
