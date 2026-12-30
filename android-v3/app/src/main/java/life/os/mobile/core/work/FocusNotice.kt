package life.os.mobile.core.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import life.os.mobile.R
import life.os.mobile.core.common.DailyLogic
import life.os.mobile.core.common.Labels
import life.os.mobile.core.database.ActiveTimerEntity
import life.os.mobile.widget.Widgets

object FocusNotice {
    private const val CHANNEL = "life_os_v3_focus"
    const val ID = 77

    fun show(context: Context, timer: ActiveTimerEntity) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Focus timer", NotificationManager.IMPORTANCE_DEFAULT).apply {
            setSound(null, null)
            enableVibration(false)
        })
        val now = System.currentTimeMillis()
        val running = timer.status == "running"
        val countdown = timer.mode == "pomodoro" && timer.targetDurationMs > 0
        val elapsed = DailyLogic.timerElapsed(timer, now)
        val left = (timer.targetDurationMs - elapsed).coerceAtLeast(0)
        fun minutes(ms: Long) = Labels.duration(((ms + 59_999) / 60_000).toInt())
        val text = when {
            running && countdown -> "Counting down"
            running -> "Stopwatch running"
            countdown -> "${minutes(left)} left"
            else -> "${Labels.duration((elapsed / 60_000).toInt())} so far"
        }
        val b = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notice_focus)
            .setContentTitle(if (running) "Focusing" else "Focus paused")
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(running)
            // Android's lock-screen privacy setting decides how much is shown.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notice_focus).setContentTitle("AMAX focus").build())
            .setContentIntent(PendingIntent.getActivity(context, "focus".hashCode(), Widgets.openIntent(context, "focus"),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, if (running) "Pause" else "Resume", Widgets.act(context, if (running) Widgets.PAUSE else Widgets.START))
            .addAction(0, "Finish", Widgets.act(context, Widgets.STOP))
        if (running) {
            b.setUsesChronometer(true).setChronometerCountDown(countdown).setWhen(if (countdown) now + left else now - elapsed)
            // Without an exact alarm, let Android remove the notice when the countdown ends.
            if (countdown) b.setTimeoutAfter(left.coerceAtLeast(1))
        }
        runCatching { manager.notify(ID, b.build()) }
    }

    fun clear(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(ID)
}
