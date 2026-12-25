package dev.lockfolio.app

import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import dev.lockfolio.app.vault.VaultState
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

class SettingsScreensTest : ScreenTest() {
    @Test fun `settings, from locking to licences`() {
        moveIn()
        tapIcon("Settings")
        waitFor("Unlocking")
        capture("settings")
        tap("Lock the vault")
        waitFor("After 5 minutes")
        capture("settings-lock")
        tap("After 5 minutes")
        waitUntilGone("After 1 minute")
        assertTrue(isThere("After 5 minutes"))
        scrollAndTap("Say which document it is")
        until { graph.settings.settings.value.titlesInNotifications }
        scrollAndTap("Ask for the security code")
        until { graph.settings.settings.value.securityCodes }
        capture("settings-further")
        scrollAndTap("Free and open source. Read the licences")
        waitFor("SQLCipher")
        capture("licences")
        tap("SQLCipher")
        waitForPart("ZETETIC LLC")
        back()
        waitFor("Argon2Kt")
    }

    @Test fun `letting fingerprints in takes the master password`() {
        moveIn()
        app.fingerprint.isAvailable = true
        tapIcon("Settings")
        waitFor("Unlock with your fingerprint")
        tap("Unlock with your fingerprint")
        waitFor("First your master password")
        type("Master password", "wrong")
        tap("Continue")
        waitFor("This is not the right password")
        capture("settings-fingerprint")
        assertFalse(vault.hasFingerprint.value)
    }

    @Test fun `a new fingerprint on the phone does not open the vault, and can be let in again`() {
        moveIn()
        app.fingerprint.isAvailable = true
        runBlocking { vault.addFingerprint(vault.newFingerprintCipher()!!) }
        app.fingerprint.addFinger()
        lock()
        waitForPart("The fingerprints on this phone have changed")
        capture("lock-new-fingerprint")
        unlock()
        waitFor("A fingerprint was added to this phone")
        capture("fingerprint-again")
        tap("Only use the password")
        waitFor("Expiring soon")
        assertFalse(vault.hasFingerprint.value)
    }

    @Test fun `the master password can be changed`() {
        moveIn()
        tapIcon("Settings")
        waitFor("Unlocking")
        tap("Change the master password")
        waitFor("Master password now")
        type("Master password now", "wrong")
        type("New master password", "four words in a row")
        type("The same once more", "four words in a row")
        scrollAndTap("Change the password")
        waitFor("This is not the right password")
        capture("password-change")
        type("Master password now", PASSWORD)
        scrollAndTap("Change the password")
        waitFor("Your master password is changed")
        capture("password-changed")
        lock()
        unlock("four words in a row")
        waitUntilGone("Unlock")
    }

    @Test fun `a backup goes out, and comes back in`() {
        moveIn()
        val file = File(app.cacheDir, "lockfolio.vault")
        tap("Back up now")
        waitFor("Another password for this backup")
        capture("backup")
        type("Master password", "wrong")
        tap("Choose where to save it")
        waitFor("This is not the right password")
        type("Master password", PASSWORD)
        tap("Choose where to save it")
        choose(file)
        waitFor("Your backup is complete")
        capture("backup-done")
        assertTrue(file.length() > 100_000)
        tap("Done")
        waitFor("Expiring soon")
        assertFalse(isThere("Back up now"))

        runBlocking { vault.open.delete(Household.card.id) }
        tapIcon("Settings")
        waitFor("Unlocking")
        scrollAndTap("Restore from a backup")
        waitFor("Choose the file")
        tap("Choose the file")
        choose(file)
        waitFor("Password of the backup")
        type("Password of the backup", "wrong")
        tap("Open the backup")
        waitFor("This password does not open the backup.")
        capture("restore-wrong")
        retype("Password of the backup", PASSWORD)
        tap("Open the backup")
        waitFor("The backup is complete")
        capture("restore")
        tap("Add it to my vault")
        waitFor("The backup is restored")
        capture("restore-done")
        assertTrue(isThere("1 item came back. 7 items did not change."))
        assertNotNull(vault.open[Household.card.id])
    }

    @Test fun `everything can leave the app`() {
        moveIn()
        tapIcon("Settings")
        waitFor("Unlocking")
        scrollAndTap("Export everything")
        waitFor("This is not a backup")
        capture("export")
        type("Master password", PASSWORD)
        rule.onNodeWithText("Export without encryption").performScrollTo()
        tap("Export without encryption")
        val file = File(app.cacheDir, "export.zip")
        choose(file)
        waitFor("Everything is exported")
        assertTrue(file.length() > 100_000)
    }

    @Test fun `nothing gets out of a vault that was locked while the owner chose a place`() {
        app.fingerprint.isAvailable = false
        runBlocking { vault.create(PASSWORD) { it.save(Household.card.copy(scans = emptyList())) } }
        waitForIcon("Settings")
        tapIcon("Settings")
        waitFor("Unlocking")
        scrollAndTap("Export everything")
        waitFor("This is not a backup")
        type("Master password", PASSWORD)
        scrollAndTap("Export without encryption")
        until { shadowOf(rule.activity).peekNextStartedActivityForResult() != null }
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertTrue("The file picker was opened by the app", vault.state.value is VaultState.Open)
        rule.runOnUiThread { vault.lock() }
        // Android makes the file as soon as the owner has chosen a place.
        val file = File(app.cacheDir, "export.zip").apply { createNewFile() }
        choose(file)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitFor("Unlock")
        Thread.sleep(500)
        assertEquals(0, file.length())
    }

    @Test fun `what was on the screen is gone as soon as the vault is locked, even while nobody looks`() {
        moveIn()
        assertTrue("Asha's passport" in textsInMemory())
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertEquals(VaultState.Locked, vault.state.value)
        until { "Unlock" in textsInMemory() }
        assertFalse("Asha's passport" in textsInMemory())
    }

    /** The other functions for this only find what is on the screen. */
    private fun textsInMemory(): List<String> {
        val page = generateSequence(rule.activity.findViewById<View>(android.R.id.content)) { (it as? ViewGroup)?.getChildAt(0) }.firstNotNullOf { it as? ViewRootForTest }
        return page.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false).flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
    }
}
