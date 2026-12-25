package dev.lockfolio.app

import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.lockfolio.core.vault.Password
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** The first minutes with the app, and getting in again later. */
class SetupScreensTest : ScreenTest() {
    @Test fun `from the first look to the first card`() {
        waitFor("Get started")
        capture("welcome")
        tap("Get started")
        rule.onNodeWithText("Continue").assertIsNotEnabled()
        type("Master password", "password")
        waitForIcon("Strength: Weak")
        capture("password-weak")
        retype("Master password", PASSWORD)
        waitForIcon("Strength: Strong")
        type("The same once more", "correct horse batterx")
        waitFor("This is not the same")
        rule.onNodeWithText("Continue").assertIsNotEnabled()
        retype("The same once more", PASSWORD)
        tap("Continue")
        waitFor("Nobody can reset this password")
        rule.onNodeWithText("Create my vault").assertIsNotEnabled()
        rule.onNode(isToggleable()).performClick()
        capture("warning")
        tap("Create my vault")
        waitFor("Unlock with your fingerprint?")
        capture("fingerprint")
        tap("Not now")
        waitFor("Add your first document")
        capture("home-empty")

        tap("Add a document")
        waitFor("What do you want to add?")
        capture("templates")
        tap("Payment card")
        waitFor("New payment card")
        assertFalse("The security code is not asked for", isThere("Security code"))
        rule.onNodeWithText("Save").assertIsNotEnabled()
        type("Card number", "4111 1111-1111 1112")
        waitFor("One of the digits seems to be wrong")
        rule.onNode(hasText("Visa") and hasSetTextAction()).performScrollTo().assertIsDisplayed()
        capture("card-wrong")
        retype("Card number", "4111111111111111")
        waitUntilGone("One of the digits seems to be wrong")
        type("Bank", "Example Bank")
        type("Valid until", "0828")
        waitFor("08/28")
        tap("Save")
        waitFor("Example Bank Visa")
        val card = vault.open.items.value.single()
        assertEquals("4111111111111111", card["number"])
        assertEquals("2028-08", card["expiry"])
        capture("card-new")
        back()
        waitFor("Browse")
        assertTrue(isThere("There is no backup yet. If you lose this phone, everything in here is lost with it."))
    }

    @Test @Config(qualifiers = "w411dp-h891dp-night-xhdpi") fun `the first minutes in the dark`() {
        waitFor("Get started")
        capture("dark-welcome")
        tap("Get started")
        type("Master password", PASSWORD)
        waitForIcon("Strength: Strong")
        capture("dark-password")
        type("The same once more", PASSWORD)
        tap("Continue")
        waitFor("Nobody can reset this password")
        capture("dark-warning")
        rule.onNode(isToggleable()).performClick()
        tap("Create my vault")
        waitFor("Unlock with your fingerprint?")
        capture("dark-fingerprint")
        lock()
        capture("dark-lock")
    }

    @Test @Config(qualifiers = "w360dp-h640dp-notnight-xhdpi") fun `a small phone shows both ways to begin`() {
        waitFor("Get started")
        rule.onNodeWithText("Get started").assertIsDisplayed()
        rule.onNodeWithText("Restore from a backup").assertIsDisplayed()
        capture("welcome-small")
    }

    @Test @Config(qualifiers = "w360dp-h640dp-notnight-xhdpi", fontScale = 2f) fun `large text does not push the buttons out of reach`() {
        waitFor("Get started")
        capture("welcome-large-text")
        rule.onNodeWithText("Restore from a backup").performScrollTo()
        capture("welcome-large-text-end")
        scrollAndTap("Get started")
        type("Master password", PASSWORD)
        type("The same once more", PASSWORD)
        scrollAndTap("Continue")
        waitFor("Nobody can reset this password")
        rule.onNode(isToggleable()).performScrollTo().performClick()
        scrollAndTap("Create my vault")
        waitFor("Unlock with your fingerprint?")
        capture("fingerprint-large-text")
        scrollAndTap("Not now")
        waitFor("Add your first document")
    }

    @Test fun `as long as a password is hidden, no other app gets to know it`() {
        moveIn()
        lock()
        type("Master password", "correct horse")
        assertEquals("•••••••••••••", told("Master password"))
        tapIcon("Show the password")
        rule.waitForIdle()
        assertEquals("correct horse", told("Master password"))
        tapIcon("Hide the password")
        rule.waitForIdle()
        assertEquals("•••••••••••••", told("Master password"))
    }

    @Test fun `a new phone starts from a backup`() {
        val file = File(app.cacheDir, "lockfolio.vault")
        runBlocking {
            val old = app.onAnotherPhone("old phone")
            old.vault.create(PASSWORD) { Household.moveInto(it) }
            Password(PASSWORD).use { old.backups.write(old.vault.open, Uri.fromFile(file), it, isMasterPassword = true) }
        }
        app.fingerprint.isAvailable = false
        waitFor("Restore from a backup")
        tap("Restore from a backup")
        waitFor("Choose the file")
        tap("Choose the file")
        choose(file)
        waitFor("Password of the backup")
        type("Password of the backup", PASSWORD)
        tap("Open the backup")
        waitFor("Restore everything")
        capture("setup-restore")
        tap("Restore everything")
        waitFor("Expiring soon")
        assertEquals(Household.all.size, vault.open.items.value.size)
        assertFalse("It has a backup already", isThere("Back up now"))
        lock()
        unlock()
        waitFor("Expiring soon")
    }

    @Test fun `wrong passwords cost time`() {
        moveIn()
        lock()
        capture("lock")
        repeat(4) { attempt ->
            unlock("not my password $attempt")
            waitFor("This is not the right password")
            until { graph.vault.attempts.wait().isPositive() || rule.onAllNodes(field("Master password")).fetchSemanticsNodes().isNotEmpty() }
        }
        unlock("not this one either")
        waitForPart("Too many wrong passwords")
        rule.onNodeWithText("Unlock").assertIsNotEnabled()
        capture("lock-wait")
    }
}
