package life.os.mobile.protection

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.telecom.TelecomManager
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

data class AppLimit(val pkg: String, val minutes: Int, val pausedUntil: Long = 0) {
    val limitMs get() = minutes * 60_000L
    fun paused(now: Long) = pausedUntil > now
}

data class UsageEvent(val pkg: String, val at: Long, val type: Int, val screen: String = "")

/** Daily limits. Usage is computed from Android on demand and never stored. */
object AppLimits {
    // UsageEvents constants, including ones named only on newer Android versions.
    const val RESUMED = 1
    const val PAUSED = 2
    const val SCREEN_OFF = 16
    const val KEYGUARD = 17
    const val STOPPED = 23
    const val SHUTDOWN = 26

    @Volatile var usageOverride: ((Set<String>, Long) -> Map<String, Long>)? = null
    @Volatile var accessOverride: Boolean? = null

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("amax_limits", Context.MODE_PRIVATE)

    fun all(c: Context): List<AppLimit> = runCatching {
        val o = JSONObject(prefs(c).getString("limits", "{}")!!)
        o.keys().asSequence().map { k -> o.getJSONObject(k).let { AppLimit(k, it.getInt("m"), it.optLong("p")) } }.sortedBy { it.pkg }.toList()
    }.getOrDefault(emptyList())

    private fun save(c: Context, list: List<AppLimit>) {
        val o = JSONObject()
        list.forEach { o.put(it.pkg, JSONObject().put("m", it.minutes).put("p", it.pausedUntil)) }
        prefs(c).edit().putString("limits", o.toString()).apply()
        Protection.changed()
    }

    fun set(c: Context, pkg: String, minutes: Int) {
        if (pkg in excluded(c) || minutes !in 1..1440) return
        val list = all(c)
        val old = list.find { it.pkg == pkg }
        save(c, list.filter { it.pkg != pkg } + AppLimit(pkg, minutes, old?.pausedUntil ?: 0))
    }

    fun theme(c: Context): String = prefs(c).getString("theme", "system")!!
    fun rememberTheme(c: Context, theme: String) { if (theme != theme(c)) prefs(c).edit().putString("theme", theme).apply() }

    fun remove(c: Context, pkg: String) = save(c, all(c).filter { it.pkg != pkg })
    fun pause(c: Context, pkg: String, until: Long) = save(c, all(c).map { if (it.pkg == pkg) it.copy(pausedUntil = until) else it })

    fun dayStart(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

    fun nextReset(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    /** Sums foreground time inside [from, to]. Events before [from] reveal sessions that crossed midnight. */
    fun total(events: List<UsageEvent>, pkgs: Set<String>, from: Long, to: Long): Map<String, Long> {
        val used = pkgs.associateWith { 0L }.toMutableMap()
        val open = mutableMapOf<String, MutableSet<String>>()
        val since = mutableMapOf<String, Long>()
        val seen = mutableSetOf<String>()
        fun close(pkg: String, at: Long) {
            val start = since.remove(pkg) ?: return
            open.remove(pkg)
            used[pkg] = used.getValue(pkg) + (minOf(at, to) - maxOf(start, from)).coerceAtLeast(0)
        }
        for (e in events.sortedBy { it.at }) {
            if (e.at > to) break
            if (e.type == SCREEN_OFF || e.type == KEYGUARD || e.type == SHUTDOWN) {
                since.keys.toList().forEach { close(it, e.at) }
                seen += pkgs
                continue
            }
            if (e.pkg !in pkgs) continue
            when (e.type) {
                RESUMED -> {
                    seen += e.pkg
                    open.getOrPut(e.pkg) { mutableSetOf() } += e.screen
                    since.putIfAbsent(e.pkg, e.at)
                }
                PAUSED, STOPPED -> {
                    if (seen.add(e.pkg) && e.type == PAUSED) since[e.pkg] = from
                    val screens = open[e.pkg]
                    screens?.remove(e.screen)
                    if (screens.isNullOrEmpty()) close(e.pkg, e.at)
                }
            }
        }
        since.keys.toList().forEach { close(it, to) }
        return used
    }

    @Suppress("DEPRECATION")
    fun hasUsageAccess(c: Context): Boolean = accessOverride ?: runCatching {
        val ops = c.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        else ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        if (mode == AppOpsManager.MODE_DEFAULT) c.checkSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
        else mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    /** Today's usage, or null when Android won't provide it. */
    fun usage(c: Context, pkgs: Set<String>, now: Long = System.currentTimeMillis()): Map<String, Long>? {
        if (!hasUsageAccess(c)) return null
        if (pkgs.isEmpty()) return emptyMap()
        usageOverride?.let { return it(pkgs, now) }
        return runCatching {
            val from = dayStart(now)
            val raw = c.getSystemService(UsageStatsManager::class.java).queryEvents(from - 3 * 3_600_000L, now) ?: return null
            val e = UsageEvents.Event()
            val list = mutableListOf<UsageEvent>()
            while (raw.hasNextEvent()) {
                raw.getNextEvent(e)
                if (e.packageName in pkgs || e.eventType == SCREEN_OFF || e.eventType == KEYGUARD || e.eventType == SHUTDOWN)
                    list += UsageEvent(e.packageName.orEmpty(), e.timeStamp, e.eventType, e.className.orEmpty())
            }
            total(list, pkgs, from, now)
        }.getOrNull()
    }

    fun reached(c: Context, pkg: String, now: Long = System.currentTimeMillis()): AppLimit? {
        val l = all(c).find { it.pkg == pkg } ?: return null
        if (l.paused(now)) return null
        val used = usage(c, setOf(pkg), now)?.get(pkg) ?: return null
        return l.takeIf { used >= it.limitMs }
    }

    fun status(c: Context, limits: List<AppLimit>, link: ServiceLink): ProtectionStatus = when {
        limits.isEmpty() -> ProtectionStatus.Off
        !hasUsageAccess(c) || !Protection.hasAccess(c) -> ProtectionStatus.NeedsAccess
        !link.connected -> ProtectionStatus.Disconnected
        link.issue != null -> ProtectionStatus.Problem
        else -> ProtectionStatus.Active
    }

    /** AMAX, the launcher, Settings, and the phone app must always stay reachable. */
    fun excluded(c: Context): Set<String> {
        val pm = c.packageManager
        fun handler(i: Intent) = runCatching { pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName }.getOrNull()
        return setOfNotNull(
            c.packageName, "com.android.settings", "com.android.systemui", "com.android.phone", "com.android.server.telecom",
            handler(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)), handler(Intent(Settings.ACTION_SETTINGS)),
            handler(Intent(Intent.ACTION_DIAL, Uri.parse("tel:"))), runCatching { c.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull(),
        )
    }

    fun launchable(c: Context): List<Pair<String, String>> {
        val skip = excluded(c)
        val pm = c.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }.filter { it.first !in skip }.sortedBy { it.second.lowercase() }
    }

    fun label(c: Context, pkg: String): String = runCatching { c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
}

object DeviceHealth {
    fun vivo() = "${Build.MANUFACTURER} ${Build.BRAND}".lowercase().let { "vivo" in it || "iqoo" in it }
    fun restricted(c: Context) = Build.VERSION.SDK_INT >= 28 && c.getSystemService(ActivityManager::class.java).isBackgroundRestricted
    fun unrestricted(c: Context) = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)
}
