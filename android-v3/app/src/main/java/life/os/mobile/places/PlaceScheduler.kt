package life.os.mobile.places

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/** About every 10 minutes, with a 15-minute WorkManager backup. Android may delay either check. */
object PlaceScheduler {
    const val INTERVAL_MS = 10 * 60_000L
    private const val ALARM = "life.os.mobile.places.CHECK"
    private const val PERIODIC = "amax-place-checks"
    private const val ONCE = "amax-place-check-now"
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun wanted(context: Context): Boolean {
        val state = PlaceStore.load(context)
        return state.checksOn && state.places.isNotEmpty()
    }

    fun sync(context: Context) {
        if (wanted(context)) schedule(context) else cancel(context)
    }

    fun schedule(context: Context) {
        val app = context.applicationContext
        if (!wanted(app)) {
            cancel(app)
            return
        }
        val next = System.currentTimeMillis() + INTERVAL_MS
        val state = PlaceStore.load(app)
        PlaceStore.save(app, state.copy(nextCheckAt = next))
        runCatching {
            app.getSystemService(AlarmManager::class.java)
                .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, alarm(app))
        }
        runCatching {
            WorkManager.getInstance(app).enqueueUniquePeriodicWork(
                PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<PlaceCheckWorker>(15, TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().build())
                    .build(),
            )
        }
    }

    fun checkSoon(context: Context) = runCatching {
        if (!wanted(context)) return@runCatching
        WorkManager.getInstance(context).enqueueUniqueWork(
            ONCE,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<PlaceCheckWorker>().build(),
        )
    }

    fun cancel(context: Context) {
        val app = context.applicationContext
        runCatching { app.getSystemService(AlarmManager::class.java).cancel(alarm(app)) }
        runCatching {
            WorkManager.getInstance(app).cancelUniqueWork(PERIODIC)
            WorkManager.getInstance(app).cancelUniqueWork(ONCE)
        }
        val state = PlaceStore.load(app)
        if (state.nextCheckAt != 0L) PlaceStore.save(app, state.copy(nextCheckAt = 0))
    }

    private fun alarm(context: Context) = PendingIntent.getBroadcast(
        context, ALARM.hashCode(),
        Intent(context, PlaceReceiver::class.java).setAction(ALARM),
        FLAGS,
    )
}

class PlaceCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        PlaceChecks.run(applicationContext)
        return Result.success()
    }
}

class PlaceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> PlaceScheduler.sync(app)
            PlaceNotices.CHECKOUT -> {
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try { PlaceChecks.markCheckout(app) } finally { pending.finish() }
                }
            }
            else -> {
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try { PlaceChecks.run(app) } finally { pending.finish() }
                }
            }
        }
    }
}
