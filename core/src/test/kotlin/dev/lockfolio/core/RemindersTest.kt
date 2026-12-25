package dev.lockfolio.core

import java.time.LocalDate
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RemindersTest {
    private fun day(text: String) = LocalDate.parse(text)
    private val passport = item(ItemType.IDENTITY, "Passport", "number" to "Z1234567", "expiry" to "2027-01-31")

    /** What is said on each day, when somebody looks once a day. */
    private fun List<Reminder>.said(from: String, days: Long, every: Long = 1) = (0..days step every).mapNotNull { i ->
        val today = day(from).plusDays(i)
        alerts(today.minusDays(every), today).takeIf { it.isNotEmpty() }?.let { today.toString() to it.map { alert -> alert.daysLeft } }
    }

    @Test fun `there is a reminder 30, 7 and 1 days before, once each`() {
        val reminders = passport.reminders(day("2026-12-01"))
        assertEquals(listOf("2027-01-01" to listOf(30), "2027-01-24" to listOf(7), "2027-01-30" to listOf(1)), reminders.said("2026-12-01", 90))
    }

    @Test fun `a phone that was off still reminds, with the days that are really left`() {
        val reminders = passport.reminders(day("2026-12-01"))
        assertEquals(listOf(Alert(5, listOf(passport.id))), reminders.alerts(last = day("2026-12-20"), today = day("2027-01-26")))
        assertEquals(listOf(Alert(-2, listOf(passport.id))), reminders.alerts(last = day("2027-01-29"), today = day("2027-02-02")))
        assertEquals(emptyList<Alert>(), reminders.alerts(last = day("2027-01-30"), today = day("2027-02-02")))
    }

    @Test fun `items that are due on the same day are counted together`() {
        val others = listOf("Visa", "Mastercard").map { item(ItemType.CARD, it, "expiry" to "2027-01") }
        val alerts = (others + passport).flatMap { it.reminders(day("2026-12-01")) }.alerts(day("2027-01-23"), day("2027-01-24"))
        assertEquals(listOf(Alert(7, listOf("id-of-Visa", "id-of-Mastercard", "id-of-Passport"))), alerts)
    }

    @Test fun `an item can have its own days, or none`() {
        assertEquals(listOf("2026-12-02" to listOf(60)), passport.copy(remindDays = listOf(60)).reminders(day("2026-12-01")).said("2026-12-01", 90))
        assertEquals(emptyList<Reminder>(), passport.copy(remindDays = emptyList()).reminders(day("2026-12-01")))
    }

    @Test fun `a new item does not remind of days that were over before it was added`() {
        val late = passport.reminders(day("2027-01-20"))
        assertEquals(listOf("2027-01-24" to listOf(7), "2027-01-30" to listOf(1)), late.said("2027-01-20", 30))
        assertEquals("Not today either, as it was typed in just now", emptyList<Alert>(), passport.reminders(day("2027-01-24")).alerts(day("2027-01-01"), day("2027-01-24")))
        assertEquals("Long over", emptyList<Reminder>(), passport.reminders(day("2027-03-20")))
    }

    @Test fun `nothing outside the vault says what an item is`() {
        val stored = Json.encodeToString(passport.reminders(day("2026-12-01")))
        assertEquals("""[{"item":"id-of-Passport","date":"2027-01-31","days":[30,7,1]}]""", stored)
        listOf("Z1234567", "Expiry", "identity").forEach { assertFalse(it in stored) }
    }

    @Test fun `days are said the way people say them`() =
        assertEquals(listOf("3 days ago", "yesterday", "today", "tomorrow", "in 7 days"), listOf(-3, -1, 0, 1, 7).map(::inDays))
}
