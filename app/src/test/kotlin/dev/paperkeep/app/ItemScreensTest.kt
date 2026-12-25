package dev.paperkeep.app

import android.content.ClipboardManager
import android.content.Intent
import androidx.activity.BackEventCompat
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** One item: reading it, filling it in, and its scans. */
class ItemScreensTest : ScreenTest() {
    @Test fun `hidden fields stay hidden until they are tapped, and a tap copies`() {
        moveIn()
        tap("Asha's passport")
        waitFor("Issuing authority")
        assertFalse(isThere("Z1234567"))
        capture("item")
        tap("Number")
        waitFor("Z1234567")
        tap("Number")
        waitFor("Copied for 30 seconds")
        capture("item-copied")
        assertEquals("Z1234567", app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text)
        tapIcon("Hide Number")
        waitUntilGone("Z1234567")

        tapIcon("Remove from favourites")
        until { !vault.open[Household.passport.id]!!.favourite }
        tapIcon("More")
        tap("Share")
        waitFor("Share a copy of this?")
        capture("share")
        tap("Cancel")
        tapIcon("More")
        tap("Delete")
        waitFor("Delete “Asha's passport”?")
        capture("delete")
        tap("Cancel")
        waitUntilGone("Delete “Asha's passport”?")
        assertNotNull(vault.open[Household.passport.id])
        tapIcon("More")
        tap("Delete")
        waitFor("Delete “Asha's passport”?")
        tap("Delete")
        waitFor("Expiring soon")
        assertNull(vault.open[Household.passport.id])
    }

    @Test fun `a helpline is one tap away`() {
        moveIn()
        tap("Everyday card")
        waitFor("Helpline")
        rule.onNodeWithContentDescription("Call Helpline").performScrollTo().performClick()
        rule.waitForIdle()
        val dial = shadowOf(rule.activity).nextStartedActivity
        assertEquals(Intent.ACTION_DIAL, dial.action)
        assertEquals("tel", dial.data!!.scheme)
        assertEquals("020 7946 0123", dial.data!!.schemeSpecificPart)
    }

    @Test fun `every field of a template can be filled in`() {
        moveIn()
        tapIcon("Add")
        waitFor("Warranty or receipt")
        scrollAndTap("Warranty or receipt")
        waitFor("New warranty or receipt")
        type("Product", "Kettle")
        type("Warranty", "18")
        scrollAndTap("Months")
        waitFor("Fill in the purchase date as well, to see when it ends.")
        rule.onNodeWithContentDescription("Purchase date, empty").performScrollTo().performClick()
        waitFor("OK")
        rule.onNode(hasSetTextAction() and hasContentDescription("Date", substring = true)).performTextInput("02012026")
        capture("date")
        tap("OK")
        waitUntilGone("OK")
        capture("form-date")
        waitForPart("Warranty ends on")
        scrollAndTap("Add a field")
        waitFor("Hide it until I tap it")
        rule.onNode(field("Name")).performTextInput("Colour")
        capture("field-new")
        tap("OK")
        waitFor("Colour")
        type("Colour", "Red")
        type("Person", "Ravi")
        type("Tags", "kitchen,")
        waitFor("Another tag")
        scrollAndTap("90 days")
        scrollAndTap("7 days")
        capture("form")
        tap("Save")
        waitForIcon("Edit")
        val kettle = vault.open.items.value.single { it.title == "Kettle" }
        assertEquals("2026-02-01", kettle["bought"])
        assertEquals("P18M", kettle["warranty"])
        assertEquals("Red", kettle.fields.last().value)
        assertEquals("Ravi", kettle.person)
        assertEquals(listOf("kitchen"), kettle.tags)
        assertEquals(listOf(90, 30, 1), kettle.remindDays)
        capture("item-warranty")
    }

    @Test fun `two quick taps count as one`() {
        moveIn()
        tap("Asha's passport")
        waitForIcon("Edit")
        tapIcon("Edit")
        waitFor("Title")
        retype("Title", "Asha's new passport")
        rule.onNodeWithText("Save").performTouchInput { doubleClick() }
        waitForIcon("Edit")
        assertTrue(isThere("Asha's new passport"))
        tapIcon("Edit")
        waitFor("Title")
        rule.onNodeWithContentDescription("Close").performTouchInput { doubleClick() }
        rule.waitForIdle()
        waitForIcon("Edit")
    }

