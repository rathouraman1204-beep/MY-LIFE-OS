package life.os.mobile.ui

import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import life.os.mobile.core.designsystem.ChromiumTheme
import life.os.mobile.feature.BlockInfo
import life.os.mobile.feature.BlockOverlay
import life.os.mobile.feature.BlockPanel
import life.os.mobile.protection.*
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlarmManager

private val sample = BlockInfo("Daily limit reached", "Games is done for today", "You've used the time you set for this app.",
    listOf("Used today" to "30m", "Daily limit" to "30m", "Resets" to "Midnight (12:00 AM)"), "Manage limits", "Pause this limit for 15 minutes")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BlockOverlayTest : ProtectionBase() {
    @Test fun overlayAttachesAndDetaches() {
        val o = BlockOverlay(service)
        assertTrue(o.show("dark", sample, {}, {}))
        idle()
        assertTrue(o.showing)
        o.hide()
        assertTrue(!o.showing)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class PhaseCapture : ProtectionBase() {
    private val dir = System.getProperty("lifeos.screenshots").orEmpty()
    @After fun clear() { AppLimits.accessOverride = null; AppLimits.usageOverride = null; SnapDiagnostics.versionOverride = null; Suppression.accessOverride = null }

    private fun both(name: String, route: String, setup: () -> Unit = {}, then: () -> Unit = {}) {
        assumeTrue(dir.isNotBlank())
        setup()
        start(route, seeded = false)
        then()
        app.save(dir, "$name-light")
        db { app.repo.updatePreferences { it.copy(theme = "dark") } }
        await("dark") { state.prefs?.theme == "dark" }
        app.save(dir, "$name-dark")
    }
    private fun scroll(text: String) { rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText(text)) }

    private fun snap() {
        SnapDiagnostics.versionOverride = 1
        enable(Feed.Shorts)
        Protection.update(ctx) { it.copy(snap = setOf(SnapRule.Spotlight, SnapRule.Discover)) }
        connect()
        show(SnapDetector.PKG, node(SnapDetector.PKG, "spotlight_viewer"))
    }
    @Test fun snapRules() = both("snap-rules", "protection", ::snap) { scroll("Snapchat diagnostics") }
    @Test fun snapCheck() = both("snap-check", "snap-check", ::snap)
    @Test fun limits() = both("limits", "app-limits", {
        AppLimits.accessOverride = true
        AppLimits.usageOverride = { _, _ -> mapOf("Games" to 31 * 60_000L, "Video" to 20 * 60_000L) }
        AppLimits.set(ctx, "Games", 30); AppLimits.set(ctx, "Video", 45)
        connect()
    })
    @Test fun suppression() = both("suppression", "app-limits", { AppLimits.accessOverride = true; Suppression.set(ctx, true) })
    @Test fun web() = both("web", "web-filter", { WebFilter.update(ctx) { it.copy(browser = true, keywords = setOf("casino")) }; connect() })
    @Test fun vpnSheet() = both("vpn-sheet", "web-filter", then = { tap("Turn on domain filter") })
    @Test fun focus() = both("focus-running", "focus", { ShadowAlarmManager.setCanScheduleExactAlarms(true) }) { db { app.repo.startTimer() } }
    @Test fun focusAlerts() = both("focus-alerts", "focus", { ShadowAlarmManager.setCanScheduleExactAlarms(false) }) { scroll("Always show controls on lock screen") }
    @Test fun panel() {
        assumeTrue(dir.isNotBlank())
        start(seeded = false)
        for (t in listOf("light", "dark")) {
            rule.runOnUiThread { rule.activity.setContent { ChromiumTheme(t) { BlockPanel(sample, {}, {}, {}) } } }
            app.save(dir, "block-panel-$t")
        }
    }
}
