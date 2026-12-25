package dev.paperkeep.core

import java.time.DateTimeException
import java.time.LocalDate
import java.time.Period
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** A value the way people write it. What cannot be read as a date is shown as it is. */
val Field.text: String
    get() = try {
        when (type) {
            FieldType.DATE -> LocalDate.parse(value).text
            FieldType.MONTH -> YearMonth.parse(value).format(CARD_MONTH)
            FieldType.PERIOD -> Period.parse(value).text
            FieldType.NUMBER -> if (key == Keys.NUMBER) CardNumber.spaced(value) else value
            else -> value
        }
    } catch (_: DateTimeException) {
        value
    }

/** What a form in another app expects: card numbers without the gaps. */
val Field.textToCopy: String get() = if (type == FieldType.NUMBER) value else text

/** Stands for a value that is hidden. The last four digits of a card stay, to tell one from another. */
val Field.mask: String
    get() = when {
        key == Keys.NUMBER && type == FieldType.NUMBER && value.length > 8 -> "•••• ${value.takeLast(4)}"
        key == Keys.SECURITY_CODE -> "•••"
        // Always the same, or it would tell how long the value is.
        else -> "••••••••"
    }

val LocalDate.text: String get() = format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

val Period.text: String
    get() = listOf(years to "year", months to "month", days to "day").filter { it.first > 0 }
        .joinToString(" ") { (count, unit) -> if (count == 1) "1 $unit" else "$count ${unit}s" }

private val CARD_MONTH = DateTimeFormatter.ofPattern("MM/yy")

/** What an item is called as long as its owner does not say. */
val Item.defaultTitle: String
    get() = when (type) {
        ItemType.IDENTITY -> get("kind")
        ItemType.CARD -> "${get("bank")} ${get(Keys.NETWORK)}"
        ItemType.BANK -> get("bank")
        ItemType.INSURANCE -> get("kind").ifBlank { null }?.let { "$it insurance" } ?: get("insurer")
        ItemType.VEHICLE -> get(Keys.NUMBER)
        ItemType.WARRANTY -> get("product")
        ItemType.NOTE, ItemType.CUSTOM -> notes.trim().lineSequence().first().take(40)
    }.trim().ifEmpty { type.title }

/** A few words that tell an item from others in a list. Nothing in them is hidden elsewhere. */
val Item.summary: String
    get() {
        val detail = when (type) {
            ItemType.IDENTITY -> get("kind")
            ItemType.CARD -> fields.find { it.key == Keys.NUMBER && it.value.isNotBlank() }?.mask.orEmpty()
            ItemType.BANK -> get("bank")
            ItemType.INSURANCE -> get("insurer")
            ItemType.VEHICLE -> get(Keys.NUMBER)
            ItemType.WARRANTY -> get("seller")
            ItemType.NOTE, ItemType.CUSTOM -> ""
        }
        return listOf(person, detail).filter { it.isNotBlank() && !it.equals(title, ignoreCase = true) }.joinToString(" · ").ifEmpty { type.title }
    }

/** An item as a text to read, with everything in it. */
fun Item.toText(): String = buildString {
    appendLine(title)
    appendLine(listOf(type.title, person).filter { it.isNotBlank() }.joinToString(" · "))
    appendLine()
    fields.forEach { appendLine("${it.label}: ${it.text}") }
    dues.filter { due -> fields.none { it.label == due.label } }.forEach { appendLine("${it.label}: ${it.date.text}") }
    if (notes.isNotBlank()) appendLine().appendLine(notes.trim())
    if (tags.isNotEmpty()) appendLine().appendLine("Tags: ${tags.joinToString()}")
}
