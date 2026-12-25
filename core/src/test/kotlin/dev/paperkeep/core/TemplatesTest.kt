package dev.paperkeep.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplatesTest {
    @Test fun `a form has every field of the template, and then the owner's own`() {
        val passport = item(ItemType.IDENTITY, "Passport", "number" to "Z123", "expiry" to "2027-03-14") { copy(fields = fields.reversed() + Field(label = "Locker", value = "12")) }
        val form = passport.form()
        assertEquals(listOf("kind", "number", "name", "issued", "expiry", "authority", null), form.map { it.key })
        assertEquals(listOf("", "Z123", "", "", "2027-03-14", "", "12"), form.map { it.value })
    }

    @Test fun `only what was filled in is kept`() {
        val form = item(ItemType.BANK, "Savings").form().map { if (it.key == "bank") it.copy(value = "  Union  ") else it }
        val own = listOf(Field(label = " IFSC ", value = ""), Field(label = "", value = "left without a name"), Field(label = " ", value = " "))
        assertEquals(listOf("Bank" to "Union", "IFSC" to "", "" to "left without a name"), (form + own).filledIn().map { it.label to it.value })
    }

    @Test fun `the security code is left out until it is wanted or already there`() {
        val hidden = setOf(Keys.SECURITY_CODE)
        fun Item.keys(hidden: Set<String>) = form(hidden).map { it.key }
        assertTrue(Keys.SECURITY_CODE !in item(ItemType.CARD, "Visa").keys(hidden))
        assertTrue(Keys.SECURITY_CODE in item(ItemType.CARD, "Visa").keys(emptySet()))
        assertTrue(Keys.SECURITY_CODE in item(ItemType.CARD, "Visa", "code" to "123").keys(hidden))
    }

    @Test fun `what is private on a document is hidden, and what is asked for at a desk is not`() {
        fun secrets(type: ItemType) = type.template.slots.filter { it.secret }.map { it.label }
        assertEquals(listOf("Number"), secrets(ItemType.IDENTITY))
        assertEquals(listOf("Card number", "Security code"), secrets(ItemType.CARD))
        assertEquals(listOf("Account number"), secrets(ItemType.BANK))
        assertEquals(emptyList<String>(), secrets(ItemType.INSURANCE))
    }

    @Test fun `scans are named after what the template expects, and then counted`() {
        fun names(type: ItemType, count: Int) = (1..count).fold(item(type, "x")) { item, i -> item.copy(scans = item.scans + Scan("$i", item.nextScanName(), "image/jpeg", 1)) }.scans.map { it.name }
        assertEquals(listOf("Front", "Back", "Page 3", "Page 4"), names(ItemType.IDENTITY, 4))
        assertEquals(listOf("Page 1", "Page 2"), names(ItemType.CUSTOM, 2))
        val backOnly = item(ItemType.IDENTITY, "x") { copy(scans = listOf(Scan("1", "Back", "image/jpeg", 1))) }
        assertEquals("Front", backOnly.nextScanName())
    }
}
