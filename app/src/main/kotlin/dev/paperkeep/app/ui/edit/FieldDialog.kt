package dev.paperkeep.app.ui.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.paperkeep.app.ui.SwitchRow
import dev.paperkeep.core.Field
import dev.paperkeep.core.FieldType

/** The kinds that an owner can choose from. The others only make sense in a template. */
private val KINDS = listOf(FieldType.TEXT to "Text", FieldType.NUMBER to "Number", FieldType.PHONE to "Phone", FieldType.DATE to "Date")

/** One of the owner's own fields: what it is called, and what can be done with it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FieldDialog(field: Field?, onDismiss: () -> Unit, onRemove: () -> Unit, onDone: (Field) -> Unit) {
    var new by remember { mutableStateOf(field ?: Field(label = "")) }
    val name = remember { TextFieldState(new.label) }
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (field == null) "Add a field" else "Change this field") },
        text = {
            LaunchedEffect(Unit) { if (field == null) focus.requestFocus() }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name, Modifier.fillMaxWidth().focusRequester(focus), lineLimits = TextFieldLineLimits.SingleLine,
                    label = { Text("Name") }, placeholder = { Text("Member number") }, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KINDS.forEach { (type, name) ->
                        // What is in the field would not fit another kind, so that is only cleared when it has to be.
                        FilterChip(new.type == type, onClick = { new = new.copy(type = type, due = new.due && type == FieldType.DATE, value = if ((type == FieldType.DATE) == (new.type == FieldType.DATE)) new.value else "") }, label = { Text(name) })
                    }
                }
                if (new.type == FieldType.DATE) SwitchRow("Remind me before this date", null, new.due) { new = new.copy(due = it) }
                else SwitchRow("Hide it until I tap it", null, new.secret) { new = new.copy(secret = it) }
            }
        },
        confirmButton = { TextButton({ onDone(new.copy(label = name.text.trim().toString(), secret = new.secret && new.type != FieldType.DATE)) }, enabled = name.text.isNotBlank()) { Text("OK") } },
        dismissButton = {
            if (field != null) TextButton(onRemove, Modifier.padding(end = 8.dp), colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Remove") }
            TextButton(onDismiss) { Text("Cancel") }
        },
    )
}
