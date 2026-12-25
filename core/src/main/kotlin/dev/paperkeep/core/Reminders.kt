package dev.paperkeep.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit.DAYS
import kotlinx.serialization.Serializable

/**
 * What is kept outside the vault, because notifications come while it is locked. So there is nothing in it but a random
 * id and dates.
 */
@Serializable
data class Reminder(val item: String, val date: String, val days: List<Int>)

/** Items that are due on the same day. [daysLeft] is below zero when the phone was off until it was too late. */
data class Alert(val daysLeft: Int, val items: List<String>)

/** What to remind of. Nothing for a day that is over, or when the owner wants no reminder. */
fun Item.reminders(today: LocalDate): List<Reminder> = if (remindDays.isEmpty()) emptyList() else
    dues.filter { it.date >= today }.map { Reminder(id, it.date.toString(), remindDays) }

/** What has become due since the [last] time that somebody looked. A phone that was off for a while so misses nothing. */
fun List<Reminder>.alerts(last: LocalDate, today: LocalDate): List<Alert> = mapNotNull { reminder ->
    val date = LocalDate.parse(reminder.date)
    val isTime = reminder.days.any { days -> date.minusDays(days.toLong()).let { it > last && it <= today } }
    if (isTime) DAYS.between(today, date).toInt() to reminder.item else null
}.groupBy({ it.first }, { it.second }).map { (daysLeft, items) -> Alert(daysLeft, items.distinct()) }.sortedBy { it.daysLeft }

/** "in 7 days", "tomorrow", "3 days ago". */
fun inDays(days: Int): String = when {
    days == 0 -> "today"
    days == 1 -> "tomorrow"
    days == -1 -> "yesterday"
    days < 0 -> "${-days} days ago"
    else -> "in $days days"
}
