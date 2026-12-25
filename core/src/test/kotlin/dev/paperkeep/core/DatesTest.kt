package dev.paperkeep.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class DatesTest {
    private val today = LocalDate.parse("2026-12-25")

    @Test fun `a card is good until its month is over`() {
        assertEquals(listOf(Due("Valid until", LocalDate.parse("2028-02-29"))), item(ItemType.CARD, "Visa", "expiry" to "2028-02").dues)
    }

    @Test fun `the end of a warranty follows from the purchase and the length`() {
        fun end(bought: String, length: String) = item(ItemType.WARRANTY, "Fridge", "bought" to bought, "warranty" to length).dues
        assertEquals(listOf(Due("Warranty ends", LocalDate.parse("2028-12-25"))), end("2026-12-25", "P2Y"))
        assertEquals(listOf(Due("Warranty ends", LocalDate.parse("2027-02-28"))), end("2026-08-31", "P6M"))
        assertEquals("Nothing to count from", emptyList<Due>(), end("", "P2Y"))
        assertEquals("Not a length", emptyList<Due>(), end("2026-12-25", "two years"))
    }

    @Test fun `each date of a vehicle counts, the nearest first`() {
        val car = item(ItemType.VEHICLE, "Car", "registered" to "2035-01-01", "insured" to "2027-01-05", "emissions" to "2026-12-30")
        assertEquals(listOf("Emission test valid until", "Insurance valid until", "Registration valid until"), car.dues.map { it.label })
    }

    @Test fun `the date of issue is not a date to be reminded of, and one of the owner's own can be`() {
        assertEquals(emptyList<Due>(), item(ItemType.IDENTITY, "Passport", "issued" to "2027-01-01").dues)
        val own = item(ItemType.CUSTOM, "Gym") { copy(fields = listOf(Field(label = "Ends", type = FieldType.DATE, value = "2027-01-01", due = true), Field(label = "Began", type = FieldType.DATE, value = "2026-01-01"))) }
        assertEquals(listOf("Ends"), own.dues.map { it.label })
    }

    @Test fun `expiring soon goes by what the owner wants to hear of, and forgets what is long over`() {
        fun policy(title: String, renewal: String, vararg days: Int) = item(ItemType.INSURANCE, title, "renewal" to renewal) { copy(remindDays = days.toList()) }
        val soon = listOf(
            policy("In 31 days", "2027-01-25", 30, 7, 1),
            policy("In 30 days", "2027-01-24", 30, 7, 1),
            policy("In 60 days, told early", "2027-02-23", 90),
            policy("Today", "2026-12-25", 30),
            policy("Yesterday", "2026-12-24", 30),
            policy("Last month", "2026-11-24", 30),
            policy("No reminder", "2026-12-26"),
        ).expiringSoon(today)
        assertEquals(listOf("Yesterday" to -1, "Today" to 0, "In 30 days" to 30, "In 60 days, told early" to 60), soon.map { it.item.title to it.daysLeft })
    }
}
