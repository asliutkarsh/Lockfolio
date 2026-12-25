package dev.lockfolio.app.remind

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.lockfolio.app.graph
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Looks once a day whether there is something to remind of. */
class ReminderWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        applicationContext.graph.reminders.check()
        // Every run sets the time of the next one, or it would drift, and be off after a change of the clock.
        schedule(applicationContext, isNeeded = true)
        return Result.success()
    }

    companion object {
        private const val NAME = "reminders"
        private val MORNING = LocalTime.of(9, 0)

        fun schedule(context: Context, isNeeded: Boolean) {
            val manager = WorkManager.getInstance(context)
            if (!isNeeded) {
                manager.cancelUniqueWork(NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
                .setNextScheduleTimeOverride(nextMorning(ZonedDateTime.now()).toInstant().toEpochMilli())
                .build()
            manager.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        internal fun nextMorning(now: ZonedDateTime): ZonedDateTime {
            val today = now.toLocalDate().atTime(MORNING).atZone(now.zone)
            return if (now < today) today else now.toLocalDate().plusDays(1).atTime(MORNING).atZone(now.zone)
        }
    }
}
