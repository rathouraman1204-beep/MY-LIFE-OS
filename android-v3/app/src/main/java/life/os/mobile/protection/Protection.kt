package life.os.mobile.protection

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import life.os.mobile.core.common.DailyLogic
import life.os.mobile.core.database.ActiveTimerEntity
import java.time.LocalDate

enum class Feed(val key: String, val pkg: String, val label: String, val keeps: String) {
    Reels("reels", "com.instagram.android", "Instagram Reels", "Messages, posts, and the rest of Instagram stay available."),
    Shorts("shorts", "com.google.android.youtube", "YouTube Shorts", "Regular videos and search stay available."),
}

/** Known full-screen viewer IDs, carried over from V2. Unknown layouts are left alone. */
object FeedRules {
    private const val VIEWER = 1
    private const val PLAYER = 2
    private const val ACTION = 4

    private val tabs = setOf("clips_tab", "reels_tab")
    private val ids = mapOf(
        Feed.Reels to mapOf(
            VIEWER to setOf("clips_viewer_view_pager", "clips_viewer_viewpager", "clips_viewer_root", "clips_viewer_container", "clips_viewer_recycler_view", "clips_viewer_video_layout"),
            PLAYER to setOf("clips_video_container", "clips_video_layout"),
            ACTION to setOf("clips_viewer_like_button", "clips_viewer_comment_button", "clips_viewer_more_button", "clips_viewer_action_bar"),
        ),
        Feed.Shorts to mapOf(
            VIEWER to setOf("reel_watch_fragment_root", "reel_watch_player", "reel_player_page_container", "reel_watch_sequence_view_pager", "shorts_player"),
            PLAYER to setOf("reel_player_overlay", "reel_player_underlay"),
            ACTION to setOf("reel_like_button", "reel_comment_button", "reel_action_bar"),
        ),
    )

    fun feed(pkg: CharSequence?): Feed? = Feed.entries.find { it.pkg == pkg?.toString() }

    fun signal(feed: Feed, resource: String?, selected: Boolean, large: Boolean): Int {
        val prefix = "${feed.pkg}:id/"
        if (resource == null || !resource.startsWith(prefix)) return 0
        val id = resource.removePrefix(prefix)
        if (feed == Feed.Reels && id in tabs) return if (selected) VIEWER else 0
        val kind = ids.getValue(feed).entries.find { id in it.value }?.key ?: return 0
        return if (kind == ACTION || large) kind else 0
    }

    fun matches(signals: Int) = signals and VIEWER != 0 || signals and (PLAYER or ACTION) == (PLAYER or ACTION)
}

data class ProtectionConfig(
    val feeds: Set<Feed> = emptySet(),
    val focusOnly: Boolean = false,
    val pausedUntil: Long = 0,
    val alertOnBlock: Boolean = true,
    val showStatus: Boolean = true,
    val blockedToday: Int = 0,
    val snap: Set<SnapRule> = emptySet(),
    val snapVerified: Set<SnapRule> = emptySet(),
) {
    val anyFeedRule get() = feeds.isNotEmpty() || snap.isNotEmpty()
    /** Unverified Snapchat sections are watched but don't count as working protection. */
    val enforceable get() = feeds.isNotEmpty() || SnapRule.All in snap || snap.any { it in snapVerified }
}

/** What the running service reports. Only lives in memory, so it can't outlast the service. */
data class ServiceLink(val connected: Boolean = false, val focusing: Boolean = false, val issue: String? = null)

enum class ProtectionStatus(val title: String, val tone: String) {
    Off("Off", "muted"),
    NeedsAccess("Needs access", "warn"),
    Disconnected("Disconnected", "bad"),
    Problem("Needs attention", "bad"),
    Paused("Paused", "warn"),
    Waiting("Waiting for focus", "info"),
    Unverified("Not verified", "warn"),
    Active("Active", "ok"),
}

object Protection {
    const val PAUSE_MS = 15 * 60_000L
    private const val FILE = "amax_protection"

    private val _link = MutableStateFlow(ServiceLink())
    val link: StateFlow<ServiceLink> = _link
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision

