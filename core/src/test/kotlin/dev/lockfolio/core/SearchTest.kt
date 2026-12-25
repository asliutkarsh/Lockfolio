package dev.lockfolio.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchTest {
    private val items = listOf(
        item(ItemType.CARD, "Travel card", "bank" to "Crédit Lyonnais", "number" to "4111111111111111") { copy(person = "Asha", tags = listOf("Holiday")) },
        item(ItemType.IDENTITY, "Passport", "number" to "Z-123 4567", "expiry" to "2027-03-14") { copy(person = "Ravi", notes = "Kept in the blue travel folder") },
        item(ItemType.NOTE, "Wi-Fi") { copy(notes = "Die Straße, Küche") },
    )

    private fun find(query: String) = Search(query).of(items).map { it.title }

    @Test fun `titles, people, tags, notes and values are searched`() {
        assertEquals(listOf("Travel card"), find("asha"))
        assertEquals(listOf("Travel card"), find("HOLIDAY"))
        assertEquals(listOf("Passport"), find("blue"))
        assertEquals(listOf("Passport"), find("2027-03"))
        assertEquals(emptyList<String>(), find("driving"))
    }

    @Test fun `a title counts for more than the rest`() = assertEquals(listOf("Travel card", "Passport"), find("travel"))

    @Test fun `every word has to be there, in any order`() {
        assertEquals(listOf("Passport"), find("folder ravi"))
        assertEquals(emptyList<String>(), find("folder asha"))
    }

    @Test fun `accents, capitals and gaps make no difference`() {
        assertEquals(listOf("Travel card"), find("credit"))
        assertEquals(listOf("Wi-Fi"), find("kuche"))
        assertEquals(listOf("Travel card"), find("4111 1111"))
        assertEquals(listOf("Passport"), find("z1234567"))
        assertEquals(listOf("Passport"), find("Z-123"))
    }

    @Test fun `without anything to look for, everything is there`() = assertEquals(3, find("  ").size)
}
