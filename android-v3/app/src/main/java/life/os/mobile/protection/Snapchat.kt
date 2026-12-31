package life.os.mobile.protection

import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.pm.PackageInfoCompat

enum class SnapRule(val key: String, val label: String) {
    Spotlight("spotlight", "Spotlight"),
    Discover("discover", "Discover"),
    Stories("stories", "Stories"),
    All("snap_all", "All of Snapchat");

    companion object { val sections = listOf(Spotlight, Discover, Stories) }
}

enum class SnapSection(val label: String, val rule: SnapRule? = null) {
    Spotlight("Spotlight", SnapRule.Spotlight),
    Discover("Discover", SnapRule.Discover),
    Stories("Stories", SnapRule.Stories),
    Essential("Chat, camera, or map"),
    Unknown("Unrecognized layout"),
}

/** Fixed labels and counts only. */
data class SnapScan(val section: SnapSection, val method: String = "", val nodes: Int = 0, val ids: Int = 0, val conflict: Boolean = false, val discover: Boolean = false)

/**
 * Experimental section detection carried over from V2. It uses view IDs and the labels of
 * selected navigation controls. It never reads node text and never enters chat or camera content.
 */
object SnapDetector {
    const val PKG = "com.snapchat.android"
    private const val PREFIX = "$PKG:id/"
    private val TAB = Regex("(?:bottom_|main_)?(?:nav(?:igation)?_|tab_)?(stories|story|spotlight|discover|camera|chats?|friends|map|conversation)(?:_nav_button|_tab_button|_tab|_button|_nav|_icon|_item|_tap)?")
    private val VIEWER = Regex("(?:snap_)?(spotlight|story|stories|discover)_(viewer|player|playback|feed|fragment|page|pager|view_pager)(?:_container|_root|_pager)?")
    private val ESSENTIAL = Regex("(chat|conversation|camera|friends_feed)_(root|container|fragment|viewfinder)")
    // Current Snapchat builds label the bottom tabs "spotlight tap", "stories tap", and "chat tap".
    private val LABEL = Regex("(?:selected[, ]+)?(stories|story|spotlight|discover|camera|chats?|map|snap map)(?:[, ]+(?:tap|tab|button|selected|[1-9] of [1-9]))*")
    private val CHAT_IDS = setOf("chat_message_list", "chat_input_text_field", "chat_input_bar_camera", "mention_bar", "start_audio_call", "start_video_call", "chat_note_record_button")
    private val CAMERA_IDS = setOf("nueva_nav_default_camera_button")

    private fun section(name: String) = when (name) {
        "story", "stories" -> SnapSection.Stories
        "spotlight" -> SnapSection.Spotlight
        "discover" -> SnapSection.Discover
        else -> SnapSection.Essential
    }

    /** The bottom-tab the user just opened. Reads only that control's short navigation label. */
    fun openedTab(node: AccessibilityNodeInfo?): SnapSection? {
        var current = node
        var owned = false
        try {
            repeat(4) {
                val n = current ?: return null
                navLabel(n.contentDescription)?.let { return it }
                navLabel(n.text)?.let { return it }
                val parent = n.parent
                if (owned) releaseNode(n)
                current = parent
                owned = parent != null
            }
            return null
        } finally {
            if (owned) current?.let { releaseNode(it) }
        }
    }

    private fun navLabel(text: CharSequence?): SnapSection? {
        if (text == null) return null
        val l = text.toString().trim().lowercase()
        if ("tap" !in l && "tab" !in l && "selected" !in l) return null
        return tabName(text)
    }

    private fun tabName(text: CharSequence?): SnapSection? {
        if (text == null || text.length > 56) return null
        val l = text.toString().trim().lowercase()
        return LABEL.matchEntire(l)?.let { section(it.groupValues[1]) }
    }

    fun signal(id: String, selected: Boolean, large: Boolean): SnapSection? {
        if (selected && ("tab" in id || "nav" in id)) TAB.matchEntire(id)?.let { return section(it.groupValues[1]) }
        if (!large) return null
        if (ESSENTIAL.matches(id)) return SnapSection.Essential
        val m = VIEWER.matchEntire(id) ?: return null
        val s = section(m.groupValues[1])
        return if (s == SnapSection.Stories && m.groupValues[2] !in setOf("viewer", "player", "playback")) null else s
    }

