package life.os.mobile.core.work

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import life.os.mobile.core.common.LifeOsTime
import life.os.mobile.core.data.LifeOsRepository
import life.os.mobile.core.database.ActiveTimerEntity
import life.os.mobile.core.database.LifeOsDatabase
import life.os.mobile.widget.Widgets

/** Schedules the end of a countdown and keeps notification actions tied to one timer state. */
object FocusAlarms {
    const val DUE = "life.os.mobile.focus.DUE"
    const val START = "life.os.mobile.focus.START"
    const val PAUSE = "life.os.mobile.focus.PAUSE"
    const val RESUME = "life.os.mobile.focus.RESUME"
    const val STOP = "life.os.mobile.focus.STOP"
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("amax_focus", Context.MODE_PRIVATE)

    fun exactAllowed(c: Context) = Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    fun showOnLockScreen(c: Context) = prefs(c).getBoolean("lock_controls", false)
    fun setShowOnLockScreen(c: Context, on: Boolean) = prefs(c).edit().putBoolean("lock_controls", on).apply()

    fun token(t: ActiveTimerEntity) = "${t.status}-${t.startedAtMs ?: 0}-${t.pausedAccumulatedMs}-${t.targetDurationMs}"

    fun dueAt(t: ActiveTimerEntity?): Long? =
        if (t != null && t.status == "running" && t.mode == "pomodoro" && t.targetDurationMs > 0 && t.startedAtMs != null)
            t.startedAtMs + t.targetDurationMs - t.pausedAccumulatedMs else null

    fun intent(c: Context, action: String, token: String = ""): PendingIntent = PendingIntent.getBroadcast(c, action.hashCode(),
        Intent(c, FocusReceiver::class.java).setAction(action).setData(Uri.fromParts("amax-focus", action, token)), FLAGS)

    /** Returns true when an exact alarm was set. */
    fun schedule(c: Context, t: ActiveTimerEntity): Boolean {
        val am = c.getSystemService(AlarmManager::class.java)
        val due = dueAt(t)
        val signal = intent(c, DUE)
        am.cancel(signal)
        if (due == null) { prefs(c).edit().remove("due").apply(); return false }
        prefs(c).edit().putLong("due", due).putLong("length", t.targetDurationMs).apply()
        return runCatching {
            if (exactAllowed(c)) {
                try { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, signal); return true } catch (e: SecurityException) { }
            }
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, signal)
            false
        }.getOrDefault(false)
    }

    /** Clears the alarm. Returns the countdown length if it had just run out. */
    fun clear(c: Context, now: Long = System.currentTimeMillis()): Long? {
        runCatching { c.getSystemService(AlarmManager::class.java).cancel(intent(c, DUE)) }
        val p = prefs(c)
        val due = p.getLong("due", 0)
        val length = p.getLong("length", 0)
        if (due == 0L) return null
        p.edit().remove("due").apply()
        // Skip a stale alert, for example after the phone was off for hours.
        return length.takeIf { now >= due - 1000 && now - due < 60 * 60_000L }
    }

    /** Rebuilds the alarm and notification from the saved timer. */
    suspend fun restore(c: Context, db: LifeOsDatabase, repo: LifeOsRepository, now: Long = System.currentTimeMillis()) {
        val t = db.study().getTimer() ?: return
        val due = dueAt(t)
        when {
            due != null && due <= now + 1000 -> repo.stopTimer(today(db))
            t.status == "running" || t.status == "paused" -> FocusNotice.show(c, t)
            else -> FocusNotice.clear(c)
        }
    }

    private suspend fun today(db: LifeOsDatabase) = LifeOsTime.todayIso(db.preferences().get()?.timezone ?: "Asia/Kolkata")

    suspend fun handle(c: Context, db: LifeOsDatabase, repo: LifeOsRepository, action: String, token: String?) {
        val t = db.study().getTimer() ?: return
        val fresh = token == token(t)
        when {
            action == START && t.status == "idle" -> repo.startTimer()
            action == PAUSE && fresh && t.status == "running" -> {
                val due = dueAt(t)
                if (due != null && due <= System.currentTimeMillis()) repo.stopTimer(today(db)) else repo.pauseTimer()
            }
            action == RESUME && fresh && t.status == "paused" -> repo.startTimer()
            action == STOP && fresh && t.status != "idle" -> repo.stopTimer(today(db))
            // A due alarm, a system event, or a tap on an outdated notification.
            else -> restore(c, db, repo)
        }
    }
}

class FocusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val token = intent.data?.fragment
        val app = context.applicationContext
        Widgets.background(this, context) { db, repo -> FocusAlarms.handle(app, db, repo, action, token) }
    }
}
