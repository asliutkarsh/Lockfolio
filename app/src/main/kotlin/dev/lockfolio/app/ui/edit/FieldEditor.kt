package dev.lockfolio.app.ui.edit

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.insert
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.lockfolio.app.R
import dev.lockfolio.app.ui.IconAction
import dev.lockfolio.app.ui.PrivateMenu
import dev.lockfolio.app.ui.PrivateWindow
import dev.lockfolio.app.ui.Problem
import dev.lockfolio.core.CardNumber
import dev.lockfolio.core.Field
import dev.lockfolio.core.FieldType
import dev.lockfolio.core.Keys
import dev.lockfolio.core.day
import dev.lockfolio.core.mask
import dev.lockfolio.core.text
import java.time.DateTimeException
import java.time.LocalDate
import java.time.Period
import java.time.YearMonth
import java.time.ZoneOffset
import kotlin.time.Instant

/** Fills in one field. [suggestions] are only offered, and [onMore] is for the owner's own fields, which can be changed themselves. */
@Composable
fun FieldEditor(field: Field, suggestions: List<String>, modifier: Modifier = Modifier, onMore: (() -> Unit)? = null, onValue: (String) -> Unit) {
    val more: (@Composable () -> Unit)? = onMore?.let { { IconAction(R.drawable.ic_more, "Change the field ${field.label}", onClick = it) } }
    when (field.type) {
        FieldType.DATE -> DateEditor(field, modifier, more, onValue)
        FieldType.MONTH -> MonthEditor(field, modifier, onValue)
        FieldType.PERIOD -> PeriodEditor(field, modifier, onValue)
        else -> TextEditor(field, suggestions, modifier, more, onValue)
    }
}

@Composable
private fun TextEditor(field: Field, suggestions: List<String>, modifier: Modifier, more: (@Composable () -> Unit)?, onValue: (String) -> Unit) {
    val isCardNumber = field.key == Keys.NUMBER && field.type == FieldType.NUMBER
    val touches = remember { MutableInteractionSource() }
    val isFocused by touches.collectIsFocusedAsState()
    var isChoosing by remember { mutableStateOf(false) }
    val problem = if (isCardNumber && CardNumber.isRight(field.value) == false) "One of the digits seems to be wrong" else null
    Box(modifier) {
        OutlinedTextField(
            state = rememberText(field.value, onValue),
            modifier = Modifier.fillMaxWidth(),
            label = { Text(field.label) },
            isError = problem != null,
            supportingText = problem?.let { { Problem(it) } },
            trailingIcon = when {
                more != null -> more
                suggestions.isNotEmpty() -> { { IconAction(R.drawable.ic_down, "Suggestions for ${field.label}") { isChoosing = true } } }
                else -> null
            },
            // The owner's own numbers may have anything in them that people write between digits.
            inputTransformation = if (field.key != null && field.type == FieldType.NUMBER) Digits(if (field.key == Keys.SECURITY_CODE) 4 else 19) else null,
            outputTransformation = when {
                field.secret && !isFocused && field.value.isNotEmpty() -> OutputTransformation { replace(0, length, field.mask) }
                isCardNumber -> OutputTransformation { CardNumber.gaps(toString()).filter { it < length }.reversed().forEach { insert(it, " ") } }
                else -> null
            },
            keyboardOptions = KeyboardOptions(
                capitalization = if (field.secret) KeyboardCapitalization.Characters else KeyboardCapitalization.Words,
                autoCorrectEnabled = false,
                keyboardType = when (field.type) {
                    FieldType.NUMBER -> KeyboardType.Number
                    FieldType.PHONE -> KeyboardType.Phone
                    else -> KeyboardType.Text
                },
                imeAction = ImeAction.Next,
            ),
            lineLimits = TextFieldLineLimits.SingleLine,
            interactionSource = touches,
        )
        Box(Modifier.align(Alignment.BottomEnd)) {
            PrivateMenu(isChoosing, onDismiss = { isChoosing = false }) {
                suggestions.forEach { DropdownMenuItem(text = { Text(it) }, onClick = { isChoosing = false; onValue(it) }) }
            }
        }
    }
}

/** What is typed into a field that belongs to somebody else. Unlike rememberTextFieldState, it does not hand the text to Android to store. */
@Composable
private fun rememberText(value: String, onValue: (String) -> Unit): TextFieldState {
    val typing = remember { Typing(value) }
    val send by rememberUpdatedState(onValue)
    LaunchedEffect(value) {
        // This did not come from the keyboard, but from a suggestion, or from the number of a card.
        if (value != typing.sent) {
            typing.sent = value
            typing.state.setTextAndPlaceCursorAtEnd(value)
        }
    }
    LaunchedEffect(typing) {
        snapshotFlow { typing.state.text.toString() }.collect { text ->
            if (text != typing.sent) {
                typing.sent = text
                send(text)
            }
        }
    }
    return typing.state
}

