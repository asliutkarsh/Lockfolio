package dev.paperkeep.app.share

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.paperkeep.app.R
import dev.paperkeep.app.graph
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Copies something for half a minute. */
class Clipboard(private val context: Context, private val scope: CoroutineScope) {
    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    private val label = context.getString(R.string.app_name)
    private var timer: Job? = null

    fun copy(text: String) {
        val clip = ClipData.newPlainText(label, text)
        // Android 13 and later then show dots instead of a preview, and keyboards leave it out of their history.
        clip.description.extras = PersistableBundle().apply { putBoolean(IS_SENSITIVE, true) }
        clipboard.setPrimaryClip(clip)
        timer?.cancel()
        timer = scope.launch(Dispatchers.Main) {
            delay(CLEAR_AFTER)
            clear()
            WorkManager.getInstance(context).cancelUniqueWork(ClearWorker.NAME)
        }
        // Android may freeze or end the app while the owner is pasting somewhere else.
        val request = OneTimeWorkRequestBuilder<ClearWorker>().setInitialDelay(CLEAR_AFTER.inWholeSeconds, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork(ClearWorker.NAME, ExistingWorkPolicy.REPLACE, request)
    }

    fun clear() {
        // While another app is open, Android does not tell what is there now, and then it goes in any case.
        val there = clipboard.primaryClipDescription
        if (there != null && there.label != label) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) clipboard.clearPrimaryClip() else clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
    }

    class ClearWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
        override suspend fun doWork(): Result {
            withContext(Dispatchers.Main) { applicationContext.graph.clipboard.clear() }
            return Result.success()
        }

        companion object {
            const val NAME = "clear clipboard"
        }
    }

    companion object {
        val CLEAR_AFTER = 30.seconds

        /** [ClipDescription.EXTRA_IS_SENSITIVE], which only has a name since Android 13. */
        const val IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
    }
}