    fun label(text: CharSequence?, requireTab: Boolean): SnapSection? {
        val section = tabName(text) ?: return null
        if (requireTab) {
            val l = text.toString().trim().lowercase()
            if ("tab" !in l && "tap" !in l && "selected" !in l) return null
        }
        return section
    }

    fun scan(root: AccessibilityNodeInfo, opened: SnapSection? = null): SnapScan {
        val frame = Rect().also { root.getBoundsInScreen(it) }
        if (frame.isEmpty) return SnapScan(SnapSection.Unknown)
        var found: SnapSection? = null
        var method = ""
        var nodes = 0
        var ids = 0
        var conflict = false
        var essential = false
        var discover = false
        fun accept(s: SnapSection?, how: String) {
            if (s == null) return
            if (s == SnapSection.Essential) essential = true
            if (found != null && found != s) conflict = true
            found = s
            method = how
        }
        fun walk(n: AccessibilityNodeInfo, depth: Int, inherited: Int) {
            nodes++
            if (depth > 22 || conflict || n.packageName?.toString() != PKG || n.isEditable || n.isPassword) return
            val cls = n.className?.toString().orEmpty()
            if (cls.endsWith("WebView")) return
            var pass = 0
            if (n.isVisibleToUser) {
                val r = Rect().also { n.getBoundsInScreen(it) }
                if (r.intersect(frame)) {
                    val large = r.width() >= frame.width() * 0.6 && r.height() >= frame.height() * 0.58
                    val id = n.viewIdResourceName?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.lowercase()
                    if (id != null) ids++
                    val item = n.collectionItemInfo
                    @Suppress("DEPRECATION")
                    val selected = n.isSelected || (n.isCheckable && n.isChecked) || item?.isSelected == true || n.isAccessibilityFocused
                    val nav = id != null && ("nav" in id || "tab" in id)
                    val bottom = r.top >= frame.bottom - frame.height() * 0.24
                    val compact = r.height() < frame.height() * 0.28 && r.width() < frame.width() * 0.68
                    val control = selected && compact && (nav || item != null || n.isClickable || n.isCheckable || bottom)
                    if (id != null && (id in CHAT_IDS || id in CAMERA_IDS)) accept(SnapSection.Essential, "Chat or camera")
                    if (n.contentDescription?.toString()?.trim()?.equals("Take a Snap", ignoreCase = true) == true) accept(SnapSection.Essential, "Chat or camera")
                    val heading = tabName(n.contentDescription) ?: tabName(n.text)
                    if (heading == SnapSection.Discover && r.top < frame.top + frame.height() * 0.55 && !bottom) discover = true
                    val hit = id?.let { signal(it, selected, large) }
                    accept(hit, if (large) "Viewer layout" else "Selected tab")
                    if (hit == SnapSection.Essential && large) return
                    // Bottom tabs stay on screen together. Only the current tab identifies the section.
                    if (compact && (control || inherited > 0 || (bottom && selected))) {
                        id?.let { TAB.matchEntire(it) }?.let { accept(section(it.groupValues[1]), "Selected tab") }
                        val structural = nav || inherited > 0 || item != null || cls.endsWith("Button") || n.isCheckable || (n.isClickable && n.childCount > 0) || bottom
                        if (structural || n.isClickable) {
                            accept(label(n.contentDescription, !structural), "Selected tab label")
                            if (bottom) accept(label(n.text, false), "Selected tab label")
                        }
                        pass = if (control || (bottom && selected)) 2 else inherited - 1
                    }
                }
            }
            var i = 0
            while (i < n.childCount && nodes < 400 && !conflict) {
                val child = n.getChild(i++)
                if (child == null) { nodes++; continue }
                try { walk(child, depth + 1, pass) } finally { releaseNode(child) }
            }
        }
        walk(root, 0, 0)
        var section = if (conflict) SnapSection.Unknown else found ?: SnapSection.Unknown
        var how = if (conflict) "" else method
        // A tap on Spotlight, Stories, or Discover is enough when Snapchat does not mark the tab selected.
        if (section == SnapSection.Unknown && !essential && opened != null && opened != SnapSection.Essential && opened != SnapSection.Unknown) {
            section = opened
            how = "Opened tab"
        }
        if (section == SnapSection.Unknown && discover && !essential) {
            section = SnapSection.Discover
            how = "Discover"
        }
        return SnapScan(section, how, nodes, ids, conflict, discover)
    }

