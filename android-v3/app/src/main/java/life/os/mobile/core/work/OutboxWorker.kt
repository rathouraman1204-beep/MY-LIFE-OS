package life.os.mobile.core.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import life.os.mobile.core.cloud.CloudSync
import life.os.mobile.core.database.LifeOsDatabase
import life.os.mobile.core.prefs.DevicePreferences
import java.util.concurrent.TimeUnit

@HiltWorker
class OutboxWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val db: LifeOsDatabase,
    private val devicePreferences: DevicePreferences,
    private val cloudSync: CloudSync,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        db.outbox().all()
        devicePreferences.markOutboxChecked(System.currentTimeMillis())
        val message = cloudSync.syncNow()
        return if (message.startsWith("Synced") || message.startsWith("Sign in") || message.contains("queued")) {
            Result.success()
        } else {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE = "life-os-v3-outbox-check"

        fun enqueue(context: Context) {
            val request = PeriodicWorkRequestBuilder<OutboxWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
