package life.os.mobile.core.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import life.os.mobile.R
import life.os.mobile.core.common.DailyLogic
import life.os.mobile.core.common.Labels
import life.os.mobile.core.database.ActiveTimerEntity
import life.os.mobile.widget.Widgets
import java.util.Date

object FocusNotice {
    private const val CHANNEL = "life_os_v3_focus"
    const val DONE_CHANNEL = "amax_focus_done"
    const val ID = 77
    const val DONE_ID = 78
    private const val COLOR = 0xFF5E40A0.toInt()

    private fun manager(c: Context) = c.getSystemService(NotificationManager::class.java)

    fun allowed(c: Context) = manager(c).let { it.areNotificationsEnabled() && it.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE }

    private fun open(c: Context) = PendingIntent.getActivity(c, "focus".hashCode(), Widgets.openIntent(c, "focus"),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun base(c: Context, channel: String, publicTitle: String) = NotificationCompat.Builder(c, channel)
        .setSmallIcon(R.drawable.ic_notice_focus)
        .setColor(COLOR)
        .setContentIntent(open(c))
        // Private by default, so Android's lock-screen privacy setting applies.
        .setVisibility(if (FocusAlarms.showOnLockScreen(c)) NotificationCompat.VISIBILITY_PUBLIC else NotificationCompat.VISIBILITY_PRIVATE)
        .setPublicVersion(NotificationCompat.Builder(c, channel).setSmallIcon(R.drawable.ic_notice_focus).setContentTitle(publicTitle).build())

    fun show(context: Context, timer: ActiveTimerEntity) {
        // The alarm is kept even when notifications are off, so the session is still saved.
        val exact = runCatching { FocusAlarms.schedule(context, timer) }.getOrDefault(false)
        val manager = manager(context)
        manager.cancel(DONE_ID)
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
        val due = FocusAlarms.dueAt(timer)
        val text = when {
            due != null -> "Ends at ${DateFormat.getTimeFormat(context).format(Date(due))} · ${if (exact) "exact alarm" else "alert may be late"}"
            running -> "Stopwatch running"
            countdown -> "${Labels.timer(left)} left"
            else -> "${Labels.timer(elapsed)} so far"
        }
        val token = FocusAlarms.token(timer)
        val b = base(context, CHANNEL, "AMAX focus")
            .setContentTitle(if (running) "Focusing" else "Focus paused")
            .setSubText(if (countdown) "${Labels.duration((timer.targetDurationMs / 60_000).toInt())} session" else "Stopwatch")
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(running)
            .addAction(0, if (running) "Pause" else "Resume", FocusAlarms.intent(context, if (running) FocusAlarms.PAUSE else FocusAlarms.RESUME, token))
            .addAction(0, "Finish", FocusAlarms.intent(context, FocusAlarms.STOP, token))
        if (!running && countdown) b.setProgress(1000, (elapsed * 1000 / timer.targetDurationMs).toInt().coerceIn(0, 1000), false)
        if (running) {
            b.setUsesChronometer(true).setChronometerCountDown(countdown).setWhen(if (countdown) now + left else now - elapsed)
            // Keep the clock from running far below zero if Android delays the alarm.
            if (countdown) b.setTimeoutAfter(left.coerceAtLeast(1) + 5_000)
        }
        runCatching { manager.notify(ID, b.build()) }
    }

    fun clear(context: Context) {
        manager(context).cancel(ID)
        runCatching { FocusAlarms.clear(context) }.getOrNull()?.let { done(context, it) }
    }

    private fun done(c: Context, length: Long) {
        val manager = manager(c)
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(NotificationChannel(DONE_CHANNEL, "Focus complete", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Alerts you when a focus countdown ends"
            enableVibration(true)
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        })
        val n = base(c, DONE_CHANNEL, "Focus complete")
            .setContentTitle("Focus complete")
            .setContentText("${Labels.duration((length / 60_000).toInt())} saved. Take a break when you're ready.")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .addAction(0, "Start again", FocusAlarms.intent(c, FocusAlarms.START))
            .build()
        runCatching { manager.notify(DONE_ID, n) }
    }
}