    data class SnapNode(
        val id: String,
        val cls: String,
        val selected: Boolean,
        val checked: Boolean,
        val collectionSelected: Boolean,
        val focused: Boolean,
        val clickable: Boolean,
        val bottom: Boolean,
        val label: String,
    )

    /**
     * Detection-only node facts. Message text, passwords, and editable fields are skipped.
     * A label is kept only when it already matches a Snapchat section or tab name.
     */
    fun probe(root: AccessibilityNodeInfo): List<SnapNode> {
        val frame = Rect().also { root.getBoundsInScreen(it) }
        if (frame.isEmpty) return emptyList()
        val found = mutableListOf<SnapNode>()
        fun remember(node: SnapNode) {
            if (found.size < 80) { found += node; return }
            val replace = found.indexOfFirst { !it.bottom && !it.selected && !it.focused && it.label.isEmpty() }
            if (replace >= 0 && (node.bottom || node.selected || node.focused || node.label.isNotEmpty())) found[replace] = node
        }
        fun walk(n: AccessibilityNodeInfo, depth: Int) {
            if (depth > 22 || n.packageName?.toString() != PKG || n.isEditable || n.isPassword) return
            val cls = n.className?.toString().orEmpty()
            if (cls.endsWith("WebView")) return
            if (n.isVisibleToUser) {
                val r = Rect().also { n.getBoundsInScreen(it) }
                if (r.intersect(frame)) {
                    val id = n.viewIdResourceName?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX).orEmpty()
                    val bottom = r.top >= frame.bottom - frame.height() * 0.24
                    val item = n.collectionItemInfo
                    val selected = n.isSelected
                    val collectionSelected = item?.isSelected == true
                    val focused = n.isAccessibilityFocused
                    val raw = listOf(n.contentDescription, n.text).mapNotNull { it?.toString()?.trim() }.firstOrNull { it.isNotEmpty() && it.length <= 56 }.orEmpty()
                    val label = if (raw.isNotEmpty() && (tabName(raw) != null || navLabel(raw) != null)) raw else ""
                    if (id.isNotEmpty() || label.isNotEmpty() || selected || n.isChecked || collectionSelected || focused || (bottom && (n.isClickable || n.isCheckable))) {
                        remember(SnapNode(id, cls.substringAfterLast('.'), selected, n.isChecked, collectionSelected, focused, n.isClickable, bottom, label))
                    }
                }
            }
            var i = 0
            while (i < n.childCount) {
                val child = n.getChild(i++) ?: continue
                try { walk(child, depth + 1) } finally { releaseNode(child) }
            }
        }
        walk(root, 0)
        return found
    }

    /** Short labels from the bottom navigation band only. Used by the diagnostic screen. */
    fun bottomLabels(root: AccessibilityNodeInfo): String {
        val frame = Rect().also { root.getBoundsInScreen(it) }
        if (frame.isEmpty) return ""
        val found = linkedSetOf<String>()
        fun walk(n: AccessibilityNodeInfo, depth: Int) {
            if (depth > 22 || found.size >= 8 || n.packageName?.toString() != PKG || n.isEditable || n.isPassword) return
            if (n.isVisibleToUser) {
                val r = Rect().also { n.getBoundsInScreen(it) }
                if (r.intersect(frame) && r.top >= frame.bottom - frame.height() * 0.24) {
                    listOf(n.contentDescription, n.text).forEach { raw ->
                        val label = raw?.toString()?.trim().orEmpty()
                        if (label.isNotEmpty() && label.length <= 40) found += label
                    }
                }
            }
            var i = 0
            while (i < n.childCount && found.size < 8) {
                val child = n.getChild(i++) ?: continue
                try { walk(child, depth + 1) } finally { releaseNode(child) }
            }
        }
        walk(root, 0)
        return found.joinToString(" | ")
    }
}

