package life.os.mobile.protection

import android.content.Context
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Temporary on-device trace for the Snapchat detection pipeline. Stores no message text. */
object SnapTrace {
    private const val TAG = "AmaxSnap"
    private const val FILE = "amax_snap_trace"

    data class State(
        val at: Long = 0,
        val event: String = "",
        val pkg: String = "",
        val cls: String = "",
        val foreground: String = "",
        val section: String = "",
        val rule: String = "",
        val action: String = "",
        val error: String = "",
        val labels: String = "",
        val nodes: Int = 0,
        val ids: Int = 0,
    )

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private fun stamp(now: Long = System.currentTimeMillis()) =
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(now))

    private fun log(line: String) {
        Log.i(TAG, "${stamp()} $line")
    }

    fun event(c: Context, event: AccessibilityEvent) {
        val now = System.currentTimeMillis()
        val type = AccessibilityEvent.eventTypeToString(event.eventType)
        val pkg = event.packageName?.toString().orEmpty()
        val cls = event.className?.toString().orEmpty()
        prefs(c).edit()
            .putLong("at", now)
            .putString("event", type)
            .putString("pkg", pkg)
            .putString("cls", cls)
            .apply()
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED || now - prefs(c).getLong("content_log", 0) > 500) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) prefs(c).edit().putLong("content_log", now).apply()
            log("event type=$type pkg=$pkg class=$cls")
        }
        Protection.touch()
    }

    fun window(c: Context, foreground: String?, error: String = "") {
        prefs(c).edit().putString("foreground", foreground.orEmpty()).putString("error", error).apply()
        if (error.isNotEmpty()) log("window error=$error foreground=${foreground.orEmpty()}")
        Protection.touch()
    }

    fun scan(c: Context, scan: SnapScan, rule: SnapRule?, reason: String, labels: String) {
        prefs(c).edit()
            .putString("section", scan.section.label)
            .putString("rule", rule?.label ?: "None")
            .putString("action", if (rule == null) "Not called" else "Pending")
            .putString("error", if (rule == null) reason else "")
            .putString("labels", labels)
            .putInt("nodes", scan.nodes)
            .putInt("ids", scan.ids)
            .apply()
        log("scan section=${scan.section.label} method=${scan.method} nodes=${scan.nodes} ids=${scan.ids} rule=${rule?.label ?: "none"} reason=$reason labels=$labels")
        Protection.touch()
    }

    fun action(c: Context, ok: Boolean, detail: String) {
        prefs(c).edit().putString("action", if (ok) "Back sent" else "Back failed").putString("error", if (ok) "" else detail).apply()
        log("block action=${if (ok) "back" else "failed"} detail=$detail")
        Protection.touch()
    }

    fun last(c: Context): State {
        val p = prefs(c)
        return State(
            at = p.getLong("at", 0),
            event = p.getString("event", "").orEmpty(),
            pkg = p.getString("pkg", "").orEmpty(),
            cls = p.getString("cls", "").orEmpty(),
            foreground = p.getString("foreground", "").orEmpty(),
            section = p.getString("section", "").orEmpty(),
            rule = p.getString("rule", "").orEmpty(),
            action = p.getString("action", "").orEmpty(),
            error = p.getString("error", "").orEmpty(),
            labels = p.getString("labels", "").orEmpty(),
            nodes = p.getInt("nodes", 0),
            ids = p.getInt("ids", 0),
        )
    }
}
