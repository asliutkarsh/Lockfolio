package dev.paperkeep.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.paperkeep.app.R
import dev.paperkeep.app.graph
import dev.paperkeep.app.ui.edit.newItem
import dev.paperkeep.app.vault.OpenVault
import dev.paperkeep.core.Expiring
import dev.paperkeep.core.Item
import dev.paperkeep.core.ItemType
import dev.paperkeep.core.defaultTitle
import dev.paperkeep.core.expiringSoon
import dev.paperkeep.core.isWorthSaving
import dev.paperkeep.core.summary
import dev.paperkeep.core.template
import java.time.Duration
import kotlin.time.toJavaInstant
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vault: OpenVault, navigator: Navigator, onList: (Filter) -> Unit, onLock: () -> Unit) {
    val graph = LocalContext.current.graph
    val items by vault.items.collectAsStateWithLifecycle()
    val allDrafts by vault.drafts.collectAsStateWithLifecycle()
    val drafts = allDrafts.values.filter { it.isWorthSaving(vault[it.id]) }
    val today = graph.now().toLocalDate()
    val soon = remember(items, today) { items.expiringSoon(today) }
    var isAdding by remember { mutableStateOf(false) }
    val onItem = { item: Item -> navigator.open(Screen(Place.ITEM, item.id)) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name), Modifier.semantics { heading() }) },
                actions = {
                    IconAction(R.drawable.ic_lock, "Lock the vault", onClick = onLock)
                    IconAction(R.drawable.ic_settings, "Settings") { navigator.open(Screen(Place.SETTINGS)) }
                },
            )
        },
        floatingActionButton = {
            if (items.isNotEmpty() || drafts.isNotEmpty()) {
                // Its text is not there for screen readers, so the icon says it.
                ExtendedFloatingActionButton(text = { Text("Add") }, icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = "Add") }, onClick = { isAdding = true })
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().consumeWindowInsets(padding).verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.widthIn(max = PAGE_WIDTH).fillMaxWidth().padding(padding).padding(bottom = 96.dp),
            ) {
                val edge = Modifier.padding(horizontal = 16.dp)
                drafts.forEach { draft -> Unfinished(vault, draft, edge) { navigator.open(Screen(Place.EDIT, draft.id)) } }
                if (items.isEmpty()) {
                    if (drafts.isEmpty()) FirstDocument(edge) { isAdding = true }
                    return@Column
                }
                SearchButton(edge) { onList(Filter(isSearch = true)) }
                BackupBanner(edge) { navigator.open(Screen(Place.BACKUP)) }
                if (soon.isNotEmpty()) {
                    SectionTitle("Expiring soon", edge)
                    ExpiringSoon(soon, edge, onItem)
                }
                val favourites = items.filter { it.favourite }
                if (favourites.isNotEmpty()) {
                    SectionTitle("Favourites", edge)
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(favourites, key = { it.id }) { Favourite(it) { onItem(it) } }
                    }
                }
                SectionTitle("Browse", edge)
                Types(items, edge) { onList(Filter(type = it)) }
                People(items, edge) { onList(Filter(person = it)) }
            }
        }
    }

    if (isAdding) {
        TemplateSheet(onDismiss = { isAdding = false }) { type ->
            isAdding = false
            val draft = newItem(type, graph.now())
            vault.keep(draft)
            navigator.open(Screen(Place.EDIT, draft.id))
        }
    }
}

@Composable
private fun FirstDocument(modifier: Modifier, onAdd: () -> Unit) {
    Column(modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { listOf(ItemType.CARD, ItemType.IDENTITY, ItemType.WARRANTY).forEach { TypeIcon(it, 56.dp) } }
        Text("Add your first document", Modifier.padding(top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Hint("Begin with the one you would need first: your passport, your licence, or the health insurance card.", Modifier.padding(horizontal = 16.dp), TextAlign.Center)
        Button(onAdd, Modifier.padding(top = 8.dp)) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null, Modifier.padding(end = 8.dp).size(20.dp))
            Text("Add a document")
        }
    }
}

