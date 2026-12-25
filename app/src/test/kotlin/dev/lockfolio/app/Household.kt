package dev.lockfolio.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import dev.lockfolio.app.vault.OpenVault
import dev.lockfolio.core.Field
import dev.lockfolio.core.Item
import dev.lockfolio.core.ItemType
import dev.lockfolio.core.item
import java.io.ByteArrayOutputStream

/** The papers of people who do not exist, for the tests of the screens and for the pictures in the README. */
object Household {
    val passport = item(
        ItemType.IDENTITY, "Asha's passport", "kind" to "Passport", "number" to "Z1234567", "name" to "ASHA EXAMPLE", "issued" to "2021-08-15", "expiry" to "2031-08-14", "authority" to "Passport Office",
    ) { copy(person = "Asha", tags = listOf("travel"), favourite = true, notes = "In the blue folder, together with the visa.") }
    val licence = item(ItemType.IDENTITY, "Ravi's licence", "kind" to "Driving licence", "number" to "EXAMP 801154 RX9", "expiry" to "2027-01-17") { copy(person = "Ravi", tags = listOf("car")) }
    val card = item(
        ItemType.CARD, "Everyday card", "bank" to "Example Bank", "number" to "4111111111111111", "network" to "Visa", "name" to "ASHA EXAMPLE", "expiry" to "2028-08", "helpline" to "020 7946 0123",
    ) { copy(person = "Asha", favourite = true, fields = fields + Field(label = "Card PIN hint", value = "The usual", secret = true)) }
    val savings = item(ItemType.BANK, "Savings", "bank" to "Example Bank", "holder" to "Asha Example", "number" to "00123456789", "branch" to "EXAM0001234", "kind" to "Savings") { copy(person = "Asha") }
    val health = item(
        ItemType.INSURANCE, "Family health cover", "insurer" to "Example Life", "number" to "HC-2026-0815", "kind" to "Health", "people" to "Asha, Ravi", "premium" to "1,240 a year", "renewal" to "2026-12-30", "helpline" to "020 7946 0456",
    ) { copy(tags = listOf("family")) }
    val car = item(ItemType.VEHICLE, "The blue car", "number" to "EX26 AMP", "insured" to "2027-04-02", "emissions" to "2027-01-09") { copy(tags = listOf("car")) }
    val fridge = item(ItemType.WARRANTY, "Fridge", "product" to "Cool 300", "seller" to "Example Store", "price" to "549.00", "bought" to "2025-02-03", "warranty" to "P2Y")
    val note = item(ItemType.NOTE, "Wi-Fi at the cabin") { copy(notes = "Network: cabin-guest\nThe router is in the attic, behind the boxes.") }
    val all = listOf(passport, licence, card, savings, health, car, fridge, note)

    suspend fun moveInto(vault: OpenVault) {
        all.forEach { item ->
            vault.keep(item)
            pictures(item).forEach { picture -> vault.addScan(item.id, "image/jpeg") { picture.inputStream() } }
            vault.save(item)
        }
    }

    /** What the camera app would leave in the gallery. */
    fun photo(): ByteArray = letter("Registration certificate")

    private fun pictures(item: Item): List<ByteArray> = when (item) {
        passport -> listOf(plastic("PASSPORT", "ASHA EXAMPLE", 0xFF22406F), plastic("VISA", "SPECIMEN", 0xFF5E7A9E))
        licence -> listOf(plastic("DRIVING LICENCE", "RAVI EXAMPLE", 0xFFB4637A))
        health -> listOf(letter("Health insurance policy"))
        fridge -> listOf(letter("Receipt"))
        else -> emptyList()
    }

    /** Something the size of a card. */
    private fun plastic(title: String, name: String, colour: Long) = jpeg(860, 540) { canvas, paint ->
        canvas.drawColor(Color.rgb(226, 222, 214))
        paint.color = colour.toInt()
        canvas.drawRoundRect(30f, 30f, 830f, 510f, 36f, 36f, paint)
        paint.color = Color.argb(60, 255, 255, 255)
        canvas.drawRoundRect(70f, 150f, 290f, 420f, 16f, 16f, paint)
        canvas.drawCircle(180f, 250f, 55f, paint)
        paint.color = Color.WHITE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 46f
        canvas.drawText(title, 70f, 105f, paint)
        paint.textSize = 38f
        canvas.drawText(name, 330f, 210f, paint)
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 28f
        listOf("SPECIMEN", "No. 0000 0000", "Not a real document").forEachIndexed { i, line -> canvas.drawText(line, 330f, 270f + 48 * i, paint) }
    }

    /** A page of paper. */
    private fun letter(title: String) = jpeg(1000, 1414) { canvas, paint ->
        canvas.drawColor(Color.WHITE)
        paint.color = Color.rgb(29, 91, 75)
        canvas.drawRect(0f, 0f, 1000f, 26f, paint)
        paint.color = Color.rgb(22, 32, 28)
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 54f
        canvas.drawText(title, 90f, 170f, paint)
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 30f
        canvas.drawText("Specimen. This is not a real document.", 90f, 230f, paint)
        paint.color = Color.rgb(205, 212, 208)
        repeat(22) { i -> canvas.drawRoundRect(90f, 320f + 44 * i, if (i % 5 == 4) 560f else 900f, 336f + 44 * i, 8f, 8f, paint) }
    }

    private fun jpeg(width: Int, height: Int, draw: (Canvas, Paint) -> Unit): ByteArray {
        val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        draw(Canvas(picture), Paint(Paint.ANTI_ALIAS_FLAG))
        return ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }
}
