package dev.paperkeep.app.ui.item

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.paperkeep.app.R
import dev.paperkeep.app.graph
import dev.paperkeep.app.ui.Banner
import dev.paperkeep.app.ui.DaysLeft
import dev.paperkeep.app.ui.Hint
import dev.paperkeep.app.ui.IconAction
import dev.paperkeep.app.ui.Navigator
import dev.paperkeep.app.ui.Place
import dev.paperkeep.app.ui.Question
import dev.paperkeep.app.ui.Screen
import dev.paperkeep.app.ui.ScrollingPage
import dev.paperkeep.app.ui.Sheet
import dev.paperkeep.app.ui.SwitchRow
import dev.paperkeep.app.ui.TypeIcon
import dev.paperkeep.app.ui.Working
import dev.paperkeep.app.ui.reason
import dev.paperkeep.app.ui.rememberNotificationAccess
import dev.paperkeep.app.ui.scan.ScanTile
import dev.paperkeep.app.ui.setup.count
import dev.paperkeep.app.vault.OpenVault
import dev.paperkeep.app.vault.Pages
import dev.paperkeep.core.Field
import dev.paperkeep.core.FieldType
import dev.paperkeep.core.Item
import dev.paperkeep.core.day
import dev.paperkeep.core.expiringSoon
import dev.paperkeep.core.inDays
import dev.paperkeep.core.lastDay
import dev.paperkeep.core.mask
import dev.paperkeep.core.reminders
import dev.paperkeep.core.text
import dev.paperkeep.core.textToCopy
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.time.Instant
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch

/** Everything about one item, to read, to copy and to show. */
@Composable
fun ItemScreen(vault: OpenVault, id: String, pages: Pages, navigator: Navigator, onTag: (String) -> Unit) {
    // Once it is deleted, the screen goes away with what was there last.
    val shown by remember { vault.items.mapNotNull { items -> items.find { it.id == id } } }.collectAsStateWithLifecycle(remember { vault[id] })
    val item = shown
    if (item == null) {
        LaunchedEffect(Unit) { navigator.leave(id) }
        return
    }

    val context = LocalContext.current
    val graph = context.graph
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val today = graph.now().toLocalDate()
    var isSharing by remember { mutableStateOf(false) }
    var isAskingToShare by remember { mutableStateOf(false) }
    var isAskingToDelete by remember { mutableStateOf(false) }

    fun say(text: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(text)
        }
    }

    fun writing(write: suspend () -> Unit) {
        scope.launch {
            try {
                write()
            } catch (e: IOException) {
                say(e.reason("This could not be saved"))
            }
        }
    }

    fun copy(text: String) {
        graph.clipboard.copy(text)
        say("Copied for 30 seconds")
    }

    ScrollingPage(
        title = "", onBack = navigator::back, snackbar = snackbar,
        actions = {
            IconAction(
                if (item.favourite) R.drawable.ic_star_filled else R.drawable.ic_star, if (item.favourite) "Remove from favourites" else "Add to favourites",
                tint = if (item.favourite) MaterialTheme.colorScheme.tertiary else null,
            ) { writing { vault.setFavourite(id, !item.favourite) } }
            IconAction(R.drawable.ic_edit, "Edit") { navigator.open(Screen(Place.EDIT, id)) }
            More(onShare = { isAskingToShare = true }, onDelete = { isAskingToDelete = true })
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TypeIcon(item.type, 56.dp)
            Column {
                Text(item.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                Hint(listOf(item.type.title, item.person).filter { it.isNotBlank() }.joinToString(" · "))
            }
        }
        if (isSharing) Working("Making the PDF")
        listOf(item).expiringSoon(today).forEach { (_, due, daysLeft) -> Banner(R.drawable.ic_calendar, "${due.label}: ${due.date.text}, ${inDays(daysLeft)}", action = null) }
        RemindersOff(item, today)
        if (item.scans.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                item.scans.forEach { scan -> ScanTile(pages, scan, action = "Open") { navigator.open(Screen(Place.SCANS, id, scan.id)) } }
            }
        }
        if (item.fields.isNotEmpty()) {
            Sheet {
                item.fields.forEach { field ->
                    FieldRow(field, item.daysLeft(field, today), onCopy = { copy(field.textToCopy) }) { if (!context.dial(field.value)) say("There is no app for calls") }
                    if (field.type == FieldType.PERIOD) item.lastDay(field)?.let { end -> FieldRow(Field(label = "${field.label} ends", value = end.text), daysLeft(end, today), onCopy = { copy(end.text) }) }
                }
            }
        }
        if (item.notes.isNotBlank()) Sheet { FieldRow(Field(label = "Notes", value = item.notes), onCopy = { copy(item.notes) }) }
        Tags(item.tags, onTag)
        Hint(listOfNotNull("Added ${item.created.text}", "changed ${item.updated.text}".takeIf { item.updated.text != item.created.text }).joinToString(", "), Modifier.padding(top = 8.dp))
    }

    if (isAskingToShare) {
        ShareQuestion(item, onDismiss = { isAskingToShare = false }) { withSecrets ->
            isAskingToShare = false
            isSharing = true
            scope.launch {
                try {
                    val chooser = graph.sharing.item(vault, item, withSecrets)
                    graph.autoLock.expectReturn()
                    context.startActivity(chooser)
                } catch (e: IOException) {
                    say(e.reason("The PDF could not be made"))
                } finally {
                    isSharing = false
                }
            }
        }
    }
    if (isAskingToDelete) {
        val scans = if (item.scans.isEmpty()) "It" else "It and ${count(item.scans.size, "scan")}"
        Question("Delete “${item.title}”?", "$scans will be gone from this phone. Only a backup that you made before still has it.", action = "Delete", onDismiss = { isAskingToDelete = false }, isDangerous = true) {
            isAskingToDelete = false
            writing {
                vault.delete(id)
                navigator.leave(id)
            }
        }
    }
}

