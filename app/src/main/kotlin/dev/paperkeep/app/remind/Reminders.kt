package dev.paperkeep.app.remind

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.paperkeep.app.R
import dev.paperkeep.app.ui.MainActivity
import dev.paperkeep.app.vault.JsonFile
import dev.paperkeep.app.vault.SettingsStore
import dev.paperkeep.core.Item
import dev.paperkeep.core.Reminder
import dev.paperkeep.core.alerts
import dev.paperkeep.core.inDays
import dev.paperkeep.core.reminders
import dev.paperkeep.core.vault.Base64Bytes
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.Serializable

/**
 * Reminds of dates while the vault is locked. So this only knows random ids and dates. The titles are there only if the
 * owner wants them in notifications, and then encrypted with a key of the phone.
 */
class Reminders(private val context: Context, folder: File, private val settings: SettingsStore, private val today: () -> LocalDate, private val titles: TitleSealer) {
    @Serializable
    private class Book(
        /** The last day on which somebody looked for what is due. */
        val checked: String,
        val reminders: List<Reminder> = emptyList(),
        val titles: Map<String, @Serializable(Base64Bytes::class) ByteArray> = emptyMap(),
    )

    private val file = JsonFile(File(folder, "reminders.json"), Book.serializer())
    private val notifications = NotificationManagerCompat.from(context)

    /** Whether Android shows them at all. */
    val isAllowed get() = notifications.areNotificationsEnabled()

    /** To be called when the vault was opened, and after everything that changes what is in it. */
    @Synchronized
    fun update(items: List<Item>) {
        // What has become due by now must not get lost with the old list.
        check()
        val reminders = items.flatMap { it.reminders(today()) }
        val withDates = reminders.map { it.item }.toSet()
        val sealed = if (!settings.settings.value.titlesInNotifications) emptyMap() else
            items.filter { it.id in withDates }.mapNotNull { item -> titles.seal(item.title, item.id)?.let { item.id to it } }.toMap()
        val book = Book(today().toString(), reminders, sealed)
        store(book)
        refresh(book)
        ReminderWorker.schedule(context, isNeeded = reminders.isNotEmpty())
    }

    /** Shows what has become due since the last time. This happens once a day, and when the vault is opened. */
    @Synchronized
    fun check() {
        // Whatever becomes due while they are switched off comes once they are on again.
        if (!isAllowed) return
        val book = file.read() ?: return
        refresh(book)
        book.reminders.alerts(LocalDate.parse(book.checked), today()).forEach { alert ->
            val date = today().plusDays(alert.daysLeft.toLong())
            // The one from three weeks ago may still be there. Android would only change its text, without a sound.
            notifications.cancel(date.toString(), ID)
            post(date, alert.items, book)
        }
        store(Book(today().toString(), book.reminders, book.titles))
    }

    private fun store(book: Book) {
        try {
            file.write(book)
        } catch (_: IOException) {
            // The phone is full. All of this is written again whenever the vault is opened.
        }
    }

    /** A notification that is still there would say "in 7 days" for a week, or be about something that was renewed since. */
    private fun refresh(book: Book) {
        val items = book.reminders.groupBy({ it.date }, { it.item })
        context.getSystemService(NotificationManager::class.java).activeNotifications.filter { it.id == ID }.forEach { shown ->
            items[shown.tag]?.let { post(LocalDate.parse(shown.tag), it.distinct(), book) } ?: notifications.cancel(shown.tag, ID)
        }
    }

    private fun post(date: LocalDate, items: List<String>, book: Book) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val days = ChronoUnit.DAYS.between(today(), date).toInt()
        val names = items.mapNotNull { id -> book.titles[id]?.let { titles.open(it, id) } }
        val public = builder(date).setContentTitle(expiry(if (items.size == 1) "1 document" else "${items.size} documents", items.size, days))
            .setContentText("Open the app to see what it is")
        val notification = if (names.size < items.size) public else
            builder(date).setContentTitle(expiry(names.singleOrNull() ?: "${names.size} documents", names.size, days))
                .setContentText(if (names.size > 1) names.joinToString() else null)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(public.build())
        notification.setContentIntent(MainActivity.open(context, items.singleOrNull()))
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Expiry dates", NotificationManager.IMPORTANCE_DEFAULT))
        notifications.notify(date.toString(), ID, notification.build())
    }

    private fun builder(date: LocalDate) = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_calendar)
        .setCategory(NotificationCompat.CATEGORY_REMINDER).setAutoCancel(true).setOnlyAlertOnce(true).setSortKey(date.toString())

    private fun expiry(what: String, count: Int, days: Int): String =
        if (days < 0) "$what expired ${inDays(days)}" else "$what ${if (count == 1) "expires" else "expire"} ${inDays(days)}"

    private companion object {
        const val CHANNEL = "expiry"
        const val ID = 1
    }
}

/** Encrypts titles with a key in the Android Keystore. It is not tied to a fingerprint, because reminders come by themselves. */
class TitleSealer(private val key: () -> SecretKey = ::deviceKey) {
    fun seal(title: String, item: String): ByteArray? = failing {
        val cipher = Cipher.getInstance(ALGORITHM).apply { init(Cipher.ENCRYPT_MODE, key()) }
        cipher.updateAAD(item.toByteArray())
        cipher.iv + cipher.doFinal(title.toByteArray())
    }

    fun open(sealed: ByteArray, item: String): String? = failing {
        val cipher = Cipher.getInstance(ALGORITHM).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES)) }
        cipher.updateAAD(item.toByteArray())
        cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES).decodeToString()
    }

    /** Without a title the notification still comes, and just does not say which one. */
    private fun <T> failing(block: () -> T): T? = try {
        block()
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: ProviderException) {
        null
    }

    private companion object {
        const val ALGORITHM = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "titles"

        @Synchronized
        fun deviceKey(): SecretKey {
            val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
            (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
            val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(spec) }.generateKey()
        }
    }
}
