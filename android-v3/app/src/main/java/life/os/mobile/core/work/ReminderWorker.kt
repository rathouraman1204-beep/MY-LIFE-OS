package life.os.mobile.core.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import life.os.mobile.R
import life.os.mobile.core.common.LifeOsTime
import life.os.mobile.core.database.LifeOsDatabase
import java.util.concurrent.TimeUnit

@HiltWorker
class ReminderWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val db: LifeOsDatabase,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = db.preferences().get() ?: return Result.success()
        if (!prefs.notificationsEnabled) return Result.success()
        val today = LifeOsTime.todayIso(prefs.timezone)
        val open = db.tasks().all().count { it.date == today && it.status != "done" }
        if (open == 0) return Result.success()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "LIFE OS reminders", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("LIFE OS")
            .setContentText("$open open task${if (open == 1) "" else "s"} for today")
            .setAutoCancel(true)
            .build()
        manager.notify(42, notification)
        return Result.success()
    }

    companion object {
        private const val UNIQUE = "life-os-v3-reminders"
        private const val CHANNEL = "life_os_v3_reminders"

        fun enqueue(context: Context) {
            val request = PeriodicWorkRequestBuilder<ReminderWorker>(12, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
