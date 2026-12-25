package dev.paperkeep.core

import java.time.DateTimeException
import java.time.LocalDate
import java.time.Period
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit.DAYS
import kotlin.time.Instant
import kotlin.time.toJavaInstant

/** The day on which something happened, for somebody in that place. */
fun Instant.day(zone: ZoneId): LocalDate = toJavaInstant().atZone(zone).toLocalDate()

/** A day on which something ends, and what the owner calls it. */
data class Due(val label: String, val date: LocalDate) {
    fun daysLeft(today: LocalDate): Int = DAYS.between(today, date).toInt()
}

/** Everything in an item that ends on some day, the nearest first. */
val Item.dues: List<Due>
    get() = fields.filter { it.due }
        .mapNotNull { field -> lastDay(field)?.let { Due(if (field.type == FieldType.PERIOD) "${field.label} ends" else field.label, it) } }
        .sortedBy { it.date }

/** The last day that a date, a month or a length of time stands for. Null when there is nothing in the field, or something else. */
fun Item.lastDay(field: Field): LocalDate? = parsing {
    when (field.type) {
        FieldType.DATE -> LocalDate.parse(field.value)
        // A card is good until the month that is printed on it is over.
        FieldType.MONTH -> YearMonth.parse(field.value).atEndOfMonth()
        FieldType.PERIOD -> LocalDate.parse(get(Keys.BOUGHT)) + Period.parse(field.value)
        else -> null
    }
}

private inline fun <T> parsing(block: () -> T): T? = try {
    block()
} catch (_: DateTimeException) {
    null
}

/** An item with a date that is near. */
data class Expiring(val item: Item, val due: Due, val daysLeft: Int)

/**
 * What to show as expiring soon, the most urgent first. How early something gets here follows from when the owner wants
 * to hear of it. What is long over goes away again.
 */
fun List<Item>.expiringSoon(today: LocalDate): List<Expiring> = flatMap { item ->
    val from = item.remindDays.maxOrNull() ?: return@flatMap emptyList()
    item.dues.map { Expiring(item, it, it.daysLeft(today)) }.filter { it.daysLeft in -DAYS_PAST..from }
}.sortedBy { it.daysLeft }

internal const val DAYS_PAST = 30