    internal var onChanged: (() -> Unit)? = null
    internal var stopAccess: (() -> Unit)? = null

    /**
     * Turns off AMAX accessibility so a payment app can run. Android does not let an app
     * hide an enabled accessibility service, and AMAX cannot turn itself back on.
     */
    fun stopAccessibilityForPayment(): Boolean {
        val stop = stopAccess ?: return false
        stop()
        return true
    }

    /** Whether rules should be enforced now. Unverified sections can still be tried. */
    fun enforcing(config: ProtectionConfig, link: ServiceLink, now: Long) =
        status(config, true, link, now).let { it == ProtectionStatus.Active || it == ProtectionStatus.Unverified }

    fun status(config: ProtectionConfig, access: Boolean, link: ServiceLink, now: Long): ProtectionStatus = when {
        !config.anyFeedRule -> ProtectionStatus.Off
        !access -> ProtectionStatus.NeedsAccess
        !link.connected -> ProtectionStatus.Disconnected
        link.issue != null -> ProtectionStatus.Problem
        config.pausedUntil > now -> ProtectionStatus.Paused
        config.focusOnly && !link.focusing -> ProtectionStatus.Waiting
        !config.enforceable -> ProtectionStatus.Unverified
        else -> ProtectionStatus.Active
    }

    /** Milliseconds of focus left, Long.MAX_VALUE for a stopwatch, or 0 when not focusing. */
    fun focusLeft(timer: ActiveTimerEntity?, now: Long): Long {
        if (timer == null || timer.status != "running") return 0
        if (timer.mode != "pomodoro" || timer.targetDurationMs <= 0) return Long.MAX_VALUE
        return (timer.targetDurationMs - DailyLogic.timerElapsed(timer, now)).coerceAtLeast(0)
    }

    /** Reads Android's setting. AMAX never writes it. */
    fun hasAccess(context: Context): Boolean = runCatching {
        val me = ComponentName(context, FeedBlockerService::class.java)
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            .split(':').any { ComponentName.unflattenFromString(it) == me }
    }.getOrDefault(false)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(context: Context): ProtectionConfig {
        val p = prefs(context)
        return ProtectionConfig(
            feeds = Feed.entries.filter { p.getBoolean(it.key, false) }.toSet(),
            focusOnly = p.getBoolean("focus_only", false),
            pausedUntil = p.getLong("paused_until", 0),
            alertOnBlock = p.getBoolean("alert", true),
            showStatus = p.getBoolean("status", true),
            snap = SnapRule.entries.filter { p.getBoolean(it.key, false) }.toSet(),
            snapVerified = if (SnapRule.sections.any { p.getBoolean(it.key, false) }) SnapDiagnostics.verified(context) else emptySet(),
            blockedToday = if (p.getString("day", "") == LocalDate.now().toString()) p.getInt("count", 0) else 0,
        )
    }

    fun update(context: Context, change: (ProtectionConfig) -> ProtectionConfig) {
        val next = change(load(context))
        prefs(context).edit().apply {
            Feed.entries.forEach { putBoolean(it.key, it in next.feeds) }
            SnapRule.entries.forEach { putBoolean(it.key, it in next.snap) }
            putBoolean("focus_only", next.focusOnly)
            putLong("paused_until", if (!next.anyFeedRule) 0 else next.pausedUntil)
            putBoolean("alert", next.alertOnBlock)
            putBoolean("status", next.showStatus)
        }.apply()
        changed()
    }

    fun pause(context: Context, now: Long = System.currentTimeMillis()) = update(context) { it.copy(pausedUntil = now + PAUSE_MS) }
    fun resume(context: Context) = update(context) { it.copy(pausedUntil = 0) }

    /** Keeps one daily total. No history of apps or times is stored. */
    internal fun countBlock(context: Context) {
        val n = load(context).blockedToday + 1
        prefs(context).edit().putString("day", LocalDate.now().toString()).putInt("count", n).apply()
        _revision.value++
    }

    internal fun report(link: ServiceLink) { _link.value = link }
    internal fun touch() { _revision.value++ }
    fun changed() { _revision.value++; onChanged?.invoke() }
}
