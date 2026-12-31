@file:Suppress("DEPRECATION")

package life.os.mobile.ui

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import life.os.mobile.protection.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class SnapchatTest : ProtectionBase() {
    private val pkg = SnapDetector.PKG
    @Before fun install() { SnapDiagnostics.versionOverride = 10 }
    @After fun reset() { SnapDiagnostics.versionOverride = null; SnapDiagnostics.checkUntil = 0; SnapTrace.clear(ctx) }

    private fun rules(vararg r: SnapRule) = Protection.update(ctx) { it.copy(snap = r.toSet()) }
    private fun status() = Protection.status(Protection.load(ctx), true, Protection.link.value, System.currentTimeMillis())
    private fun screen(id: String) = show(pkg, node(pkg, id))
    private fun snapTap(label: String, selected: Boolean = true): AccessibilityNodeInfo {
        return node(pkg, null, 100, selected).with2 {
            setBoundsInScreen(Rect(760, 1820, 980, 1980))
            isClickable = true
            contentDescription = label
        }
    }
    private fun snapTab(label: String, selected: Boolean = true): AccessibilityNodeInfo {
        val icon = node(pkg, null).with2 { setBoundsInScreen(Rect(20, 1850, 120, 1950)); contentDescription = label }
        return node(pkg, null, 100, selected, icon).with2 { setBoundsInScreen(Rect(0, 1820, 200, 1980)); isClickable = true }
    }
    private inline fun AccessibilityNodeInfo.with2(f: AccessibilityNodeInfo.() -> Unit) = this.also { f(it) }
    private fun scan(vararg k: AccessibilityNodeInfo) = SnapDetector.scan(node(pkg, null, 2000, false, *k))

    @Test fun detectsSectionsAndFailsOpen() {
        assertEquals(SnapSection.Spotlight, scan(node(pkg, "spotlight_viewer")).section)
        assertEquals(SnapSection.Discover, scan(node(pkg, "discover_feed")).section)
        assertEquals(SnapSection.Stories, scan(node(pkg, "story_viewer_root")).section)
        assertEquals(SnapSection.Spotlight, scan(snapTab("Spotlight, Tab 5 of 5")).section)
        assertEquals(SnapSection.Unknown, scan(snapTab("Spotlight, Tab 5 of 5", false)).section)
        assertEquals(SnapSection.Unknown, scan(node(pkg, "obfuscated")).section)
        assertEquals(SnapSection.Unknown, scan(node(pkg, "story_viewer", 300)).section)
        val both = scan(node(pkg, "camera_root"), snapTab("Spotlight"))
        assertTrue(both.conflict); assertEquals(SnapSection.Unknown, both.section)
        assertEquals("chat content is never entered", SnapSection.Essential, scan(node(pkg, "chat_container", 2000, false, node(pkg, "spotlight_viewer"))).section)
        assertEquals(SnapSection.Spotlight, scan(snapTap("spotlight tap")).section)
        assertEquals(SnapSection.Stories, scan(snapTap("stories tap")).section)
        assertEquals(SnapSection.Unknown, scan(snapTap("spotlight tap", selected = false)).section)
        assertEquals(SnapSection.Spotlight, SnapDetector.scan(node(pkg, null, 2000, false, snapTap("spotlight tap", selected = false)), SnapSection.Spotlight).section)
        assertEquals(SnapSection.Essential, SnapDetector.scan(node(pkg, null, 2000, false, node(pkg, "chat_message_list"), snapTap("spotlight tap", selected = false)), SnapSection.Spotlight).section)
        assertEquals(SnapSection.Discover, scan(node(pkg, null, 80, false).with2 { setBoundsInScreen(Rect(40, 220, 280, 300)); text = "Discover" }).section)
        assertEquals(SnapSection.Spotlight, SnapDetector.openedTab(snapTap("spotlight tap", selected = false)))
        assertEquals(SnapSection.Essential, SnapDetector.openedTab(snapTap("chat tap", selected = false)))
        assertNull(SnapDetector.openedTab(snapTap("Spotlight", selected = false)))
    }

    @Test fun eachSectionBlocksIndependentlyAndSparesChatAndCamera() {
        connect()
        val screens = mapOf(SnapRule.Spotlight to "spotlight_viewer", SnapRule.Discover to "discover_feed", SnapRule.Stories to "story_viewer")
        var expected = 0
        for ((rule, id) in screens) {
            rules(rule)
            screen("chat_container"); screen("camera_root"); show(pkg, snapTab("Chat, Tab 2 of 5"))
            screens.values.filter { it != id }.forEach { screen(it) }
            assertEquals(expected, backs)
            screen(id); screen(id)
            expected += 2
            assertEquals(expected, backs)
            assertTrue(SnapDiagnostics.last(ctx)!!.blocked)
        }
    }

    @Test fun unverifiedSectionsAreNotReportedActive() {
        rules(SnapRule.Spotlight)
        connect()
        assertEquals(ProtectionStatus.Unverified, status())
        assertNull(notice(ProtectionNotices.STATUS_ID))
        screen("obfuscated")
        assertTrue(SnapDiagnostics.last(ctx)!!.reason.contains("wasn't recognized"))
        SnapDiagnostics.startCheck()
        screen("spotlight_viewer"); screen("camera_root")
        assertEquals(0, backs)
        assertEquals(SnapSection.Spotlight, SnapDiagnostics.last(ctx)!!.section)
        SnapDiagnostics.stopCheck()
        assertEquals(ProtectionStatus.Active, status())
        assertNotNull(notice(ProtectionNotices.STATUS_ID))
        SnapDiagnostics.versionOverride = 11
        assertEquals("a Snapchat update needs a new check", ProtectionStatus.Unverified, status())
    }

    @Test fun currentSnapchatTabsBlockSectionsAndSpareChat() {
        rules(SnapRule.Spotlight, SnapRule.Stories, SnapRule.Discover)
        connect()
        show(pkg, node(pkg, "chat_message_list"), snapTap("chat tap"))
        show(pkg, snapTap("camera tap"))
        assertEquals(0, backs)
        show(pkg, snapTap("spotlight tap"))
        show(pkg, snapTap("stories tap"))
        assertEquals(2, backs)
    }

    @Test fun fullBlockSendsHome() {
        rules(SnapRule.All)
        connect()
        repeat(3) { screen("camera_root") }
        assertEquals(3, shadowOf(service).globalActionsPerformed.count { it == AccessibilityService.GLOBAL_ACTION_HOME })
    }

    @Test fun youtubeShortsStillBlockedAlongsideSnapchat() {
        app.prepare(); db { app.repo.startTimer() }
        enable(Feed.Shorts); rules(SnapRule.All)
        connect()
        await("timer loaded") { Protection.link.value.focusing }
        val yt = Feed.Shorts.pkg
        assertEquals(setOf(yt, pkg), service.info!!.packageNames.toSet())
        show(yt, node(yt, "watch_player"))
        assertEquals(0, backs)
        show(yt, node(yt, "reel_watch_player"))
        show(yt, node(yt, "reel_player_overlay"), node(yt, "reel_like_button", 100))
        assertEquals(2, backs)
        assertEquals("YouTube Shorts blocked", notice(ProtectionNotices.BLOCK_ID)!!.title())
    }

    @Test fun diagnosticTraceRecordsAnUnmatchedSnapchatScreen() {
        rules(SnapRule.Spotlight)
        connect()
        screen("obfuscated")
        val trace = SnapTrace.last(ctx)
        assertEquals(SnapDetector.PKG, trace.pkg)
        assertEquals(SnapDetector.PKG, trace.foreground)
        assertEquals("Unrecognized layout", trace.section)
        assertEquals("None", trace.rule)
        assertEquals("Not called", trace.action)
        assertTrue(trace.error.contains("wasn't recognized"))
        assertEquals(0, backs)
    }

    @Test fun fullDiagnosticsExportKeepsRealScanValues() {
        rules(SnapRule.Discover)
        connect()
        SnapTrace.start(ctx)
        screen("discover_feed")
        screen("obfuscated")
        val json = SnapTrace.report(ctx)
        assertEquals(life.os.mobile.BuildConfig.VERSION_NAME, json.getString("appVersion"))
        assertTrue(json.getString("deviceModel").isNotEmpty())
        assertTrue(json.getString("androidVersion").isNotEmpty())
        assertTrue(json.getJSONObject("groups").has("Discover"))
        assertTrue(json.getJSONObject("groups").has("Unrecognized layout"))
        val discover = json.getJSONObject("groups").getJSONArray("Discover").getJSONObject(0)
        assertEquals("Discover", discover.getString("matchedRule"))
        assertTrue(discover.getBoolean("backDispatched"))
        assertEquals("Blocked", discover.getString("decision"))
        val missed = json.getJSONObject("groups").getJSONArray("Unrecognized layout").getJSONObject(0)
        assertEquals("None", missed.getString("matchedRule"))
        assertFalse(missed.getBoolean("backDispatched"))
        assertTrue(missed.getString("reason").contains("wasn't recognized"))
        assertTrue(json.getJSONObject("eventGroups").length() > 0)
        assertTrue(SnapTrace.text(ctx).contains("Unrecognized layout"))
        SnapTrace.copy(ctx)
        val clip = ctx.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
        assertTrue(clip.contains("AMAX Snapchat diagnostics"))
        SnapTrace.stop(ctx)
        assertEquals(1, backs)
    }

    @Test fun probeKeepsSectionLabelsAndDropsOtherText() {
        val secret = node(pkg, null).with2 {
            setBoundsInScreen(Rect(40, 400, 900, 520))
            text = "private chat message"
        }
        val tab = snapTap("spotlight tap")
        val nodes = SnapDetector.probe(node(pkg, null, 2000, false, secret, tab, node(pkg, "spotlight_viewer")))
        assertTrue(nodes.any { it.id == "spotlight_viewer" })
        assertTrue(nodes.any { it.label.contains("spotlight", ignoreCase = true) })
        assertTrue(nodes.none { it.label.contains("private") })
    }

    @Test fun diagnosticsScreenExplainsResult() {
        rules(SnapRule.Discover)
        connect()
        screen("obfuscated")
        start("snap-check", seeded = false)
        see("Unrecognized layout")
        see("This layout wasn't recognized, so it was left open.")
        see("Copy full diagnostics")
        see("Export as TXT")
        see("Export as JSON")
        tap("Start layout check")
        see("Checking")
        tap("Stop check")
    }
}