    @Test fun `a back gesture shows what is below, and can still be taken back`() {
        moveIn()
        tap("Asha's passport")
        waitForIcon("Edit")
        assertFalse(isThere("Expiring soon"))
        val back = rule.activity.onBackPressedDispatcher
        fun drag() = rule.runOnUiThread { listOf(0f, 0.5f).forEach { back.dispatchOnBackProgressed(BackEventCompat(0f, 900f, it, BackEventCompat.EDGE_LEFT)) } }
        rule.runOnUiThread { back.dispatchOnBackStarted(BackEventCompat(0f, 900f, 0f, BackEventCompat.EDGE_LEFT)) }
        drag()
        waitFor("Expiring soon")
        rule.runOnUiThread { back.dispatchOnBackCancelled() }
        waitUntilGone("Expiring soon")
        // Taps are ignored while the screens move, and only then.
        tapIcon("Edit")
        waitFor("Title")
        rule.runOnUiThread { back.dispatchOnBackStarted(BackEventCompat(0f, 900f, 0f, BackEventCompat.EDGE_LEFT)) }
        drag()
        rule.runOnUiThread { back.onBackPressed() }
        waitUntilGone("Title")
        tapIcon("Remove from favourites")
        waitForIcon("Add to favourites")
    }

    @Test fun `an interrupted change is still there after unlocking`() {
        moveIn()
        tap("Asha's passport")
        waitForIcon("Edit")
        tapIcon("Edit")
        waitFor("Title")
        capture("edit")
        assertEquals("••••••••", told("Number"))
        retype("Title", "Asha's new passport")
        lock()
        assertFalse(isThere("Asha's new passport"))
        unlock()
        waitFor("Asha's new passport")
        back()
        waitFor("Save your changes?")
        capture("unsaved")
        tap("Keep editing")
        waitUntilGone("Save your changes?")
        back()
        waitFor("Save your changes?")
        tap("Discard")
        waitForIcon("Edit")
        assertTrue(isThere("Asha's passport"))
        assertEquals(emptySet<String>(), vault.open.drafts.value.keys)
    }

    @Test fun `a form that was only looked at leaves nothing behind`() {
        moveIn()
        tapIcon("Add")
        waitFor("Vehicle")
        scrollAndTap("Vehicle")
        waitFor("New vehicle")
        back()
        waitFor("Expiring soon")
        until { vault.open.drafts.value.isEmpty() }
    }

    @Test fun `on a full phone the owner can go on, and is told what is wrong`() {
        moveIn()
        tap("Wi-Fi at the cabin", inList = "Secure notes")
        waitForIcon("Edit")
        tapIcon("Edit")
        waitFor("Title")
        app.fillUp()
        retype("Title", "Notes ".repeat(20_000))
        tap("Save")
        waitFor("There is no space left on this phone. Make some, and try again.")
        assertTrue(isThere("Save"))
        assertEquals("Wi-Fi at the cabin", vault.open[Household.note.id]!!.title)
    }

    private fun tap(text: String, inList: String) {
        scrollAndTap(inList)
        waitFor(text)
        tap(text)
    }

    @Test fun `a photo goes in and gets a name, and the original is not forgotten`() {
        moveIn()
        tap("The blue car")
        waitForIcon("Edit")
        tapIcon("Edit")
        waitFor("Files")
        tap("Files")
        choose(File(app.cacheDir, "letter.txt").apply { writeText("Dear Asha") })
        waitFor("This is neither a picture nor a PDF")

        // There are no Play services here, as on some phones.
        tap("Scan")
        waitFor("There is no scanner on this phone")
        capture("no-scanner")
        tap("Choose photos")
        choose(File(app.cacheDir, "photo.jpg").apply { writeBytes(Household.photo()) })
        waitForPart("the original is still where it was")
        assertFalse(isThere("This is neither a picture nor a PDF"))
        capture("import")
        tap("OK")

        // The first scan of a vehicle is called after what most people begin with.
        tap("Registration certificate")
        tap("Rename")
        retype("Name", "Logbook")
        capture("scan-name")
        tap("Rename")
        waitFor("Logbook")
        tap("Save")
        waitForIcon("Edit")
        val scan = vault.open.items.value.single { it.title == "The blue car" }.scans.single()
        assertEquals("Logbook", scan.name)
        assertArrayEquals(Household.photo(), runBlocking { vault.open.open(scan).use { it.readBytes() } })
    }

    @Test fun `scans open full screen`() {
        moveIn()
        tap("Asha's passport")
        waitFor("Front")
        rule.onNodeWithText("Front").performClick()
        waitFor("1/2")
        until { rule.onAllNodes(hasContentDescription("Front")).fetchSemanticsNodes().isNotEmpty() }
        capture("scan")
        back()
        waitFor("Issuing authority")
    }
}
