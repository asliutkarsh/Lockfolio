package dev.paperkeep.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.paperkeep.app.vault.OpenVault
import dev.paperkeep.core.Item
import dev.paperkeep.core.ItemType
import dev.paperkeep.core.inDays
import dev.paperkeep.core.summary
import java.io.IOException

/** What the list shows. A search starts with the keyboard open. */
data class Filter(val query: String = "", val type: ItemType? = null, val person: String? = null, val tag: String? = null, val isSearch: Boolean = false)

/** One item in a list. [daysLeft] is until it expires, if that is soon. */
@Composable
fun ItemRow(item: Item, daysLeft: Int?, modifier: Modifier = Modifier, detail: String = item.summary, onClick: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        TypeIcon(item.type)
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (daysLeft != null) DaysLeft(daysLeft)
    }
}

/** How long something is still good. The words say it all, so nobody has to know what the colour means. */
@Composable
fun DaysLeft(days: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Text(
        if (days < 0) "expired\n${inDays(days)}" else inDays(days),
        modifier,
        color = if (days <= URGENT_DAYS) colors.error else colors.tertiary,
        style = MaterialTheme.typography.labelLarge,
        textAlign = TextAlign.End,
    )
}

const val URGENT_DAYS = 7

/** On a full phone the draft just stays where it is, for everybody to see. */
suspend fun OpenVault.discardIfPossible(draftId: String) {
    try {
        discard(draftId)
    } catch (_: IOException) {
    }
}
