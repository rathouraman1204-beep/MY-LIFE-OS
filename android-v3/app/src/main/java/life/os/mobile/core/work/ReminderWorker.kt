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
        val rule = life.os.mobile.core.common.WorkPay.parse(db.work().getSettings()?.payRuleJson)
        val text = life.os.mobile.core.common.ReminderDigest.notificationText(
            life.os.mobile.core.common.ReminderDigest.forDate(
                today,
                db.tasks().all(),
                db.financeExtra().allLoans(),
                db.financeExtra().allSavings(),
                db.transactions().all(),
                rule?.paymentDay,
                rule?.rateMinor,
            ),
        ) ?: return Result.success()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "LIFE OS reminders", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("LIFE OS")
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(android.app.PendingIntent.getActivity(context, 42, android.content.Intent(context, life.os.mobile.MainActivity::class.java),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE))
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
