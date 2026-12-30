package life.os.mobile.protection

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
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
    private val refresh = Runnable { refresh() }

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
        refresh()
    }

    private fun status(now: Long = System.currentTimeMillis()) =
        Protection.status(config, true, Protection.link.value, now)

    private fun refresh() {
        if (scope == null) return
        val now = System.currentTimeMillis()
        config = Protection.load(this)
        issue = if (subscribe()) null else "Android didn't let AMAX watch the selected apps."
        val left = Protection.focusLeft(timer, now)
        Protection.report(ServiceLink(connected = true, focusing = left > 0, issue = issue))
        val status = status(now)
        ProtectionNotices.sync(this, config, status)
        main.removeCallbacks(refresh)
        val waits = listOfNotNull(
            (config.pausedUntil - now).takeIf { it > 0 },
            left.takeIf { config.focusOnly && it in 1 until Long.MAX_VALUE },
        )
        waits.minOrNull()?.let { main.postDelayed(refresh, it + 250) }
        if (status == ProtectionStatus.Active) queue() else cancelScan()
    }

    private fun subscribe(): Boolean = runCatching {
        val info = serviceInfo ?: AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                AccessibilityEvent.TYPE_VIEW_SELECTED or AccessibilityEvent.TYPE_VIEW_SCROLLED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            notificationTimeout = 100
        }
        // An empty filter would mean every app, so fall back to AMAX itself.
        info.packageNames = config.feeds.map { it.pkg }.ifEmpty { listOf(packageName) }.toTypedArray()
        info.flags = info.flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        serviceInfo = info
    }.isSuccess

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (scope == null) return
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

    override fun onInterrupt() = cancelScan()

    private fun detach() {
        main.removeCallbacksAndMessages(null)
        queued = false
        pending = null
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
        if (was && config.feeds.isNotEmpty() && Protection.hasAccess(this)) ProtectionNotices.disconnected(this)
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