/** Looks like a search field, and opens the list with a real one. */
@Composable
private fun SearchButton(modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick, modifier.fillMaxWidth().height(52.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(R.drawable.ic_search), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Search", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Losing the phone without a backup is what most likely loses the vault, more than any thief. */
@Composable
private fun BackupBanner(modifier: Modifier, onBackup: () -> Unit) {
    val graph = LocalContext.current.graph
    val settings by graph.settings.settings.collectAsStateWithLifecycle()
    val days = settings.lastBackup?.let { Duration.between(it.toJavaInstant(), graph.now().toInstant()).toDays() }
    val text = when {
        days == null -> "There is no backup yet. If you lose this phone, everything in here is lost with it."
        days > BACKUP_DAYS -> "Your last backup is $days days old."
        else -> return
    }
    Banner(R.drawable.ic_backup, text, action = "Back up now", modifier, onAction = onBackup)
}

private const val BACKUP_DAYS = 30

@Composable
private fun Unfinished(vault: OpenVault, draft: Item, modifier: Modifier, onContinue: () -> Unit) {
    val scope = rememberCoroutineScope()
    val title = draft.title.ifBlank { draft.defaultTitle }
    Banner(
        R.drawable.ic_unfinished, if (vault[draft.id] == null) "“$title” is not saved yet." else "Your changes to “$title” are not saved yet.", action = "Continue", modifier,
        secondAction = "Discard", onSecondAction = { scope.launch { vault.discardIfPossible(draft.id) } }, onAction = onContinue,
    )
}

@Composable
private fun ExpiringSoon(soon: List<Expiring>, modifier: Modifier, onItem: (Item) -> Unit) {
    var isAll by remember { mutableStateOf(false) }
    Sheet(modifier) {
        soon.take(if (isAll) soon.size else FEW).forEach { (item, due, daysLeft) ->
            // The date only needs a name when there are several, as with a car.
            val label = due.label.takeIf { item.type == ItemType.VEHICLE || item.type == ItemType.CUSTOM }
            ItemRow(item, daysLeft, detail = listOfNotNull(label ?: item.summary).joinToString(" · ")) { onItem(item) }
        }
        if (!isAll && soon.size > FEW) {
            Text(
                "Show ${soon.size - FEW} more",
                Modifier.fillMaxWidth().clickable(role = Role.Button) { isAll = true }.padding(16.dp),
                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
            )
        }
    }
}

private const val FEW = 4

@Composable
private fun Favourite(item: Item, onClick: () -> Unit) {
    Card(onClick, Modifier.width(156.dp).height(140.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(14.dp).fillMaxSize()) {
            TypeIcon(item.type)
            Spacer(Modifier.weight(1f))
            Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(item.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Types(items: List<Item>, modifier: Modifier, onType: (ItemType) -> Unit) {
    val counts = items.groupingBy { it.type }.eachCount()
    Sheet(modifier) {
        ItemType.entries.filter { it in counts }.forEach { type ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { onType(type) }.heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                TypeIcon(type)
                Text(type.plural, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text("${counts[type]}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun People(items: List<Item>, modifier: Modifier, onPerson: (String) -> Unit) {
    val people = remember(items) { items.people() }
    if (people.isEmpty()) return
    SectionTitle("People", modifier)
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        people.forEach { person ->
            SuggestionChip({ onPerson(person) }, label = { Text(person) }, icon = { Icon(painterResource(R.drawable.ic_person), contentDescription = null, Modifier.size(18.dp)) })
        }
    }
}

/** Everybody that something belongs to, whoever has the most first. */
fun List<Item>.people(): List<String> = map { it.person }.filter { it.isNotBlank() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemplateSheet(onDismiss: () -> Unit, onType: (ItemType) -> Unit) {
    ModalBottomSheet(onDismiss, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        PrivateWindow()
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Text("What do you want to add?", Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            ItemType.entries.forEach { type ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { onType(type) }.heightIn(min = 60.dp).padding(horizontal = 24.dp, vertical = 8.dp),
                ) {
                    TypeIcon(type)
                    Column {
                        Text(type.title, style = MaterialTheme.typography.bodyLarge)
                        Hint(type.template.hint)
                    }
                }
            }
        }
    }
}
