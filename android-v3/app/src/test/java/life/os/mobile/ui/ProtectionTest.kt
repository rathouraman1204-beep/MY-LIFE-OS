@file:Suppress("DEPRECATION")

package life.os.mobile.ui

import androidx.compose.ui.test.*
import android.accessibilityservice.AccessibilityService
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import life.os.mobile.core.work.FocusNotice
import life.os.mobile.protection.*
import life.os.mobile.widget.Widgets
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

class FakeBlocker : FeedBlockerService() {
    var root: AccessibilityNodeInfo? = null
    var info: android.accessibilityservice.AccessibilityServiceInfo? = android.accessibilityservice.AccessibilityServiceInfo()
    var stopped = false
    override fun stopForPayment() { stopped = true }
    override fun activeRoot() = root
    var panel: life.os.mobile.feature.BlockInfo? = null
    var pausePanel: () -> Unit = {}
    override val usageDispatcher get() = kotlinx.coroutines.Dispatchers.Unconfined
    override fun showPanel(theme: String, info: life.os.mobile.feature.BlockInfo, manage: () -> Unit, pause: () -> Unit): Boolean { panel = info; pausePanel = pause; return true }
    override fun currentInfo() = info
    override fun applyInfo(info: android.accessibilityservice.AccessibilityServiceInfo) { this.info = info }
}

abstract class ProtectionBase : UiTest() {
    protected val ctx: Context get() = app.context
    protected val nm get() = ctx.getSystemService(NotificationManager::class.java)
    protected lateinit var service: FakeBlocker

    @Before fun bind() {
        Widgets.override = app.db to app.repo
        service = Robolectric.buildService(FakeBlocker::class.java).create().get()
    }
    @After fun unbind() { service.onDestroy(); Widgets.override = null }