@Suppress("DEPRECATION")
internal fun releaseNode(node: AccessibilityNodeInfo) { if (Build.VERSION.SDK_INT < 33) node.recycle() }

data class SnapReport(val at: Long, val section: SnapSection, val method: String, val reason: String, val blocked: Boolean, val nodes: Int, val ids: Int)

/** One replaceable diagnostic snapshot, plus which sections this Snapchat version has revealed. */
object SnapDiagnostics {
    const val CHECK_MS = 60_000L
    @Volatile var checkUntil = 0L
    @Volatile var versionOverride: Long? = null

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("amax_snap_check", Context.MODE_PRIVATE)

    fun version(c: Context): Long? = versionOverride ?: runCatching { PackageInfoCompat.getLongVersionCode(c.packageManager.getPackageInfo(SnapDetector.PKG, 0)) }.getOrNull()

    fun checking(now: Long = System.currentTimeMillis()) = checkUntil > now

    fun startCheck() { checkUntil = System.currentTimeMillis() + CHECK_MS; Protection.changed() }
    fun stopCheck() { checkUntil = 0; Protection.changed() }

    /** A section counts as detectable only after it was seen in the installed Snapchat version. */
    fun verified(c: Context): Set<SnapRule> {
        val v = version(c) ?: return emptySet()
        val p = prefs(c)
        return SnapRule.sections.filter { p.getLong("seen_${it.key}", -1) == v }.toSet()
    }

    fun reason(scan: SnapScan, rules: Set<SnapRule>, status: ProtectionStatus, checking: Boolean): Pair<SnapRule?, String> {
        val rule = scan.section.rule
        return when {
            checking -> null to "Layout check in progress, so nothing is blocked."
            SnapRule.All in rules && status == ProtectionStatus.Active -> SnapRule.All to "All of Snapchat is blocked."
            scan.conflict -> null to "Signals disagreed, so the screen was left open."
            scan.section == SnapSection.Unknown -> null to "This layout wasn't recognized, so it was left open."
            rule == null -> null to "Chat, camera, and map stay available."
            rule !in rules && !(scan.discover && SnapRule.Discover in rules) -> null to "${rule.label} blocking is off."
            status != ProtectionStatus.Active -> null to "Protection status: ${status.title}."
            rule in rules -> rule to "${rule.label} blocking is on."
            else -> SnapRule.Discover to "Discover blocking is on."
        }
    }

    fun record(c: Context, scan: SnapScan, reason: String, blocked: Boolean) {
        val p = prefs(c)
        val rule = scan.section.rule
        val v = if (rule != null) version(c) else null
        val fresh = rule != null && v != null && p.getLong("seen_${rule.key}", -1) != v
        val last = last(c)
        // Keep the informative result when the user passes back through the camera.
        val keep = last != null && !fresh && rule == null && !blocked && (checking() && last.at >= checkUntil - CHECK_MS && last.section.rule != null ||
            last.blocked && System.currentTimeMillis() - last.at < 5_000)
        if (keep || (!fresh && last != null && last.section == scan.section && last.reason == reason)) return
        p.edit().apply {
            if (fresh) putLong("seen_${rule!!.key}", v!!)
            putLong("at", System.currentTimeMillis()).putString("section", scan.section.name).putString("method", scan.method)
                .putString("reason", reason).putBoolean("blocked", blocked).putInt("nodes", scan.nodes).putInt("ids", scan.ids)
        }.apply()
        if (fresh) Protection.changed() else Protection.touch()
    }

    fun last(c: Context): SnapReport? {
        val p = prefs(c)
        val s = SnapSection.entries.find { it.name == p.getString("section", null) } ?: return null
        return SnapReport(p.getLong("at", 0), s, p.getString("method", "").orEmpty(), p.getString("reason", "").orEmpty(), p.getBoolean("blocked", false), p.getInt("nodes", 0), p.getInt("ids", 0))
    }
}
