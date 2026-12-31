package life.os.mobile

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class LifeOsApplication : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var database: dagger.Lazy<life.os.mobile.core.database.LifeOsDatabase>

    override fun onCreate() {
        super.onCreate()
        // A fresh process has no connected blocker yet.
        life.os.mobile.protection.ProtectionNotices.clear(this, life.os.mobile.protection.ProtectionNotices.STATUS_ID)
        life.os.mobile.widget.Widgets.observe(this, database.get())
        life.os.mobile.places.PlaceScheduler.sync(this)
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()
}
