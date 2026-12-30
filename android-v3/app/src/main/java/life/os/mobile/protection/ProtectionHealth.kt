package life.os.mobile.protection

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Best-effort checks that warn when configured protection has stopped. They never change permissions. */
object ProtectionHealth {
    private const val PERIODIC = "amax-protection-health"
    private const val ONCE = "amax-protection-check"

    fun wanted(c: Context) = Protection.load(c).anyFeedRule || AppLimits.all(c).isNotEmpty() || WebFilter.load(c).browser

    fun problem(c: Context): String? {
        if (!wanted(c)) return null
        return when {
            !Protection.hasAccess(c) -> "Accessibility access for AMAX is off, so blocking has stopped. Tap to review."
            !Protection.link.value.connected -> "Android hasn't connected AMAX protection, so blocking has stopped. Tap for recovery steps."
            AppLimits.all(c).isNotEmpty() && !AppLimits.hasUsageAccess(c) -> "Usage access for AMAX is off, so app limits have stopped. Tap to review."
            Suppression.enabled(c) && !Suppression.hasAccess(c) -> "Notification access for AMAX is off, so notifications from limited apps aren't being held. Tap to review."
            else -> null
        }
    }

    /** Warns once per outage. */
    fun check(c: Context) {
        val p = c.applicationContext.getSharedPreferences("amax_health", Context.MODE_PRIVATE)
        val problem = problem(c)
        if (problem == null) {
            if (p.contains("warned")) { p.edit().remove("warned").apply(); ProtectionNotices.clear(c, ProtectionNotices.RECOVERY_ID) }
        } else if (p.getString("warned", null) != problem) {
            p.edit().putString("warned", problem).apply()
            ProtectionNotices.disconnected(c, problem)
        }
    }

    fun sync(c: Context) = runCatching {
        val wm = WorkManager.getInstance(c)
        if (wanted(c)) wm.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ProtectionHealthWorker>(1, TimeUnit.HOURS).setInitialDelay(1, TimeUnit.HOURS).build())
        else wm.cancelUniqueWork(PERIODIC)
    }

    /** Gives Android time to rebind the service after a restart or update. */
    fun checkSoon(c: Context) = runCatching {
        if (wanted(c)) WorkManager.getInstance(c).enqueueUniqueWork(ONCE, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ProtectionHealthWorker>().setInitialDelay(2, TimeUnit.MINUTES).build())
    }
}

class ProtectionHealthWorker(c: Context, p: WorkerParameters) : Worker(c, p) {
    override fun doWork(): Result { ProtectionHealth.check(applicationContext); return Result.success() }
}

class ProtectionBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        context.getSharedPreferences("amax_health", Context.MODE_PRIVATE).edit().clear().apply()
        if (WebFilter.load(context).vpn && android.net.VpnService.prepare(context) == null && !DnsFilter.otherVpnActive(context)) DnsFilter.start(context)
        ProtectionHealth.sync(context)
        ProtectionHealth.checkSoon(context)
    }
}
