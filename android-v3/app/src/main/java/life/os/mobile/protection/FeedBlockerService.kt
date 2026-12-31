package life.os.mobile.protection

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import life.os.mobile.core.common.Labels
import life.os.mobile.core.navigation.Routes
import life.os.mobile.feature.BlockInfo
import life.os.mobile.feature.BlockOverlay
import android.content.Intent
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import life.os.mobile.core.database.ActiveTimerEntity
import life.os.mobile.widget.Widgets

/**
 * Opt-in blocker for Instagram Reels and YouTube Shorts. It reads view IDs and sizes only,
 * never text, and asks Android to go back when a known full-screen viewer is open.
 */
open class FeedBlockerService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private var scope: CoroutineScope? = null
    private var config = ProtectionConfig()
    private var timer: ActiveTimerEntity? = null
    private var pending: Feed? = null
    private var pendingWindow = -1
    private var queued = false
    private var nextScan = 0L
    private var lastAlert = 0L
    private var issue: String? = null
    private val scan = Runnable { check() }
    private var other: String? = null
    private var otherWindow = -1
    private var otherQueued = false
    private var retried = false
    private var wasEnforcing = false
    private var snapNav: SnapSection? = null
    private val otherScan = Runnable { checkOther() }
    private val refresh = Runnable { refresh() }
    private var limits: List<AppLimit> = emptyList()
    private var web: WebRules? = null
    private var webOn = false
    private var limitPkg: String? = null
    private var limitCooldown = 0L
    private var recheckLimits = false
    private var limitJob: Job? = null
    private var listening = false
    private val overlay by lazy { BlockOverlay(this) }
    private val limitCheck = Runnable { checkLimit() }
    private val system = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) { overlay.hide(); stopLimitWatch() } else { recheckLimits = true; refresh() }
        }
    }

    public override fun onServiceConnected() {
        super.onServiceConnected()
        detach()
        Protection.onChanged = { refresh() }
        ProtectionNotices.clear(this, ProtectionNotices.RECOVERY_ID)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { s ->
            s.launch {
                runCatching { Widgets.database(applicationContext).study().observeTimer() }.getOrNull()
                    ?.catch { timer = null; refresh() }
                    ?.collect { timer = it; refresh() }
            }
        }
        val filter = IntentFilter().apply {
            listOf(Intent.ACTION_SCREEN_OFF, Intent.ACTION_USER_PRESENT, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_DATE_CHANGED).forEach(::addAction)
        }
        listening = runCatching { ContextCompat.registerReceiver(this, system, filter, ContextCompat.RECEIVER_NOT_EXPORTED) }.isSuccess
        refresh()
    }

    private fun status(now: Long = System.currentTimeMillis()) =
        Protection.status(config, true, Protection.link.value, now)

    private fun refresh() {
        if (scope == null) return
        val now = System.currentTimeMillis()
        config = Protection.load(this)
        webOn = WebFilter.load(this).browser
        if (webOn) scope?.launch { web = withContext(usageDispatcher) { WebFilter.rules(applicationContext) } } else web = null
        val before = limits
        limits = AppLimits.all(this)
        issue = if (subscribe()) null else "Android didn't let AMAX watch the selected apps."
        val left = Protection.focusLeft(timer, now)
        Protection.report(ServiceLink(connected = true, focusing = left > 0, issue = issue))
        val status = status(now)
        ProtectionNotices.sync(this, config, status)
        main.removeCallbacks(refresh)
        val waits = listOfNotNull(
            (config.pausedUntil - now).takeIf { it > 0 },
            left.takeIf { config.focusOnly && it in 1 until Long.MAX_VALUE },
            (SnapDiagnostics.checkUntil - now).takeIf { it > 0 },
            (SnapTrace.collectUntil(this) - now).takeIf { it > 0 },
            limits.map { it.pausedUntil - now }.filter { it > 0 }.minOrNull(),
        )
        waits.minOrNull()?.let { main.postDelayed(refresh, it + 250) }
        val enforcing = Protection.enforcing(config, Protection.link.value, now)
        // A timer or settings refresh must not Back again while the same viewer is still open.
        // Recheck only when blocking resumes, the same way Snapchat and the browser filter do.
        if (status == ProtectionStatus.Active) {
            if (!wasEnforcing) queue()
        } else cancelScan()
        if (other != null && enforcing && !wasEnforcing) queueOther()
        wasEnforcing = enforcing
        if (limits.isNotEmpty() && (limits != before || recheckLimits)) watchLimit(limitPkg ?: currentPackage(), 0)
        recheckLimits = false
    }

    protected open fun currentInfo(): AccessibilityServiceInfo? = serviceInfo
    protected open fun applyInfo(info: AccessibilityServiceInfo) { serviceInfo = info }

    private fun subscribe(): Boolean = runCatching {
        // Android returns nothing here when the service isn't bound.
        val info = currentInfo() ?: return false
        // An empty filter would mean every app, so fall back to AMAX itself.
        info.packageNames = (config.feeds.map { it.pkg } + watched()).distinct().ifEmpty { listOf(packageName) }.toTypedArray()
        info.flags = info.flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        applyInfo(info)
    }.isSuccess

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        SnapTrace.event(this, event)
        if (scope == null) {
            SnapTrace.window(this, event.packageName?.toString(), "Service received an event before it was connected.")
            return
        }
        val pkg = event.packageName?.toString()
        if (pkg != null && limits.any { it.pkg == pkg } && (pkg != limitPkg || event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)) watchLimit(pkg, 150)
        if (pkg != null && pkg != SnapDetector.PKG) snapNav = null
        if (pkg == SnapDetector.PKG && (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED || event.eventType == AccessibilityEvent.TYPE_VIEW_SELECTED)) {
            val source = event.source
            try { SnapDetector.openedTab(source)?.let { snapNav = it } } finally { source?.let { release(it) } }
        }
        if (pkg != null && watchesOther(pkg)) {
            other = pkg
            otherWindow = event.windowId
            retried = false
            queueOther()
        }
        val feed = FeedRules.feed(event.packageName)?.takeIf { it in config.feeds } ?: return
        val now = System.currentTimeMillis()
        // Handler delays pause in deep sleep, so recheck deadlines on the next event.
        if ((config.pausedUntil in 1..now) || (Protection.link.value.focusing && Protection.focusLeft(timer, now) == 0L)) {
            if (config.pausedUntil in 1..now) Protection.resume(this) else refresh()
        }
        if (status(now) != ProtectionStatus.Active) return
        pending = feed
        pendingWindow = event.windowId
        queue()
    }

    private fun queue() {
        if (queued || pending == null) return
        queued = true
        main.postDelayed(scan, maxOf(80, nextScan - SystemClock.uptimeMillis()))
    }

    private fun cancelScan() {
        main.removeCallbacks(scan)
        queued = false
    }

    private fun check() {
        queued = false
        nextScan = SystemClock.uptimeMillis() + 320
        val feed = pending ?: return
        if (Protection.focusLeft(timer, System.currentTimeMillis()) == 0L && config.focusOnly) return refresh()
        if (feed !in config.feeds || status() != ProtectionStatus.Active) return
        if (!getSystemService(PowerManager::class.java).isInteractive || getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        try {
            val root = activeRoot() ?: return
            val hit = try {
                feed.pkg == root.packageName?.toString() && (pendingWindow < 0 || root.windowId == pendingWindow) && isViewer(root, feed)
            } finally { release(root) }
            if (!hit) return
            nextScan = SystemClock.uptimeMillis() + 1500
            if (!performGlobalAction(GLOBAL_ACTION_BACK)) {
                fail("Android couldn't leave ${feed.label}. Try opening the app in full screen.")
                return
            }
            Protection.countBlock(this)
            val now = SystemClock.uptimeMillis()
            if (lastAlert == 0L || now - lastAlert > 10_000) {
                lastAlert = now
                ProtectionNotices.blocked(this, feed, config)
            }
        } catch (e: RuntimeException) {
            // Windows disappear mid-scan during transitions. The next event tries again.
        }
    }

    protected open fun activeRoot(): AccessibilityNodeInfo? = rootInActiveWindow

    private fun fail(message: String) {
        issue = message
        Protection.report(Protection.link.value.copy(issue = message))
        ProtectionNotices.sync(this, config, status())
    }

    private fun watched(): Set<String> = buildSet {
        if (config.snap.isNotEmpty() || SnapDiagnostics.checking() || SnapTrace.collecting(this@FeedBlockerService)) add(SnapDetector.PKG)
        limits.forEach { add(it.pkg) }
        if (webOn) addAll(Browsers.ids.keys)
    }

    private fun watchesOther(pkg: String) = (webOn && pkg in Browsers.ids) || pkg == SnapDetector.PKG && (config.snap.isNotEmpty() || SnapDiagnostics.checking() || SnapTrace.collecting(this))

    private fun currentPackage(): String? = runCatching { activeRoot()?.let { r -> r.packageName?.toString().also { release(r) } } }.getOrNull()

    private fun watchLimit(pkg: String?, delay: Long) {
        if (pkg == null || limits.none { it.pkg == pkg }) return
        limitPkg = pkg
        main.removeCallbacks(limitCheck)
        main.postDelayed(limitCheck, maxOf(delay, limitCooldown - SystemClock.uptimeMillis()))
    }

    private fun stopLimitWatch() {
        main.removeCallbacks(limitCheck)
        limitJob?.cancel()
        limitPkg = null
    }

    /** Runs while a limited app is in front, and wakes when its remaining time should run out. */
    private fun checkLimit() {
        val pkg = limitPkg ?: return
        val limit = limits.find { it.pkg == pkg }
        val now = System.currentTimeMillis()
        if (limit == null || limit.paused(now) || issue != null || !usable()) return stopLimitWatch()
        val front = currentPackage()
        if (front == null) return watchLimit(pkg, 1000)
        if (front != pkg) return stopLimitWatch()
        limitJob?.cancel()
        limitJob = scope?.launch {
            val used = withContext(usageDispatcher) { AppLimits.usage(applicationContext, setOf(pkg), now)?.get(pkg) }
            if (used == null) return@launch stopLimitWatch()
            val left = limit.limitMs - used
            if (left > 0) watchLimit(pkg, minOf(left + 500, 60_000, AppLimits.nextReset(now) - now + 500))
            else if (currentPackage() == pkg) blockLimit(limit, used, now)
        }
    }

    private fun blockLimit(limit: AppLimit, used: Long, now: Long) {
        stopLimitWatch()
        // Give Android a moment to leave the app before checking again.
        limitCooldown = SystemClock.uptimeMillis() + 1200
        if (!performGlobalAction(GLOBAL_ACTION_HOME)) return fail("Android couldn't leave ${AppLimits.label(this, limit.pkg)}.")
        Protection.countBlock(this)
        val name = AppLimits.label(this, limit.pkg)
        val info = BlockInfo("Daily limit reached", "$name is done for today", "You've used the time you set for this app.",
            listOf("Used today" to Labels.duration((used / 60_000).toInt()), "Daily limit" to Labels.duration(limit.minutes),
                "Resets" to "Midnight (${ProtectionNotices.time(this, AppLimits.nextReset(now))})"),
            "Manage limits", "Pause this limit for 15 minutes")
        val open = { runCatching { startActivity(Widgets.openIntent(this, Routes.Limits)) }; Unit }
        val shown = showPanel(AppLimits.theme(this), info, open) { AppLimits.pause(this, limit.pkg, System.currentTimeMillis() + Protection.PAUSE_MS) }
        if (!shown) open()
    }

    protected open fun showPanel(theme: String, info: BlockInfo, manage: () -> Unit, pause: () -> Unit) = overlay.show(theme, info, manage, pause)
    protected open val usageDispatcher: kotlinx.coroutines.CoroutineDispatcher get() = Dispatchers.IO

    private fun queueOther(delay: Long = 0) {
        if (otherQueued) return
        otherQueued = true
        main.postDelayed(otherScan, maxOf(80, delay, nextScan - SystemClock.uptimeMillis()))
    }

    private fun retryOther() {
        if (retried) return
        retried = true
        queueOther(450)
    }

    private fun usable() = getSystemService(PowerManager::class.java).isInteractive && !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private inline fun <T> withRoot(pkg: String, block: (AccessibilityNodeInfo) -> T): T? {
        val root = activeRoot() ?: return null
        try {
            if (root.packageName?.toString() != pkg || (otherWindow >= 0 && root.windowId != otherWindow)) return null
            return block(root)
        } finally { release(root) }
    }

    private fun checkOther() {
        otherQueued = false
        val pkg = other ?: return
        if (scope == null || !watchesOther(pkg) || !usable()) return
        val now = System.currentTimeMillis()
        if (config.pausedUntil in 1..now) Protection.resume(this)
        else if (Protection.link.value.focusing && Protection.focusLeft(timer, now) == 0L) refresh()
        try {
            nextScan = SystemClock.uptimeMillis() + 320
            if (pkg == SnapDetector.PKG && (config.snap.isNotEmpty() || SnapDiagnostics.checking() || SnapTrace.collecting(this))) checkSnap()
            else if (webOn && pkg in Browsers.ids) checkBrowser(pkg)
        } catch (e: RuntimeException) {
            // The window went away mid-scan.
        }
    }

    private fun checkSnap() {
        val checking = SnapDiagnostics.checking()
        val state = if (Protection.enforcing(config, Protection.link.value, System.currentTimeMillis())) ProtectionStatus.Active else status()
        if (!checking && SnapRule.All in config.snap && state == ProtectionStatus.Active) {
            withRoot(SnapDetector.PKG) { true } ?: run {
                val missed = activeRoot()
                SnapTrace.window(this, missed?.packageName?.toString(), "Snapchat window was not available for the full-app block.")
                missed?.let { release(it) }
                return retryOther()
            }
            val ok = leave(GLOBAL_ACTION_HOME, "Snapchat", "All of Snapchat is blocked in AMAX.")
            SnapTrace.action(this, ok, if (ok) "Home for full Snapchat block" else "Android refused Home")
            SnapDiagnostics.record(this, SnapScan(SnapSection.Unknown, "App opened"), if (ok) "All of Snapchat is blocked." else "Android couldn't leave Snapchat.", ok)
            return
        }
        val root = activeRoot()
        if (root == null) {
            SnapTrace.window(this, null, "No active window while Snapchat was in front.")
            return retryOther()
        }
        val foreground = root.packageName?.toString()
        val found = try {
            if (foreground != SnapDetector.PKG || (otherWindow >= 0 && root.windowId != otherWindow)) {
                SnapTrace.window(this, foreground, "Foreground window did not match Snapchat.")
                return retryOther()
            }
            SnapTrace.window(this, foreground)
            Triple(SnapDetector.scan(root, snapNav), SnapDetector.bottomLabels(root), if (SnapTrace.collecting(this)) runCatching { SnapDetector.probe(root) }.getOrDefault(emptyList()) else emptyList())
        } finally { release(root) }
        val scan = found.first
        if (scan.section == SnapSection.Essential) snapNav = null
        val (rule, reason) = SnapDiagnostics.reason(scan, config.snap, state, checking)
        SnapTrace.scan(this, scan, rule, reason, found.second)
        fun note(back: Boolean?, error: String) = SnapTrace.capture(this, scan, rule, reason, found.second, found.third, back, error)
        if (rule == null) {
            note(null, reason)
            SnapDiagnostics.record(this, scan, reason, false)
            if (scan.section == SnapSection.Unknown) retryOther()
            return
        }
        // Tabs share one window, so confirm the section is still showing.
        val again = withRoot(SnapDetector.PKG) { SnapDetector.scan(it, snapNav).let { next -> next.section to next.discover } }
        if (again != (scan.section to scan.discover)) {
            SnapTrace.window(this, foreground, "The Snapchat section changed before the block.")
            note(null, "The Snapchat section changed before the block.")
            return
        }
        val ok = leave(GLOBAL_ACTION_BACK, "Snapchat ${rule.label}", "AMAX took you back. Chat and camera are still available.")
        SnapTrace.action(this, ok, if (ok) "Back for ${rule.label}" else "Android refused Back")
        note(ok, if (ok) "" else "Android couldn't leave this screen.")
        SnapDiagnostics.record(this, scan, if (ok) reason else "Android couldn't leave this screen.", ok)
    }

    private fun checkBrowser(pkg: String) {
        val rules = web ?: return retryOther()
        if (issue != null) return
        val reason = withRoot(pkg) { root -> Browsers.read(root, pkg)?.let { rules.check(it) } } ?: return retryOther()
        if (withRoot(pkg) { root -> Browsers.read(root, pkg)?.let { rules.check(it) } } != reason) return
        nextScan = SystemClock.uptimeMillis() + 1500
        if (!performGlobalAction(GLOBAL_ACTION_BACK)) return
        Protection.countBlock(this)
        showPanel(AppLimits.theme(this), BlockInfo("Website filter", "This page is blocked", "AMAX took you back from a page that matches your filter.",
            listOf("Reason" to reason), "Manage website filter", null), { runCatching { startActivity(Widgets.openIntent(this, Routes.WebFilter)) } }, {})
    }

    private fun leave(action: Int, label: String, text: String): Boolean {
        nextScan = SystemClock.uptimeMillis() + 1500
        if (!performGlobalAction(action)) { fail("Android couldn't leave $label. Try opening the app in full screen."); return false }
        Protection.countBlock(this)
        val now = SystemClock.uptimeMillis()
        if (lastAlert == 0L || now - lastAlert > 10_000) {
            lastAlert = now
            ProtectionNotices.blocked(this, label, text, config)
        }
        return true
    }

    override fun onInterrupt() {
        cancelScan()
        main.removeCallbacks(otherScan)
        otherQueued = false
    }

    private fun detach() {
        main.removeCallbacksAndMessages(null)
        queued = false
        pending = null
        other = null
        limitPkg = null
        overlay.hide()
        if (listening) { runCatching { unregisterReceiver(system) }; listening = false }
        otherQueued = false
        snapNav = null
        SnapDiagnostics.checkUntil = 0
        if (scope == null) return
        scope?.cancel()
        scope = null
        Protection.onChanged = null
        Protection.report(ServiceLink())
        ProtectionNotices.clear(this, ProtectionNotices.STATUS_ID)
        ProtectionNotices.clear(this, ProtectionNotices.BLOCK_ID)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        val was = scope != null
        detach()
        // Turning the service off in Settings is deliberate. Only warn when access remains.
        if (was && (config.anyFeedRule || limits.isNotEmpty() || webOn) && Protection.hasAccess(this)) ProtectionNotices.disconnected(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        detach()
        super.onDestroy()
    }

    companion object {
        @Suppress("DEPRECATION")
        private fun release(node: AccessibilityNodeInfo) { if (android.os.Build.VERSION.SDK_INT < 33) node.recycle() }

        fun isViewer(root: AccessibilityNodeInfo, feed: Feed): Boolean {
            val frame = Rect().also { root.getBoundsInScreen(it) }
            if (frame.isEmpty) return false
            var remaining = 160
            val bounds = Rect()
            fun visit(node: AccessibilityNodeInfo, depth: Int): Int {
                remaining--
                if (depth > 24 || node.packageName?.toString() != feed.pkg) return 0
                var signals = 0
                val id = node.viewIdResourceName
                if (id != null && node.isVisibleToUser) {
                    node.getBoundsInScreen(bounds)
                    if (bounds.intersect(frame)) {
                        val large = bounds.height() >= frame.height() * 0.55 && bounds.width() >= frame.width() * 0.55
                        signals = FeedRules.signal(feed, id, node.isSelected, large)
                    }
                }
                var i = 0
                while (i < node.childCount && remaining > 0 && !FeedRules.matches(signals)) {
                    val child = node.getChild(i++)
                    if (child == null) { remaining--; continue }
                    try { signals = signals or visit(child, depth + 1) } finally { release(child) }
                }
                return signals
            }
            return FeedRules.matches(visit(root, 0))
        }
    }
}