private class Typing(var sent: String) {
    val state = TextFieldState(sent)
}

/** Drops everything else, also from a number that was copied with its gaps. */
private class Digits(private val most: Int) : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        for (i in length - 1 downTo 0) if (!charAt(i).isDigit()) delete(i, i + 1)
        if (length > most) delete(most, length)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateEditor(field: Field, modifier: Modifier, more: (@Composable () -> Unit)?, onValue: (String) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            // It looks like all the others, but opens a dialog instead of the keyboard.
            OutlinedTextField(
                value = field.text, onValueChange = {}, enabled = false, singleLine = true, label = { Text(field.label) },
                trailingIcon = { Icon(painterResource(R.drawable.ic_calendar), contentDescription = null) },
                colors = OutlinedTextFieldDefaults.colors(
                    disabledTextColor = colors.onSurface, disabledBorderColor = colors.outline, disabledLabelColor = colors.onSurfaceVariant, disabledTrailingIconColor = colors.onSurfaceVariant,
                ),
                modifier = Modifier.fillMaxWidth().clearAndSetSemantics { },
            )
            Box(
                Modifier.matchParentSize().padding(top = 8.dp).semantics { contentDescription = "${field.label}, ${field.text.ifEmpty { "empty" }}" }
                    .clickable(onClickLabel = "Choose the date", role = Role.Button) { isOpen = true },
            )
        }
        more?.invoke()
    }
    if (!isOpen) return

    val locale = LocalConfiguration.current.locales[0]
    val state = remember {
        val now = try { LocalDate.parse(field.value) } catch (_: DateTimeException) { null }
        // Most dates here are years away, and those are quicker to type than to find in a calendar.
        DatePickerState(locale, now?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(), yearRange = 1900..2199, initialDisplayMode = DisplayMode.Input)
    }
    DatePickerDialog(
        onDismissRequest = { isOpen = false },
        confirmButton = {
            TextButton({
                isOpen = false
                onValue(state.selectedDateMillis?.let { Instant.fromEpochMilliseconds(it).day(ZoneOffset.UTC).toString() }.orEmpty())
            }) { Text("OK") }
        },
        dismissButton = {
            if (field.value.isNotEmpty()) TextButton({ isOpen = false; onValue("") }) { Text("Clear") }
            TextButton({ isOpen = false }) { Text("Cancel") }
        },
    ) {
        PrivateWindow()
        DatePicker(state, title = { Text(field.label, Modifier.padding(start = 24.dp, top = 16.dp)) })
    }
}

/** The way it is printed on cards: 03/27. */
@Composable
private fun MonthEditor(field: Field, modifier: Modifier, onValue: (String) -> Unit) {
    val month = try { YearMonth.parse(field.value) } catch (_: DateTimeException) { null }
    // Four digits are a month. Fewer are kept as they are, so that nothing disappears while somebody is typing.
    val digits = month?.let { "%02d%02d".format(it.monthValue, it.year % 100) } ?: field.value
    val problem = if (digits.length == 4 && month == null) "This is not a month" else null
    OutlinedTextField(
        state = rememberText(digits) { new -> onValue(if (new.length == 4 && new.take(2).toInt() in 1..12) "20${new.drop(2)}-${new.take(2)}" else new) },
        modifier = modifier.fillMaxWidth(),
        label = { Text(field.label) },
        placeholder = { Text("MM/YY") },
        isError = problem != null,
        supportingText = problem?.let { { Problem(it) } },
        inputTransformation = Digits(4),
        outputTransformation = { if (length > 2) insert(2, "/") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
        lineLimits = TextFieldLineLimits.SingleLine,
    )
}

@Composable
private fun PeriodEditor(field: Field, modifier: Modifier, onValue: (String) -> Unit) {
    val period = try { Period.parse(field.value) } catch (_: DateTimeException) { null }
    var isMonths by remember { mutableStateOf(period != null && period.toTotalMonths() % 12 != 0L) }
    fun value(count: Int) = if (isMonths) "P${count}M" else "P${count}Y"
    val count = period?.toTotalMonths()?.let { if (isMonths) it else it / 12 }?.toString().orEmpty()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = count,
            onValueChange = { typed -> onValue(typed.filter(Char::isDigit).take(3).toIntOrNull()?.takeIf { it > 0 }?.let(::value).orEmpty()) },
            modifier = Modifier.weight(1f),
            label = { Text(field.label) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            singleLine = true,
        )
        SingleChoiceSegmentedButtonRow(Modifier.padding(top = 8.dp)) {
            listOf("Years" to false, "Months" to true).forEachIndexed { i, (label, months) ->
                SegmentedButton(
                    selected = isMonths == months,
                    onClick = {
                        isMonths = months
                        count.toIntOrNull()?.let { onValue(value(it)) }
                    },
                    shape = SegmentedButtonDefaults.itemShape(i, 2),
                ) { Text(label) }
            }
        }
    }
}
