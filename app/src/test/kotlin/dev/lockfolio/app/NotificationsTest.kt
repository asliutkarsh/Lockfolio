package dev.lockfolio.app

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import dev.lockfolio.app.remind.ReminderWorker
import dev.lockfolio.core.Item
import dev.lockfolio.core.ItemType
import dev.lockfolio.core.item
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class NotificationsTest {
    private val app = TestApp.instance
    private val reminders = app.graph.reminders
    private val today = app.now.toLocalDate()
    private val shown: List<Notification>
        get() = app.getSystemService(NotificationManager::class.java).activeNotifications.sortedBy { it.tag }.map { it.notification }
    private val Notification.title get() = extras.getString(Notification.EXTRA_TITLE)
    private val Notification.text get() = extras.getString(Notification.EXTRA_TEXT)

    private fun expiring(title: String, date: LocalDate): Item = item(ItemType.IDENTITY, title, "expiry" to date.toString())

    private fun days(days: Int) {
        app.now = app.now.plusDays(days.toLong())
    }

    @Before fun allow() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    @Test fun `a notification names nothing, and opens the item`() {
        reminders.update(listOf(expiring("Passport", today.plusDays(8))))
        assertEquals("What the owner has just typed in is no news", 0, shown.size)
        days(1)
        reminders.check()
        val notification = shown.single()
        assertEquals("1 document expires in 7 days", notification.title)
        assertFalse("Passport" in notification.extras.toString() + notification.text)
        assertEquals("item:id-of-Passport", shadowOf(notification.contentIntent).savedIntent.dataString)
        assertFalse("The name is not even in the file", "Passport\"" in File(app.noBackupFilesDir, "reminders.json").readText().replace("id-of-Passport", ""))
    }

    @Test fun `what expires on the same day is one notification`() {
        reminders.update(listOf(expiring("Passport", today.plusDays(8)), expiring("Licence", today.plusDays(8))))
        days(1)
        reminders.check()
        assertEquals("2 documents expire in 7 days", shown.single().title)
        assertNull("There is no one item to open", shadowOf(shown.single().contentIntent).savedIntent.data)
    }

    @Test fun `with the setting on, it says which one, but not on the lock screen`() {
        app.graph.settings.change { copy(titlesInNotifications = true) }
        reminders.update(listOf(expiring("Passport", today.plusDays(2))))
        val stored = File(app.noBackupFilesDir, "reminders.json").readText().replace("id-of-Passport", "")
        assertFalse(stored, "Passport" in stored)
        days(1)
        reminders.check()
        val notification = shown.single()
        assertEquals("Passport expires tomorrow", notification.title)
        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
        assertEquals("1 document expires tomorrow", notification.publicVersion.title)
    }

    @Test fun `a phone that was off catches up`() {
        reminders.update(listOf(expiring("Passport", today.plusDays(40))))
        days(38)
        reminders.check()
        assertEquals("1 document expires in 2 days", shown.single().title)
        reminders.check()
        assertEquals(1, shown.size)
    }

    @Test fun `a notification that nobody has opened keeps up with the days`() {
        reminders.update(listOf(expiring("Passport", today.plusDays(8))))
        days(1)
        reminders.check()
        days(3)
        reminders.check()
        assertEquals("1 document expires in 4 days", shown.single().title)
        days(6)
        reminders.check()
        assertEquals("1 document expired 2 days ago", shown.single().title)
    }

    @Test fun `once it is renewed, the notification goes away`() {
        reminders.update(listOf(expiring("Passport", today.plusDays(8))))
        days(1)
        reminders.check()
        assertEquals(1, shown.size)
        reminders.update(listOf(expiring("Passport", today.plusYears(10))))
        assertEquals(0, shown.size)
    }

    @Test fun `saving and deleting keep the reminders up to date`() = runBlocking {
        val open = app.graph.vault.create(PASSWORD)
        val passport = expiring("Passport", today.plusDays(31))
        open.save(passport)
        days(1)
        reminders.check()
        assertEquals("1 document expires in 30 days", shown.single().title)
        open.delete(passport.id)
        assertEquals(0, shown.size)
        days(23)
        reminders.check()
        assertEquals(0, shown.size)
    }

    @Test fun `what became due while notifications were off comes once they are on`() {
        val manager = shadowOf(app.getSystemService(NotificationManager::class.java))
        manager.setNotificationsEnabled(false)
        reminders.update(listOf(expiring("Passport", today.plusDays(8))))
        days(1)
        reminders.check()
        assertEquals(0, shown.size)
        manager.setNotificationsEnabled(true)
        days(1)
        reminders.check()
        assertEquals("1 document expires in 6 days", shown.single().title)
    }

    @Test fun `there is a time for it every morning`() {
        assertEquals(app.now.plusDays(1).withHour(9).withMinute(0), ReminderWorker.nextMorning(app.now))
        assertEquals("Before nine it is still today", today, ReminderWorker.nextMorning(app.now.withHour(8)).toLocalDate())
    }
}
