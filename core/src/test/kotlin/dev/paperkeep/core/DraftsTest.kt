package dev.paperkeep.core

import kotlin.time.Duration.Companion.hours
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftsTest {
    private val passport = item(ItemType.IDENTITY, "Passport", "kind" to "Passport", "expiry" to "2030-01-31") { copy(person = "Asha", tags = listOf("travel")) }

    @Test fun `nothing is lost with a form that was only opened`() {
        assertFalse(item(ItemType.CARD, "").let { it.copy(fields = it.form()) }.isWorthSaving(saved = null))
        assertFalse(passport.copy(fields = passport.form()).isWorthSaving(passport))
        assertFalse("Spaces and the time of a change are nothing", passport.copy(title = " Passport ", updated = passport.updated + 1.hours).isWorthSaving(passport))
    }

    @Test fun `whatever the owner did is worth saving`() {
        val empty = item(ItemType.IDENTITY, "")
        listOf<Item.() -> Item>(
            { copy(title = "Passport") }, { copy(person = "Asha") }, { copy(notes = "Upstairs") }, { copy(tags = listOf("travel")) },
            { copy(fields = form().map { if (it.key == Keys.NUMBER) it.copy(value = "Z1") else it }) },
            { copy(fields = fields + Field(label = "Membership")) },
            { copy(scans = listOf(Scan("1", "Front", "image/jpeg", 1))) },
        ).forEach { change -> assertTrue(empty.change().isWorthSaving(saved = null)) }
        listOf<Item.() -> Item>(
            { copy(title = "") }, { copy(favourite = true) }, { copy(remindDays = listOf(1)) }, { copy(tags = emptyList()) }, { copy(fields = emptyList()) },
        ).forEach { change -> assertTrue(passport.change().isWorthSaving(passport)) }
    }

    @Test fun `a finished item has no empty lines, and always a title`() {
        val card = item(ItemType.CARD, " ", "bank" to " Example Bank ", "network" to "Visa").let { it.copy(fields = it.form(), tags = listOf("daily ", "", "daily")) }
        val finished = card.finished()
        assertEquals("Example Bank Visa", finished.title)
        assertEquals(listOf("Example Bank", "Visa"), finished.fields.map { it.value })
        assertEquals(listOf("daily"), finished.tags)
        assertEquals("My card", card.copy(title = "My card").finished().title)
    }

    @Test fun `the order of the fields makes no difference`() {
        val reversed = passport.copy(fields = passport.fields.reversed())
        assertFalse(reversed.copy(fields = reversed.form()).isWorthSaving(reversed))
        assertEquals(passport.finished(), reversed.finished())
    }
}
