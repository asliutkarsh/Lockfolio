package dev.lockfolio.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Parcel
import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import dev.lockfolio.app.ui.MainActivity
import kotlin.time.toKotlinInstant
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** The home screen, and finding things from there. */
class HomeScreensTest : ScreenTest() {
    @Test fun `home shows what matters now`() {
        moveIn()
        capture("home")
        assertTrue(isThere("in 5 days"))
        rule.onNodeWithText("Warranties and receipts").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("People").performScrollTo()
        capture("home-further")
        scrollAndTap("Ravi")
        waitFor("Ravi's licence")
        waitUntilGone("Everyday card")
        capture("list-person")
        back()
        waitFor("Expiring soon")
    }

    @Test fun `a backup is good for a month`() {
        moveIn()
        waitForPart("There is no backup yet")
        fun backedUp(days: Long) = graph.settings.change { copy(lastBackup = app.now.minusDays(days).toInstant().toKotlinInstant()) }
        backedUp(days = 30)
        waitUntilGone("Back up now")
        capture("home-backed-up")
        backedUp(days = 31)
        waitForPart("31 days old")
        tap("Back up now")
        waitFor("Another password for this backup")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-night-xhdpi") fun `home and an item in the dark`() {
        moveIn()
        capture("home-dark")
        tap("Everyday card")
        waitFor("Helpline")
        capture("card-dark")
    }

    @Test @Config(qualifiers = "w900dp-h1200dp-notnight-hdpi") fun `a tablet does not get endless lines`() {
        moveIn()
        capture("home-tablet")
    }

    @Test @Config(qualifiers = "w360dp-h640dp-notnight-xhdpi", fontScale = 1.6f) fun `large text still fits`() {
        moveIn()
        capture("home-large-text")
        scrollAndTap("Family health cover")
        waitFor("Claims helpline")
        capture("item-large-text")
    }

    @Test fun `one search looks everywhere`() {
        moveIn()
        tap("Search")
        waitFor("Fridge")
        val search = rule.onNode(hasSetTextAction())
        search.performTextInput("attic")
        waitUntilGone("Everyday card")
        assertTrue("In the notes", isThere("Wi-Fi at the cabin"))
        search.performTextReplacement("exam 1234")
        waitFor("Savings")
        search.performTextReplacement("example")
        waitFor("Everyday card")
        capture("search")
        tap("Type")
        tap("Bank accounts")
        waitUntilGone("Everyday card")
        assertTrue(isThere("Savings"))
        search.performTextReplacement("nothing like that")
        waitForPart("Nothing found")
        capture("search-nothing")
    }

    @Test fun `an unfinished item waits on the home screen`() {
        moveIn()
        tapIcon("Add")
        waitFor("Something else")
        scrollAndTap("Something else")
        waitFor("New item")
        type("Title", "Library card")
        until { vault.open.drafts.value.values.any { it.title == "Library card" } }
        // A notification about something else leads the owner away.
        val intent = Intent(app, MainActivity::class.java).setData(Uri.parse("item:${Household.licence.id}"))
        rule.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(rule.activity, intent) }
        waitFor("Ravi's licence")
        waitForIcon("Edit")
        back()
        waitFor("“Library card” is not saved yet.")
        capture("home-unfinished")
        tap("Continue")
        waitFor("New item")
        assertTrue(isThere("Library card"))
    }

    @Test fun `Android gets nothing to store that is secret, and shows nothing of it`() {
        moveIn()
        assertTrue(rule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        tap("Search")
        waitFor("Fridge")
        rule.onNode(hasSetTextAction()).performTextInput("the blue folder")
        waitUntilGone("Fridge")
        tap("Asha's passport")
        waitForIcon("Edit")
        tapIcon("Edit")
        waitFor("Title")
        rule.onNode(field("Issuing authority")).performScrollTo().performTextReplacement("Very Secret Office")
        until { vault.open.drafts.value.values.any { it["authority"] == "Very Secret Office" } }
        val state = Bundle()
        rule.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(rule.activity, state) }
        val parcel = Parcel.obtain().apply { writeBundle(state) }
        val bytes = parcel.marshall()
        parcel.recycle()
        // Text in a parcel takes two bytes for each letter, from an even place or an odd one.
        val stored = listOf(bytes.toString(Charsets.UTF_8), bytes.toString(Charsets.UTF_16LE), bytes.copyOfRange(1, bytes.size).toString(Charsets.UTF_16LE)).joinToString()
        assertTrue("Where the owner was is in there", "EDIT" in stored)
        listOf("Very Secret Office", "Z1234567", "ASHA EXAMPLE", "blue folder").forEach { assertFalse(it, it in stored) }
    }
}
