package dev.lockfolio.core

import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class TextsTest {
    private val before = Locale.getDefault()
    @Before fun english() = Locale.setDefault(Locale.UK)
    @After fun restore() = Locale.setDefault(before)

    @Test fun `values are shown the way people write them`() {
        fun text(type: FieldType, value: String, key: String? = null) = Field(key, "x", type, value).text
        assertEquals("14 Mar 2027", text(FieldType.DATE, "2027-03-14"))
        assertEquals("03/27", text(FieldType.MONTH, "2027-03"))
        assertEquals("2 years", text(FieldType.PERIOD, "P2Y"))
        assertEquals("1 year 6 months", text(FieldType.PERIOD, "P1Y6M"))
        assertEquals("4111 1111 1111 1111", text(FieldType.NUMBER, "4111111111111111", "number"))
        assertEquals("next spring", text(FieldType.DATE, "next spring"))
    }

    @Test fun `a copied card number has no gaps`() = assertEquals("4111111111111111", Field("number", "x", FieldType.NUMBER, "4111111111111111").textToCopy)

    @Test fun `a mask shows the end of a card number, and nothing of the rest`() {
        assertEquals("•••• 1111", Field("number", "x", FieldType.NUMBER, "4111111111111111").mask)
        assertEquals("••••••••", Field("number", "x", FieldType.NUMBER, "4111").mask)
        assertEquals("•••", Field("code", "x", FieldType.NUMBER, "1234").mask)
        assertEquals("••••••••", Field("number", "x", FieldType.TEXT, "Z1").mask)
    }

    @Test fun `an item as a text has everything in it`() {
        val fridge = item(ItemType.WARRANTY, "Fridge", "product" to "Cool 300", "bought" to "2026-01-31", "warranty" to "P1M") { copy(person = "Asha", notes = "Upstairs\n", tags = listOf("home", "big")) }
        assertEquals(
            """
            Fridge
            Warranty or receipt · Asha

            Product: Cool 300
            Purchase date: 31 Jan 2026
            Warranty: 1 month
            Warranty ends: 28 Feb 2026

            Upstairs

            Tags: home, big

            """.trimIndent(),
            fridge.toText(),
        )
    }

    @Test fun `an item without a title gets one from what was filled in`() {
        fun title(type: ItemType, vararg values: Pair<String, String>, notes: String = "") = item(type, "", *values) { copy(notes = notes) }.defaultTitle
        assertEquals("Driving licence", title(ItemType.IDENTITY, "kind" to "Driving licence"))
        assertEquals("Example Bank Visa", title(ItemType.CARD, "bank" to "Example Bank", "network" to "Visa"))
        assertEquals("Visa", title(ItemType.CARD, "network" to "Visa"))
        assertEquals("Health insurance", title(ItemType.INSURANCE, "insurer" to "Example Life", "kind" to "Health"))
        assertEquals("Example Life", title(ItemType.INSURANCE, "insurer" to "Example Life"))
        assertEquals("Wi-Fi at the cabin", title(ItemType.NOTE, notes = "\nWi-Fi at the cabin\nThe router is in the attic"))
        assertEquals("Vehicle", title(ItemType.VEHICLE))
    }

    @Test fun `a list tells items apart without giving anything away`() {
        val card = item(ItemType.CARD, "Everyday card", "number" to "4111111111111111") { copy(person = "Asha") }
        assertEquals("Asha · •••• 1111", card.summary)
        assertEquals("Not twice the same", "Asha", item(ItemType.IDENTITY, "Passport", "kind" to "Passport", "number" to "Z1234567") { copy(person = "Asha") }.summary)
        assertEquals("Identity document", item(ItemType.IDENTITY, "Passport", "number" to "Z1234567").summary)
    }
}
