package dev.paperkeep.core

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
}
