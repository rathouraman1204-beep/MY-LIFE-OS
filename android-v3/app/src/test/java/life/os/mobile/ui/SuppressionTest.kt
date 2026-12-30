package life.os.mobile.ui

import android.app.Application
import android.app.Notification
import android.os.Process
import android.provider.Settings
import android.service.notification.StatusBarNotification
import life.os.mobile.protection.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

class FakeListener : LimitNotificationListener() {
    val held = mutableListOf<String>()
    override val dispatcher get() = kotlinx.coroutines.Dispatchers.Unconfined
    override fun hold(key: String, ms: Long) { held += key }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class SuppressionTest : ProtectionBase() {
    private val game = "com.example.game"
    private var used = 31 * 60_000L
    private lateinit var listener: FakeListener

    @Before fun setUp() {
        AppLimits.accessOverride = true
        AppLimits.usageOverride = { p, _ -> p.associateWith { used } }
        AppLimits.set(ctx, game, 30)
        listener = Robolectric.buildService(FakeListener::class.java).create().get()
    }
    @After fun clear() { listener.onDestroy(); AppLimits.accessOverride = null; AppLimits.usageOverride = null; Suppression.accessOverride = null }

    @Suppress("DEPRECATION")
    private fun post(pkg: String, category: String? = null, ongoing: Boolean = false): String {
        val n = Notification.Builder(ctx, "c").setSmallIcon(android.R.drawable.ic_dialog_info).setCategory(category).setOngoing(ongoing).build()
        val s = StatusBarNotification(pkg, pkg, listener.held.size + 1, null, 1000, 0, 0, n, Process.myUserHandle(), 0)
        listener.onNotificationPosted(s)
        return s.key
    }

    @Test fun holdsOnlyLimitedAppsOverTheirLimit() {
        Suppression.set(ctx, true); Suppression.accessOverride = true
        listener.onListenerConnected()
        assertEquals(ProtectionStatus.Active, Suppression.status(ctx))
        post(ctx.packageName); post("com.other"); post(game, Notification.CATEGORY_CALL); post(game, ongoing = true)
        used = 0; post(game)
        assertTrue(listener.held.isEmpty())
        used = 31 * 60_000L
        val key = post(game)
        assertEquals(listOf(key), listener.held)
        AppLimits.pause(ctx, game, System.currentTimeMillis() + 60_000); post(game)
        AppLimits.pause(ctx, game, 0)
        Suppression.set(ctx, false); post(game)
        assertEquals(1, listener.held.size)
    }

    @Test fun statusReflectsPermissionAndConnection() {
        assertEquals(ProtectionStatus.Off, Suppression.status(ctx))
        Suppression.set(ctx, true)
        assertEquals(ProtectionStatus.NeedsAccess, Suppression.status(ctx))
        Suppression.accessOverride = true
        assertEquals(ProtectionStatus.Disconnected, Suppression.status(ctx))
        listener.onListenerConnected()
        listener.onListenerDisconnected()
        assertEquals(ProtectionStatus.Disconnected, Suppression.status(ctx))
    }

    @Test fun accessIsExplainedOnlyWhenEnabled() {
        start("app-limits", seeded = false)
        assertFalse(exists("What Android allows"))
        tap("Hold notifications at the limit")
        see("What Android allows")
        assertNull(shadowOf(ctx as Application).peekNextStartedActivity())
        tap("Continue to settings")
        assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, shadowOf(ctx as Application).nextStartedActivity.action)
        tap("Hold notifications at the limit")
        assertFalse(Suppression.enabled(ctx))
    }
}
