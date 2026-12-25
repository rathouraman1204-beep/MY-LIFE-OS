package life.os.mobile.core.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import life.os.mobile.core.database.LifeOsDatabase
import life.os.mobile.core.prefs.DevicePreferences
import java.util.concurrent.TimeUnit

@HiltWorker
class OutboxWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val db: LifeOsDatabase,
    private val devicePreferences: DevicePreferences,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        db.outbox().all()
        devicePreferences.markOutboxChecked(System.currentTimeMillis())
        return Result.success()
    }

    companion object {
        private const val UNIQUE = "life-os-v3-outbox-check"

        fun enqueue(context: Context) {
            val request = PeriodicWorkRequestBuilder<OutboxWorker>(6, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
