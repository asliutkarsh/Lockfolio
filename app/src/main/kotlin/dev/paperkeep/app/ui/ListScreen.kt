package dev.paperkeep.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.paperkeep.app.R
import dev.paperkeep.app.graph
import dev.paperkeep.app.vault.OpenVault
import dev.paperkeep.core.Search
import dev.paperkeep.core.expiringSoon

/** The items of one type or person, or what a search has found. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(vault: OpenVault, filter: Filter, onFilter: (Filter) -> Unit, onItem: (String) -> Unit, onBack: () -> Unit) {
    val items by vault.items.collectAsStateWithLifecycle()
    val today = LocalContext.current.graph.now().toLocalDate()
    val soon = remember(items, today) { items.expiringSoon(today).groupBy { it.item.id }.mapValues { (_, dates) -> dates.minOf { it.daysLeft } } }
    val shown = remember(items, filter) {
        Search(filter.query).of(items.filter { (filter.type == null || it.type == filter.type) && (filter.person == null || it.person == filter.person) && (filter.tag == null || filter.tag in it.tags) })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { SearchField(filter, onFilter) },
                navigationIcon = { IconAction(R.drawable.ic_back, "Back", onClick = onBack) },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().consumeWindowInsets(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = PAGE_WIDTH).fillMaxWidth(), contentPadding = padding) {
                item(key = "filters") {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Only what there is to choose from. A filter that is on always stays, or nobody could take it off.
                        val types = items.map { it.type }.distinct().sorted()
                        if (types.size > 1 || filter.type != null) Choice("Type", filter.type?.plural, types.map { it.plural }) { chosen -> onFilter(filter.copy(type = types.find { it.plural == chosen })) }
                        val people = items.people().sorted()
                        if (people.isNotEmpty() || filter.person != null) Choice("Person", filter.person, people) { onFilter(filter.copy(person = it)) }
                        val tags = items.flatMap { it.tags }.distinct().sorted()
                        if (tags.isNotEmpty() || filter.tag != null) Choice("Tag", filter.tag, tags) { onFilter(filter.copy(tag = it)) }
                    }
                }
                items(shown, key = { it.id }) { ItemRow(it, soon[it.id], Modifier.animateItem()) { onItem(it.id) } }
                if (shown.isEmpty()) {
                    item(key = "nothing") {
                        Column(Modifier.fillMaxWidth().padding(PaddingValues(horizontal = 32.dp, vertical = 48.dp)), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (filter.query.isBlank()) "There is nothing here" else "Nothing found for “${filter.query.trim()}”", textAlign = TextAlign.Center)
                            if (filter.query.isNotBlank()) Hint("The search looks at titles, people, tags, notes and everything you have typed into the fields. It does not read the scans.", textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(filter: Filter, onFilter: (Filter) -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalFocusManager.current
    LaunchedEffect(Unit) {
        // Coming back from an item, the owner wants to see the list and not the keyboard.
        if (filter.isSearch && filter.query.isEmpty()) focus.requestFocus()
    }
    TextField(
        value = filter.query,
        onValueChange = { onFilter(filter.copy(query = it)) },
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
        placeholder = { Text(if (filter.type == null) "Search" else "Search ${filter.type.plural.lowercase()}", maxLines = 1) },
        trailingIcon = { if (filter.query.isNotEmpty()) IconAction(R.drawable.ic_close, "Clear") { onFilter(filter.copy(query = "")) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard.clearFocus() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

/** A chip that opens a menu. Tapping it again takes the choice back. */
@Composable
private fun Choice(name: String, chosen: String?, options: List<String>, onChoose: (String?) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = chosen != null,
            onClick = { if (chosen == null) isOpen = true else onChoose(null) },
            label = { Text(chosen ?: name) },
            trailingIcon = { Icon(painterResource(if (chosen == null) R.drawable.ic_down else R.drawable.ic_close), contentDescription = if (chosen == null) null else "Remove this filter", Modifier.size(18.dp)) },
        )
        DropdownMenu(isOpen, onDismissRequest = { isOpen = false }) {
            options.forEach { DropdownMenuItem(text = { Text(it) }, onClick = { isOpen = false; onChoose(it) }) }
        }
    }
}
