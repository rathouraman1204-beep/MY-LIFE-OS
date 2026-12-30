package life.os.mobile.protection

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import life.os.mobile.R
import life.os.mobile.core.navigation.Routes
import life.os.mobile.widget.Widgets
import java.util.Date

object ProtectionNotices {
    const val STATUS_CHANNEL = "amax_protection_status"
    const val BLOCK_CHANNEL = "amax_protection_blocks"
    const val STATUS_ID = 81
    const val BLOCK_ID = 82
    const val RECOVERY_ID = 83
    const val VPN_ID = 84
    const val PAUSE = "life.os.mobile.protection.PAUSE"
    const val RESUME = "life.os.mobile.protection.RESUME"
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    fun allowed(context: Context, channel: String? = null): Boolean {
        val m = manager(context)
        return m.areNotificationsEnabled() && (channel == null || m.getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE)
    }

    private fun builder(context: Context, channel: String, title: String, text: String): NotificationCompat.Builder {
        val m = manager(context)
        m.createNotificationChannel(NotificationChannel(STATUS_CHANNEL, "Protection status", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        m.createNotificationChannel(NotificationChannel(BLOCK_CHANNEL, "Blocked feeds", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null)
            setShowBadge(false)
        })
        // Private visibility lets Android's lock-screen privacy setting decide what is shown.
        val public = NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_notice_shield).setContentTitle("AMAX").build()
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notice_shield)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(context, Routes.Protection.hashCode(), Widgets.openIntent(context, Routes.Protection), FLAGS))
    }

    private fun action(context: Context, label: String, action: String): NotificationCompat.Action =
        NotificationCompat.Action.Builder(0, label, PendingIntent.getBroadcast(context, action.hashCode(),
            Intent(context, ProtectionActionReceiver::class.java).setAction(action), FLAGS))
            .setAuthenticationRequired(true)
            .build()

    private fun post(context: Context, id: Int, channel: String, n: Notification) {
        if (allowed(context, channel)) runCatching { manager(context).notify(id, n) }
    }

    fun feedNames(config: ProtectionConfig): String {
        val snap = when {
            SnapRule.All in config.snap -> listOf("Snapchat")
            else -> SnapRule.sections.filter { it in config.snap && it in config.snapVerified }.map { "Snapchat ${it.label}" }
        }
        val all = Feed.entries.filter { it in config.feeds }.map { it.label } + snap
        return if (all.size < 3) all.joinToString(" and ") else all.dropLast(1).joinToString(", ") + ", and " + all.last()
    }
    fun time(context: Context, at: Long): String = DateFormat.getTimeFormat(context).format(Date(at))

    /** Shows an ongoing notice only while the service is connected and has something to report. */
    fun sync(context: Context, config: ProtectionConfig, status: ProtectionStatus) {
        val b = when {
            !config.showStatus -> null
            status == ProtectionStatus.Active -> builder(context, STATUS_CHANNEL, "Feed protection is on",
                "Blocking ${feedNames(config)}${if (config.focusOnly) " during this focus session" else ""}.")
                .addAction(action(context, "Pause 15 min", PAUSE))
            status == ProtectionStatus.Paused -> builder(context, STATUS_CHANNEL, "Feed protection is paused",
                "Resumes at ${time(context, config.pausedUntil)}.")
                .addAction(action(context, "Resume now", RESUME))
            else -> null
        }
        if (b == null) manager(context).cancel(STATUS_ID)
        else post(context, STATUS_ID, STATUS_CHANNEL, b.setOngoing(true).setCategory(NotificationCompat.CATEGORY_STATUS).setShowWhen(false).build())
    }

    fun blocked(context: Context, feed: Feed, config: ProtectionConfig) = blocked(context, feed.label, "AMAX took you back. The rest of the app is still available.", config)

    fun blocked(context: Context, label: String, text: String, config: ProtectionConfig) {
        if (!config.alertOnBlock) return
        post(context, BLOCK_ID, BLOCK_CHANNEL, builder(context, BLOCK_CHANNEL, "$label blocked", text)
            .setCategory(NotificationCompat.CATEGORY_STATUS).setAutoCancel(true).setTimeoutAfter(60_000)
            .addAction(action(context, "Pause 15 min", PAUSE)).build())
    }

    fun disconnected(context: Context, text: String = "Android disconnected the service. Tap for steps to reconnect it.") {
        post(context, RECOVERY_ID, STATUS_CHANNEL, builder(context, STATUS_CHANNEL, "Feed protection stopped",
            text).setAutoCancel(true).build())
    }

    fun vpn(context: Context, stop: PendingIntent) = post(context, VPN_ID, STATUS_CHANNEL, builder(context, STATUS_CHANNEL, "Website filter is on", "Known and blocked domains are filtered on this phone.")
        .setOngoing(true).setShowWhen(false).setCategory(NotificationCompat.CATEGORY_SERVICE).addAction(0, "Turn off", stop).build())

    fun clear(context: Context, id: Int) = manager(context).cancel(id)
}

class ProtectionActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ProtectionNotices.clear(context, ProtectionNotices.BLOCK_ID)
        // A notice left behind by a killed process must not pretend anything is running.
        if (!Protection.link.value.connected) {
            ProtectionNotices.clear(context, ProtectionNotices.STATUS_ID)
            return
        }
        when (intent.action) {
            ProtectionNotices.PAUSE -> Protection.pause(context)
            ProtectionNotices.RESUME -> Protection.resume(context)
        }
    }
}
