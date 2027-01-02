package life.os.mobile

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import life.os.mobile.core.cloud.CloudSync
import javax.inject.Inject

@HiltAndroidApp
class LifeOsApplication : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var database: dagger.Lazy<life.os.mobile.core.database.LifeOsDatabase>
    @Inject lateinit var cloudSync: dagger.Lazy<CloudSync>

    override fun onCreate() {
        super.onCreate()
        life.os.mobile.diagnostics.PerfProbe.install(this)
        // A fresh process has no connected blocker yet.
        life.os.mobile.diagnostics.PerfProbe.section("app.notices") {
            life.os.mobile.protection.ProtectionNotices.clear(this, life.os.mobile.protection.ProtectionNotices.STATUS_ID)
        }
        life.os.mobile.diagnostics.PerfProbe.section("app.widgets") {
            life.os.mobile.widget.Widgets.observe(this, database.get())
        }
        life.os.mobile.diagnostics.PerfProbe.section("app.places") {
            life.os.mobile.places.PlaceScheduler.sync(this)
        }
        getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    cloudSync.get().schedule()
                }
            },
        )
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()
}