    protected fun access(on: Boolean) = Settings.Secure.putString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        if (on) ComponentName(ctx, FeedBlockerService::class.java).flattenToString() else "")
    protected fun connect() { access(true); service.onServiceConnected(); idle() }
    protected fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
    protected fun notice(id: Int): Notification? = shadowOf(nm).getNotification(id)
    protected fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    protected fun Notification.press(label: String) { actions.first { it.title == label }.actionIntent.send(); idle() }
    protected fun enable(vararg feeds: Feed, focusOnly: Boolean = false) = Protection.update(ctx) { it.copy(feeds = feeds.toSet(), focusOnly = focusOnly) }
    protected val backs get() = shadowOf(service).globalActionsPerformed.count { it == AccessibilityService.GLOBAL_ACTION_BACK }

    protected fun node(pkg: String, id: String?, h: Int = 2000, selected: Boolean = false, vararg kids: AccessibilityNodeInfo) =
        AccessibilityNodeInfo.obtain().apply {
            packageName = pkg
            viewIdResourceName = id?.let { "$pkg:id/$it" }
            isVisibleToUser = true
            isSelected = selected
            setBoundsInScreen(Rect(0, 0, 1000, h))
            kids.forEach { shadowOf(this).addChild(it) }
        }

    protected fun show(pkg: String, vararg kids: AccessibilityNodeInfo) {
        service.root = node(pkg, null, 2000, false, *kids)
        service.onAccessibilityEvent(AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply { packageName = pkg })
        idle()
    }
    protected fun reels() = show(Feed.Reels.pkg, node(Feed.Reels.pkg, "clips_viewer_view_pager"))
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class ProtectionTest : ProtectionBase() {
    @Test fun activeRequiresAConnectedService() {
        val on = ProtectionConfig(setOf(Feed.Reels))
        assertEquals(ProtectionStatus.Off, Protection.status(ProtectionConfig(), true, ServiceLink(true), 0))
        assertEquals(ProtectionStatus.NeedsAccess, Protection.status(on, false, ServiceLink(true), 0))
        assertEquals(ProtectionStatus.Disconnected, Protection.status(on, true, ServiceLink(), 0))
        assertEquals(ProtectionStatus.Problem, Protection.status(on, true, ServiceLink(true, issue = "x"), 0))
        assertEquals(ProtectionStatus.Waiting, Protection.status(on.copy(focusOnly = true), true, ServiceLink(true), 0))
        assertEquals(ProtectionStatus.Active, Protection.status(on, true, ServiceLink(true), 0))
    }

    @Test fun detectionIgnoresMessagesThumbnailsAndOtherApps() {
        val ig = Feed.Reels.pkg; val yt = Feed.Shorts.pkg
        fun hit(f: Feed, vararg k: AccessibilityNodeInfo) = FeedBlockerService.isViewer(node(f.pkg, null, 2000, false, *k), f)
        assertTrue(hit(Feed.Reels, node(ig, "clips_tab", 100, true)))
        assertTrue(hit(Feed.Shorts, node(yt, "reel_player_overlay"), node(yt, "reel_like_button", 100)))
        assertFalse(hit(Feed.Reels, node(ig, "clips_tab", 100), node(ig, "direct_thread_root")))
        assertFalse(hit(Feed.Reels, node(ig, "clips_video_container", 500)))
        assertFalse(hit(Feed.Shorts, node(yt, "reel_player_overlay")))
        assertFalse(hit(Feed.Shorts, node(yt, "watch_player")))
        assertNull(FeedRules.feed("com.whatsapp"))
    }

    @Test fun blockingGoesBackAndNotifies() {
        enable(Feed.Reels)
        connect()
        assertArrayEquals(arrayOf(Feed.Reels.pkg), service.info!!.packageNames)
        val status = notice(ProtectionNotices.STATUS_ID)!!
        assertEquals("Feed protection is on", status.title())
        assertEquals(Notification.VISIBILITY_PRIVATE, status.visibility)
        assertEquals("AMAX", status.publicVersion.title())
        assertTrue(status.flags and Notification.FLAG_ONGOING_EVENT != 0)

        show(Feed.Shorts.pkg, node(Feed.Shorts.pkg, "reel_watch_player"))
        assertEquals(0, backs)
        reels()
        assertEquals(1, backs)
        assertEquals(1, Protection.load(ctx).blockedToday)
        val alert = notice(ProtectionNotices.BLOCK_ID)!!
        assertEquals("Instagram Reels blocked", alert.title())
        assertEquals(Notification.VISIBILITY_PRIVATE, alert.visibility)

        alert.press("Pause 15 min")
        assertEquals("Feed protection is paused", notice(ProtectionNotices.STATUS_ID)!!.title())
        reels()
        assertEquals(1, backs)
        notice(ProtectionNotices.STATUS_ID)!!.press("Resume now")
        // Resuming rechecks a viewer that is still open.
        assertEquals(2, backs)
    }

    @Test fun noFeedsMeansNoWatchingAndNoNotice() {
        connect()
        assertArrayEquals(arrayOf(ctx.packageName), service.info!!.packageNames)
        assertNull(notice(ProtectionNotices.STATUS_ID))
    }

    @Test fun unboundServiceIsNeverActive() {
        enable(Feed.Reels)
        service.info = null
        connect()
        assertNotNull(Protection.link.value.issue)
        assertNull(notice(ProtectionNotices.STATUS_ID))
        reels()
        assertEquals(0, backs)
    }

    @Test fun disconnectClearsStatusAndStaleActionsDoNothing() {
        enable(Feed.Reels)
        connect()
        val stale = notice(ProtectionNotices.STATUS_ID)!!
        service.onUnbind(null)
        assertFalse(Protection.link.value.connected)
        assertNull(notice(ProtectionNotices.STATUS_ID))
        assertEquals("Feed protection stopped", notice(ProtectionNotices.RECOVERY_ID)!!.title())
        nm.notify(ProtectionNotices.STATUS_ID, stale)
        stale.press("Pause 15 min")
        assertNull(notice(ProtectionNotices.STATUS_ID))
        assertEquals(0L, Protection.load(ctx).pausedUntil)
    }

    @Test fun blockingStillWorksWithoutNotifications() {
        shadowOf(nm).setNotificationsEnabled(false)
        enable(Feed.Reels)
        connect()
        reels()
        assertEquals(1, backs)
        assertTrue(shadowOf(nm).allNotifications.isEmpty())
    }

    @Test fun focusModeFollowsTheTimerAndItsControls() {
        app.prepare()
        enable(Feed.Reels, focusOnly = true)
        connect()
        reels()
        assertEquals(0, backs)
        db { app.repo.startTimer() }
        await("focusing") { Protection.link.value.focusing }
        reels()
        assertEquals(1, backs)
        val focus = notice(FocusNotice.ID)!!
        assertEquals(Notification.VISIBILITY_PRIVATE, focus.visibility)
        assertTrue(focus.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        focus.press("Pause")
        await("paused") { !Protection.link.value.focusing && notice(FocusNotice.ID)?.title() == "Focus paused" }
        assertNull(notice(ProtectionNotices.STATUS_ID))
        notice(FocusNotice.ID)!!.press("Resume")
        await("resumed") { Protection.link.value.focusing }
        notice(FocusNotice.ID)!!.press("Finish")
        await("finished") { notice(FocusNotice.ID) == null && !Protection.link.value.focusing }
    }

    @Test fun screenExplainsSetupRecoveryAndLimits() {
        start("protection", seeded = false)
        see("Off")
        tap("Instagram Reels")
        see("Allow accessibility access")
        tap("Continue to settings")
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, shadowOf(ctx as Application).nextStartedActivity.action)
        assertFalse("AMAX never grants access itself", Protection.hasAccess(ctx))
        see("Needs access")
        access(true); Protection.changed()
        see("Disconnected")
        connect()
        see("Active")
        tap("Pause for 15 minutes")
        see("Paused")
        rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(0)
        tap("Setup & help")
        see("What to expect")
    }

    @Test fun paymentPauseTurnsOffAccessibilityWithoutChangingBlocks() {
        enable(Feed.Reels)
        connect()
        start("protection", seeded = false)
        see("Payment apps")
        see("Paytm, Google Pay, PhonePe, WhatsApp Pay, and other payment apps stop working while AMAX accessibility is on.", substring = true)
        tap("Turn off AMAX accessibility")
        assertTrue(service.stopped)
        reels()
        assertEquals(1, backs)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class ProtectionCapture : ProtectionBase() {
    private val dir = System.getProperty("lifeos.screenshots").orEmpty()
    private fun open(theme: String) { assumeTrue(dir.isNotBlank()); start("protection", seeded = false, theme = theme) }
    @Test fun setup() { open("light"); tap("Instagram Reels"); app.save(dir, "protection-setup-light") }
    @Test fun disconnected() { assumeTrue(dir.isNotBlank()); enable(Feed.Reels); access(true); open("dark"); app.save(dir, "protection-disconnected-dark") }
    @Test fun active() { assumeTrue(dir.isNotBlank()); enable(Feed.Reels, Feed.Shorts); connect(); open("light"); app.save(dir, "protection-simulated-active-light") }
    @Test fun limits() { open("dark"); tap("Setup & help"); app.save(dir, "protection-help-dark") }
}
