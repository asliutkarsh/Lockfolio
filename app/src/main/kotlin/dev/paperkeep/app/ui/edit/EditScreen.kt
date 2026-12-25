package dev.paperkeep.app.ui.edit

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.paperkeep.app.R
import dev.paperkeep.app.capture.Capture
import dev.paperkeep.app.graph
import dev.paperkeep.app.ui.Hint
import dev.paperkeep.app.ui.Navigator
import dev.paperkeep.app.ui.Place
import dev.paperkeep.app.ui.Screen
import dev.paperkeep.app.ui.ScrollingPage
import dev.paperkeep.app.ui.SectionTitle
import dev.paperkeep.app.ui.SwitchRow
import dev.paperkeep.app.ui.people
import dev.paperkeep.app.ui.reason
import dev.paperkeep.app.vault.OpenVault
import dev.paperkeep.app.vault.Pages
import dev.paperkeep.core.Field
import dev.paperkeep.core.FieldType
import dev.paperkeep.core.Item
import dev.paperkeep.core.ItemType
import dev.paperkeep.core.Keys
import dev.paperkeep.core.defaultTitle
import dev.paperkeep.core.dues
import dev.paperkeep.core.isWorthSaving
import dev.paperkeep.core.template
import dev.paperkeep.core.text
import java.io.IOException
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch

