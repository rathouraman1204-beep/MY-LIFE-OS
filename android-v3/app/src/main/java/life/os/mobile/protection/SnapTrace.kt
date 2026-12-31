package life.os.mobile.protection

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import life.os.mobile.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** On-device trace for the Snapchat detection pipeline. Stores no message text. */
object SnapTrace {
    private const val TAG = "AmaxSnap"
    private const val FILE = "amax_snap_trace"
    private const val SESSION = "amax_snap_session.json"
    const val COLLECT_MS = 15 * 60_000L
    private const val MAX_EVENTS = 1500
    private const val MAX_SCANS = 240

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

    private val events = mutableListOf<JSONObject>()
    private val scans = mutableListOf<JSONObject>()
    @Volatile private var until = 0L
    @Volatile private var loaded = false
    @Volatile private var lastSection = ""

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private fun sessionFile(c: Context) = File(c.applicationContext.filesDir, SESSION)
    private fun stamp(now: Long = System.currentTimeMillis()) =
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(now))
    private fun iso(now: Long) = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US).format(Date(now))

    private fun log(line: String) {
        Log.i(TAG, "${stamp()} $line")
    }

    private fun load(c: Context) {
        if (loaded) return
        loaded = true
        until = prefs(c).getLong("collect_until", 0L)
        val file = sessionFile(c)
        if (!file.exists()) return
        runCatching {
            val json = JSONObject(file.readText())
            val savedScans = json.optJSONArray("scans") ?: JSONArray()
            val savedEvents = json.optJSONArray("events") ?: JSONArray()
            synchronized(this) {
                scans.clear()
                events.clear()
                for (i in 0 until savedScans.length()) scans += savedScans.getJSONObject(i)
                for (i in 0 until savedEvents.length()) events += savedEvents.getJSONObject(i)
                lastSection = json.optString("lastSection")
            }
        }
    }

    private fun save(c: Context) {
        val json = JSONObject()
        synchronized(this) {
            json.put("lastSection", lastSection)
            json.put("scans", JSONArray(scans.toList()))
            json.put("events", JSONArray(events.toList()))
        }
        runCatching { sessionFile(c).writeText(json.toString()) }
    }

    fun collecting(c: Context, now: Long = System.currentTimeMillis()): Boolean {
        load(c)
        return until > now
    }

    fun collectUntil(c: Context): Long {
        load(c)
        return until
    }

    fun start(c: Context) {
        load(c)
        synchronized(this) {
            events.clear()
            scans.clear()
            lastSection = ""
            until = System.currentTimeMillis() + COLLECT_MS
        }
        prefs(c).edit().putLong("collect_until", until).apply()
        save(c)
        log("collect start")
        Protection.changed()
    }

    fun stop(c: Context) {
        load(c)
        until = 0
        prefs(c).edit().putLong("collect_until", 0).apply()
        save(c)
        log("collect stop scans=${scans.size} events=${events.size}")
        Protection.changed()
    }

    internal fun clear(c: Context) {
        loaded = true
        until = 0
        synchronized(this) {
            events.clear()
            scans.clear()
            lastSection = ""
        }
        prefs(c).edit().putLong("collect_until", 0).apply()
        sessionFile(c).delete()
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
        if (collecting(c, now) && pkg == SnapDetector.PKG) {
            synchronized(this) {
                if (events.size >= MAX_EVENTS) events.removeAt(0)
                events += JSONObject()
                    .put("atMs", now)
                    .put("at", iso(now))
                    .put("type", type)
                    .put("package", pkg)
                    .put("class", cls)
                    .put("section", lastSection.ifEmpty { "Before first scan" })
            }
            if (events.size % 25 == 0) save(c)
        }
        Protection.touch()
    }

    fun window(c: Context, foreground: String?, error: String = "") {
        prefs(c).edit().putString("foreground", foreground.orEmpty()).putString("error", error).apply()
        if (error.isNotEmpty()) log("window error=$error foreground=${foreground.orEmpty()}")
        if (collecting(c) && error.isNotEmpty()) {
            val now = System.currentTimeMillis()
            val state = last(c)
            synchronized(this) {
                if (scans.size >= MAX_SCANS) scans.removeAt(0)
                scans += JSONObject()
                    .put("atMs", now)
                    .put("at", iso(now))
                    .put("accessibilityService", serviceLabel(c))
                    .put("lastAccessibilityEvent", state.event)
                    .put("eventPackage", state.pkg)
                    .put("eventClass", state.cls)
                    .put("eventTimestamp", if (state.at > 0) iso(state.at) else "")
                    .put("foregroundPackage", foreground.orEmpty())
                    .put("detectedSection", "")
                    .put("matchedRule", "None")
                    .put("blockingAction", "Not called")
                    .put("lastError", error)
                    .put("bottomNavigationLabels", state.labels)
                    .put("decision", "Left open")
                    .put("reason", error)
                    .put("backDispatched", false)
                    .put("nodes", JSONArray())
            }
            save(c)
        }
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

    fun capture(
        c: Context,
        scan: SnapScan,
        rule: SnapRule?,
        reason: String,
        labels: String,
        nodes: List<SnapDetector.SnapNode>,
        backDispatched: Boolean?,
        error: String,
    ) {
        if (!collecting(c)) return
        runCatching {
            val now = System.currentTimeMillis()
            val state = last(c)
            val item = JSONObject()
                .put("atMs", now)
                .put("at", iso(now))
                .put("accessibilityService", serviceLabel(c))
                .put("lastAccessibilityEvent", state.event)
                .put("eventPackage", state.pkg)
                .put("eventClass", state.cls)
                .put("eventTimestamp", if (state.at > 0) iso(state.at) else "")
                .put("foregroundPackage", state.foreground)
                .put("detectedSection", scan.section.label)
                .put("method", scan.method)
                .put("conflict", scan.conflict)
                .put("discoverSignal", scan.discover)
                .put("matchedRule", rule?.label ?: "None")
                .put("blockingAction", when (backDispatched) { true -> "Back sent"; false -> "Back failed"; null -> "Not called" })
                .put("lastError", error)
                .put("bottomNavigationLabels", labels)
                .put("nodesChecked", scan.nodes)
                .put("namedIds", scan.ids)
                .put("decision", if (backDispatched == true) "Blocked" else "Left open")
                .put("reason", reason)
                .put("backDispatched", backDispatched == true)
                .put("nodes", JSONArray().also { arr ->
                    nodes.forEach { n ->
                        arr.put(JSONObject()
                            .put("id", n.id)
                            .put("class", n.cls)
                            .put("selected", n.selected)
                            .put("checked", n.checked)
                            .put("collectionSelected", n.collectionSelected)
                            .put("focused", n.focused)
                            .put("clickable", n.clickable)
                            .put("bottom", n.bottom)
                            .put("label", n.label))
                    }
                })
            synchronized(this) {
                lastSection = scan.section.label
                if (scans.size >= MAX_SCANS) scans.removeAt(0)
                scans += item
            }
            save(c)
        }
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

    private fun serviceLabel(c: Context) = when {
        !Protection.hasAccess(c) -> "Off"
        Protection.link.value.connected -> "Connected"
        else -> "Enabled, not connected"
    }

    private fun sectionFor(eventAt: Long, scanCopy: List<JSONObject>): String {
        val next = scanCopy.firstOrNull { it.optLong("atMs") >= eventAt }
        if (next != null) return next.optString("detectedSection").ifEmpty { "Failed window read" }
        val previous = scanCopy.lastOrNull { it.optLong("atMs") <= eventAt }
        return previous?.optString("detectedSection")?.ifEmpty { "Failed window read" } ?: "Before first scan"
    }

    fun report(c: Context): JSONObject {
        load(c)
        val grouped = JSONObject()
        val eventGroups = JSONObject()
        val scanCopy: List<JSONObject>
        val eventCopy: List<JSONObject>
        synchronized(this) {
            scanCopy = scans.toList()
            eventCopy = events.toList()
        }
        scanCopy.forEach { scan ->
            val key = scan.optString("detectedSection").ifEmpty { "Failed window read" }
            val bucket = grouped.optJSONArray(key) ?: JSONArray().also { grouped.put(key, it) }
            bucket.put(scan)
        }
        eventCopy.forEach { event ->
            val key = sectionFor(event.optLong("atMs"), scanCopy)
            val bucket = eventGroups.optJSONArray(key) ?: JSONArray().also { eventGroups.put(key, it) }
            bucket.put(event)
        }
        return JSONObject()
            .put("appVersion", BuildConfig.VERSION_NAME)
            .put("versionCode", BuildConfig.VERSION_CODE)
            .put("androidVersion", Build.VERSION.RELEASE)
            .put("sdk", Build.VERSION.SDK_INT)
            .put("manufacturer", Build.MANUFACTURER)
            .put("deviceModel", Build.MODEL)
            .put("snapchatVersionCode", SnapDiagnostics.version(c) ?: JSONObject.NULL)
            .put("exportedAt", iso(System.currentTimeMillis()))
            .put("collecting", collecting(c))
            .put("accessibilityService", serviceLabel(c))
            .put("privacy", "Message contents, passwords, and personal Snapchat text are not collected.")
            .put("groups", grouped)
            .put("scans", JSONArray(scanCopy))
            .put("eventGroups", eventGroups)
            .put("events", JSONArray(eventCopy))
    }

    fun text(c: Context): String {
        val json = report(c)
        val out = StringBuilder()
        out.appendLine("AMAX Snapchat diagnostics")
        out.appendLine("App ${json.getString("appVersion")} (${json.getInt("versionCode")})")
        out.appendLine("Android ${json.getString("androidVersion")} SDK ${json.getInt("sdk")}")
        out.appendLine("Device ${json.getString("manufacturer")} ${json.getString("deviceModel")}")
        out.appendLine("Snapchat version code ${json.opt("snapchatVersionCode")}")
        out.appendLine("Exported ${json.getString("exportedAt")}")
        out.appendLine("Accessibility service ${json.getString("accessibilityService")}")
        out.appendLine(json.getString("privacy"))
        val groups = json.getJSONObject("groups")
        groups.keys().forEach { key ->
            out.appendLine()
            out.appendLine("== $key ==")
            val bucket = groups.getJSONArray(key)
            for (i in 0 until bucket.length()) {
                val s = bucket.getJSONObject(i)
                out.appendLine("${s.optString("at")} section=${s.optString("detectedSection")} method=${s.optString("method")} rule=${s.optString("matchedRule")} action=${s.optString("blockingAction")} back=${s.optBoolean("backDispatched")}")
                out.appendLine("  decision=${s.optString("decision")} reason=${s.optString("reason")} error=${s.optString("lastError")}")
                out.appendLine("  service=${s.optString("accessibilityService")} event=${s.optString("lastAccessibilityEvent")} pkg=${s.optString("eventPackage")} foreground=${s.optString("foregroundPackage")} at=${s.optString("eventTimestamp")}")
                out.appendLine("  labels=${s.optString("bottomNavigationLabels")} nodes=${s.optInt("nodesChecked")} ids=${s.optInt("namedIds")} discoverSignal=${s.optBoolean("discoverSignal")}")
                val nodes = s.optJSONArray("nodes") ?: JSONArray()
                for (n in 0 until nodes.length()) {
                    val node = nodes.getJSONObject(n)
                    out.appendLine("  node id=${node.optString("id")} class=${node.optString("class")} selected=${node.optBoolean("selected")} checked=${node.optBoolean("checked")} collectionSelected=${node.optBoolean("collectionSelected")} focused=${node.optBoolean("focused")} clickable=${node.optBoolean("clickable")} bottom=${node.optBoolean("bottom")} label=${node.optString("label")}")
                }
            }
        }
        val eventGroups = json.getJSONObject("eventGroups")
        eventGroups.keys().forEach { key ->
            out.appendLine()
            out.appendLine("== Events: $key ==")
            val bucket = eventGroups.getJSONArray(key)
            for (i in 0 until bucket.length()) {
                val e = bucket.getJSONObject(i)
                out.appendLine("${e.optString("at")} ${e.optString("type")} ${e.optString("package")} ${e.optString("class")}")
            }
        }
        return out.toString()
    }

    fun copy(c: Context) {
        val clip = c.getSystemService(ClipboardManager::class.java)
        clip.setPrimaryClip(ClipData.newPlainText("AMAX Snapchat diagnostics", text(c)))
    }

    fun share(c: Context, json: Boolean) {
        val body = if (json) report(c).toString(2) else text(c)
        val send = Intent(Intent.ACTION_SEND).setType(if (json) "application/json" else "text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, if (json) "AMAX Snapchat diagnostics.json" else "AMAX Snapchat diagnostics.txt")
            .putExtra(Intent.EXTRA_TEXT, body)
        c.startActivity(Intent.createChooser(send, "Export diagnostics").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