@Composable
private fun More(onShare: () -> Unit, onDelete: () -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconAction(R.drawable.ic_more, "More") { isOpen = true }
        DropdownMenu(isOpen, onDismissRequest = { isOpen = false }) {
            DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(painterResource(R.drawable.ic_share), contentDescription = null) }, onClick = { isOpen = false; onShare() })
            DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) }, onClick = { isOpen = false; onDelete() })
        }
    }
}

/** One line of the item. A tap copies it, or shows it first if it is hidden. */
@Composable
private fun FieldRow(field: Field, daysLeft: Int? = null, onCopy: () -> Unit, onCall: () -> Unit = {}) {
    var isShown by remember(field) { mutableStateOf(!field.secret) }
    val isEmpty = field.value.isBlank()
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
            .clickable(enabled = !isEmpty, onClickLabel = if (isShown) "Copy" else "Show", role = Role.Button) { if (isShown) onCopy() else isShown = true }
            .heightIn(min = 60.dp).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(field.label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            Text(if (isEmpty) "–" else if (isShown) field.text else field.mask, style = MaterialTheme.typography.bodyLarge)
        }
        if (isEmpty) return@Row
        if (daysLeft != null) DaysLeft(daysLeft, Modifier.padding(horizontal = 8.dp))
        if (field.type == FieldType.PHONE) IconAction(R.drawable.ic_call, "Call ${field.label}", onClick = onCall)
        if (field.secret) {
            IconAction(if (isShown) R.drawable.ic_hide else R.drawable.ic_show, if (isShown) "Hide ${field.label}" else "Show ${field.label}") { isShown = !isShown }
            IconAction(R.drawable.ic_copy, "Copy ${field.label}", onClick = onCopy)
        } else {
            // The whole line does this already.
            Icon(painterResource(R.drawable.ic_copy), contentDescription = null, Modifier.padding(12.dp).size(20.dp), tint = colors.outline)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tags(tags: List<String>, onTag: (String) -> Unit) {
    if (tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { tags.forEach { tag -> SuggestionChip({ onTag(tag) }, label = { Text(tag) }) } }
}

/** An owner who counts on a reminder has to know that there will be none. */
@Composable
private fun RemindersOff(item: Item, today: LocalDate) {
    val access = rememberNotificationAccess() ?: return
    if (access.isAllowed || remember(item, today) { item.reminders(today).none { it.days.isNotEmpty() } }) return
    Banner(R.drawable.ic_notifications, "Notifications are off for this app, so nothing will remind you.", action = "Turn on", onAction = access::turnOn)
}

@Composable
private fun ShareQuestion(item: Item, onDismiss: () -> Unit, onShare: (withSecrets: Boolean) -> Unit) {
    var withSecrets by remember { mutableStateOf(false) }
    val secrets = item.fields.filter { it.secret && it.value.isNotBlank() }.joinToString { it.label }
    Question(
        "Share a copy of this?", "It becomes a PDF with everything you see here. The PDF is not encrypted: whoever gets it can read it, and so can the app that you send it with.",
        action = "Share", onDismiss = onDismiss,
        content = { if (secrets.isNotEmpty()) SwitchRow("With what is hidden", secrets, withSecrets, Modifier.padding(top = 8.dp)) { withSecrets = it } },
    ) { onShare(withSecrets) }
}

/** Only for dates that are near. Until then, the date itself says more. */
private fun Item.daysLeft(field: Field, today: LocalDate): Int? = if (field.due && field.type != FieldType.PERIOD) lastDay(field)?.let { daysLeft(it, today) } else null

private fun daysLeft(date: LocalDate, today: LocalDate): Int? = ChronoUnit.DAYS.between(today, date).toInt().takeIf { it <= NEAR_DAYS }

private const val NEAR_DAYS = 90

private val Instant.text: String get() = day(ZoneId.systemDefault()).text

/** Opens the phone app with the number in it. The owner may want to read something out from here, so this is not leaving. */
private fun Context.dial(number: String): Boolean = try {
    graph.autoLock.expectReturn()
    startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
    true
} catch (_: ActivityNotFoundException) {
    false
}