/** Fills in an item, a new one or one that is there already. */
@Composable
fun EditScreen(vault: OpenVault, id: String, pages: Pages, capture: Capture, navigator: Navigator) {
    val graph = LocalContext.current.graph
    val form = remember {
        val start = vault.drafts.value[id] ?: vault[id]
        val hidden = if (graph.settings.settings.value.securityCodes) emptySet() else setOf(Keys.SECURITY_CODE)
        start?.let { Form(vault, it, hidden, onChange = graph.autoLock::touched) }
    }
    if (form == null) {
        LaunchedEffect(Unit) { navigator.leave(id) }
        return
    }

    val saved = remember { vault[id] }
    // Once it is saved there is no draft any more, and the screen goes away with what was there last.
    val scans by remember { vault.drafts.mapNotNull { it[id]?.scans } }.collectAsStateWithLifecycle(remember { vault.drafts.value[id]?.scans.orEmpty() })
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var isBusy by remember { mutableStateOf(false) }
    var isLeaving by remember { mutableStateOf(false) }
    var isFinishing by remember { mutableStateOf(false) }
    val item = form.item
    val isChanged = item.copy(scans = scans).isWorthSaving(saved) || form.tag.isNotBlank()

    fun leave(finish: suspend () -> Unit, then: () -> Unit) {
        // Two quick taps are still one.
        if (isFinishing) return
        isFinishing = true
        isLeaving = false
        scope.launch {
            try {
                finish()
                then()
            } catch (e: IOException) {
                isFinishing = false
                snackbar.showSnackbar(e.reason("This could not be saved"))
            }
        }
    }

    // A new item then shows what has become of it. One that was there already is still open below this.
    fun save() = leave(form::save) { if (saved == null) navigator.replace(Screen(Place.ITEM, id)) else navigator.back() }

    BackHandler(enabled = isChanged) { isLeaving = true }

    ScrollingPage(
        title = if (saved != null) "Edit" else "New ${if (item.type == ItemType.CUSTOM) "item" else item.type.title.lowercase()}",
        onBack = { if (isChanged) isLeaving = true else navigator.back() },
        snackbar = snackbar,
        isClose = true,
        actions = { TextButton(::save, enabled = isChanged && !isBusy) { Text("Save") } },
    ) {
        ScanStrip(vault, id, scans, pages, capture, isBusy, onBusy = { isBusy = it }, onView = { navigator.open(Screen(Place.SCANS, id, it.id)) })
        OutlinedTextField(
            item.title, { form.change { copy(title = it) } }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Title") },
            placeholder = { Text(item.defaultTitle) },
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
        )
        if (item.type == ItemType.NOTE) Notes(form)
        Fields(form)
        About(vault, form)
        if (item.type != ItemType.NOTE) Notes(form)
        Reminders(form)
        SwitchRow("Favourite", "Keeps it at the top of the home screen", item.favourite) { form.change { copy(favourite = it) } }
    }

    if (isLeaving) {
        AlertDialog(
            onDismissRequest = { isLeaving = false },
            title = { Text(if (saved == null) "Save this item?" else "Save your changes?") },
            confirmButton = { TextButton(::save, enabled = !isBusy) { Text("Save") } },
            dismissButton = {
                TextButton({ leave(form::discard, navigator::back) }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Discard") }
                TextButton({ isLeaving = false }) { Text("Keep editing") }
            },
        )
    }
}

/** The fields of the template, and then the owner's own. */
@Composable
private fun Fields(form: Form) {
    val item = form.item
    val slots = item.type.template.slots.associateBy { it.key }
    var changing by remember { mutableStateOf<Int?>(null) }
    item.fields.forEachIndexed { i, field ->
        FieldEditor(field, slots[field.key]?.suggestions.orEmpty(), onMore = if (field.key == null) ({ changing = i }) else null) { form.setValue(i, it) }
        if (field.key == Keys.WARRANTY) WarrantyEnd(item)
    }
    TextButton({ changing = item.fields.size }) {
        Icon(painterResource(R.drawable.ic_add), contentDescription = null, Modifier.padding(end = 8.dp).size(20.dp))
        Text("Add a field")
    }
    changing?.let { index ->
        FieldDialog(
            item.fields.getOrNull(index),
            onDismiss = { changing = null },
            onRemove = { changing = null; form.removeField(index) },
            onDone = { changing = null; form.setField(index, it) },
        )
    }
}

@Composable
private fun WarrantyEnd(item: Item) {
    val warranty = item.fields.find { it.type == FieldType.PERIOD && it.value.isNotEmpty() } ?: return
    val end = item.dues.find { it.label.startsWith(warranty.label) }
    Hint(if (end != null) "${end.label} on ${end.date.text}" else "Fill in the purchase date as well, to see when it ends.", Modifier.padding(horizontal = 16.dp))
}

/** Whose it is, and the tags. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun About(vault: OpenVault, form: Form) {
    val item = form.item
    val others = remember { vault.items.value.filter { it.id != item.id } }
    val people = remember { others.people() }
    SectionTitle("To find it again")
    FieldEditor(Field(label = "Person", value = item.person), people) { form.change { copy(person = it) } }
    if (item.tags.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item.tags.forEach { tag ->
                InputChip(
                    selected = false, onClick = { form.change { copy(tags = tags - tag) } }, label = { Text(tag) },
                    trailingIcon = { Icon(painterResource(R.drawable.ic_close), contentDescription = "Remove the tag", Modifier.size(18.dp)) },
                )
            }
        }
    }
    OutlinedTextField(
        form.tag, form::typeTag, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(if (item.tags.isEmpty()) "Tags" else "Another tag") },
        placeholder = { Text("travel, car, kids") },
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (form.tag.isBlank()) defaultKeyboardAction(ImeAction.Done) else form.addTag() }),
    )
    val known = remember(item.tags) { others.flatMap { it.tags }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.filter { it !in item.tags }.take(6) }
    if (known.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { known.forEach { SuggestionChip({ form.addTag(it) }, label = { Text(it) }) } }
}

@Composable
private fun Notes(form: Form) {
    OutlinedTextField(
        form.item.notes, { form.change { copy(notes = it) } }, Modifier.fillMaxWidth(),
        label = { Text(if (form.item.type == ItemType.NOTE) "Note" else "Notes") },
        minLines = if (form.item.type == ItemType.NOTE) 8 else 3,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
    )
}

/** Only for items that have a date to remind of. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Reminders(form: Form) {
    val item = form.item
    if (item.fields.none { it.due }) return
    SectionTitle("Remind me before it expires")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (REMIND_CHOICES + item.remindDays).distinct().sortedDescending().forEach { days ->
            val isOn = days in item.remindDays
            FilterChip(
                isOn, onClick = { form.change { copy(remindDays = if (isOn) remindDays - days else (remindDays + days).sortedDescending()) } },
                label = { Text(if (days == 1) "1 day" else "$days days") },
                leadingIcon = if (isOn) ({ Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(18.dp)) }) else null,
            )
        }
    }
    if (item.remindDays.isEmpty()) Hint("There will be no reminder for this item.")
}

private val REMIND_CHOICES = listOf(90, 60, 30, 14, 7, 1)
