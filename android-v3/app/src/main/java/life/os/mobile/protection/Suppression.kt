package life.os.mobile.protection

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

object Suppression {
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected
    @Volatile var accessOverride: Boolean? = null

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("amax_limits", Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean("suppress", false)
    fun set(c: Context, on: Boolean) { prefs(c).edit().putBoolean("suppress", on).apply(); Protection.changed() }
    fun hasAccess(c: Context) = accessOverride ?: (c.packageName in NotificationManagerCompat.getEnabledListenerPackages(c))
    internal fun report(on: Boolean) { _connected.value = on }

    fun status(c: Context): ProtectionStatus = when {
        !enabled(c) -> ProtectionStatus.Off
        !hasAccess(c) || !AppLimits.hasUsageAccess(c) -> ProtectionStatus.NeedsAccess
        !_connected.value -> ProtectionStatus.Disconnected
        else -> ProtectionStatus.Active
    }

    /** How long to hold back a notification from [pkg], or 0 to leave it alone. */
    fun holdFor(c: Context, pkg: String, clearable: Boolean, category: String?, now: Long = System.currentTimeMillis()): Long {
        if (pkg == c.packageName || !clearable || !enabled(c)) return 0
        if (category in setOf(Notification.CATEGORY_CALL, Notification.CATEGORY_ALARM, Notification.CATEGORY_NAVIGATION)) return 0
        if (AppLimits.reached(c, pkg, now) == null) return 0
        return (AppLimits.nextReset(now) - now).coerceAtLeast(1000)
    }
}

/** Looks only at the sending app and basic flags. Notification extras are never opened. */
open class LimitNotificationListener : NotificationListenerService() {
    private var scope: CoroutineScope? = null
    private var sweep: Job? = null
    protected open val dispatcher: kotlinx.coroutines.CoroutineDispatcher get() = Dispatchers.IO
    protected open fun hold(key: String, ms: Long) = snoozeNotification(key, ms)

    override fun onListenerConnected() {
        stop()
        scope = CoroutineScope(SupervisorJob() + dispatcher)
        Suppression.report(true)
        scope?.launch {
            Protection.revision.collect {
                if (!Suppression.enabled(this@LimitNotificationListener)) { runCatching { requestUnbind() }; return@collect }
                sweep?.cancel()
                sweep = launch { while (true) { sweepNow(); delay(5 * 60_000L) } }
            }
        }
    }

    private fun sweepNow() {
        runCatching { activeNotifications }.getOrNull()?.forEach { consider(it) }
    }

    private fun consider(n: StatusBarNotification) {
        val ms = Suppression.holdFor(this, n.packageName, n.isClearable && !n.isOngoing, n.notification?.category)
        if (ms > 0) runCatching { hold(n.key, ms) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!Suppression.enabled(this) || AppLimits.all(this).none { it.pkg == sbn.packageName }) return
        scope?.launch { consider(sbn) }
    }

    private fun stop() {
        scope?.cancel()
        scope = null
        Suppression.report(false)
    }

    override fun onListenerDisconnected() = stop()
    override fun onDestroy() { stop(); super.onDestroy() }

    companion object {
        fun reconnect(c: Context) {
            if (Suppression.enabled(c) && Suppression.hasAccess(c) && !Suppression.connected.value)
                runCatching { requestRebind(ComponentName(c, LimitNotificationListener::class.java)) }
        }
    }
}
