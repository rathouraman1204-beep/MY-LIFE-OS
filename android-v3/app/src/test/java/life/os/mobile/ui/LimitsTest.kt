package life.os.mobile.ui

import android.accessibilityservice.AccessibilityService
import android.content.Intent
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
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class LimitsTest : ProtectionBase() {
    private val game = "com.example.game"
    private var used = 0L
    private val homes get() = shadowOf(service).globalActionsPerformed.count { it == AccessibilityService.GLOBAL_ACTION_HOME }

    @Before fun usage() {
        app.prepare()
        AppLimits.accessOverride = true
        AppLimits.usageOverride = { pkgs, _ -> pkgs.associateWith { used } }
        AppLimits.set(ctx, game, 30)
    }
    @After fun clear() { AppLimits.accessOverride = null; AppLimits.usageOverride = null }

    @Test fun usageCountsSessionsAcrossMidnightAndShutdown() {
        val m = 60_000L
        val from = 100 * m
        val events = listOf(
            UsageEvent(game, from - 10 * m, AppLimits.RESUMED, "a"),
            UsageEvent(game, from + 5 * m, AppLimits.PAUSED, "a"),
            UsageEvent(game, from + 5 * m, AppLimits.RESUMED, "b"),
            UsageEvent(game, from + 5 * m, AppLimits.STOPPED, "a"),
            UsageEvent(game, from + 10 * m, AppLimits.PAUSED, "b"),
            UsageEvent("other", from + 11 * m, AppLimits.RESUMED),
            UsageEvent(game, from + 20 * m, AppLimits.RESUMED),
            UsageEvent("android", from + 25 * m, AppLimits.SHUTDOWN),
            UsageEvent(game, from + 40 * m, AppLimits.RESUMED),
        )
        assertEquals(mapOf(game to 20 * m), AppLimits.total(events, setOf(game), from, from + 45 * m))
    }

    @Test fun resetFollowsTheLocalDay() {
        val india = ZoneId.of("Asia/Kolkata")
        val t = ZonedDateTime.of(2026, 12, 30, 23, 0, 0, 0, india).toInstant().toEpochMilli()
        assertEquals(t + 3_600_000, AppLimits.nextReset(t, india))
        assertEquals(t - 23 * 3_600_000L, AppLimits.dayStart(t, india))
        assertEquals(t - (17 * 60 + 30) * 60_000L, AppLimits.dayStart(t, ZoneId.of("UTC")))
    }

    @Test fun expiryWhileOpenAndRepeatedReopening() {
        connect()
        used = 30 * 60_000L - 1000
        show(game)
        assertEquals(0, homes)
        used = 30 * 60_000L
        idle()
        assertEquals(1, homes)
        assertEquals("Daily limit reached", service.panel!!.badge)
        repeat(3) { show(game) }
        assertEquals(4, homes)
        used = 0 // a new day
        show(game)
        assertEquals(4, homes)
    }

    @Test fun userCanPauseAndAmaxIsNeverLimited() {
        AppLimits.set(ctx, ctx.packageName, 1)
        assertEquals(listOf(game), AppLimits.all(ctx).map { it.pkg })
        connect()
        used = 40 * 60_000L
        show(game)
        service.pausePanel()
        show(game)
        assertEquals(1, homes)
        show(ctx.packageName)
        assertEquals(1, homes)
    }

    @Test fun revokedUsageAccessStopsEnforcement() {
        connect()
        AppLimits.accessOverride = false
        used = 90 * 60_000L
        show(game)
        assertEquals(0, homes)
        assertEquals(ProtectionStatus.NeedsAccess, AppLimits.status(ctx, AppLimits.all(ctx), Protection.link.value))
        ProtectionHealth.check(ctx)
        assertNotNull(notice(ProtectionNotices.RECOVERY_ID))
    }

    @Test fun limitsSurviveRebootAndReconnect() {
        used = 31 * 60_000L
        access(true)
        ProtectionBootReceiver().onReceive(ctx, Intent(Intent.ACTION_BOOT_COMPLETED))
        ProtectionHealth.check(ctx)
        assertEquals("Feed protection stopped", notice(ProtectionNotices.RECOVERY_ID)!!.title())
        service = Robolectric.buildService(FakeBlocker::class.java).create().get()
        connect()
        show(game)
        assertEquals(1, homes)
        service.onUnbind(null)
        assertEquals(ProtectionStatus.Disconnected, AppLimits.status(ctx, AppLimits.all(ctx), Protection.link.value))
    }

    @Test fun screenShowsUsageAndExplainsPermission() {
        used = 20 * 60_000L
        connect()
        start("app-limits", seeded = false)
        see("Within limit")
        see("10m")
        AppLimits.accessOverride = false
        Protection.changed()
        tap("Allow usage access")
        see("What Android allows")
    }
}
