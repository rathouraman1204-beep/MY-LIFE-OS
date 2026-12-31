@file:Suppress("DEPRECATION")

package life.os.mobile.ui

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.content.Intent
import android.provider.Settings
import life.os.mobile.core.work.FocusAlarms
import life.os.mobile.core.work.FocusNotice
import life.os.mobile.core.work.FocusReceiver
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class FocusAlarmTest : ProtectionBase() {
    private val am get() = ctx.getSystemService(AlarmManager::class.java)
    private fun alarm() = shadowOf(am).peekNextScheduledAlarm()
    private fun timer() = db { app.db.study().getTimer()!! }
    private fun act(a: String, token: String? = FocusAlarms.token(timer())) = db { FocusAlarms.handle(ctx, app.db, app.repo, a, token) }
    private fun expire() = db { val t = timer(); app.db.study().upsertTimer(t.copy(startedAtMs = System.currentTimeMillis() - t.targetDurationMs - 2000)) }

    @Before fun setUp() { app.prepare(); ShadowAlarmManager.setCanScheduleExactAlarms(true) }

    @Test fun actionsDriveTheTimerAndAlarm() {
        act(FocusAlarms.START)
        assertEquals(FocusAlarms.dueAt(timer()), alarm()!!.triggerAtMs)
        assertEquals(ShadowAlarmManager.WINDOW_EXACT, alarm()!!.windowLengthMs)
        val stale = FocusAlarms.token(timer())
        act(FocusAlarms.PAUSE)
        assertEquals("paused", timer().status)
        assertNull(alarm())
        act(FocusAlarms.STOP, stale)
        assertEquals("an outdated action is ignored", "paused", timer().status)
        act(FocusAlarms.RESUME)
        assertEquals("running", timer().status)
        act(FocusAlarms.STOP)
        assertEquals("idle", timer().status)
        assertNull(notice(FocusNotice.ID))
        assertNull(notice(FocusNotice.DONE_ID))
    }

    @Test fun deniedOrRevokedExactAccessFallsBack() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        act(FocusAlarms.START)
        assertNotEquals(ShadowAlarmManager.WINDOW_EXACT, alarm()!!.windowLengthMs)
        assertTrue(notice(FocusNotice.ID)!!.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("may be late"))
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        act(AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED, null)
        assertEquals(ShadowAlarmManager.WINDOW_EXACT, alarm()!!.windowLengthMs)
    }

    @Test fun dueAlarmSavesOnceAndAlerts() {
        act(FocusAlarms.START)
        expire()
        FocusAlarms.schedule(ctx, timer())
        act(FocusAlarms.DUE, "")
        act(FocusAlarms.DUE, "")
        assertEquals("idle", timer().status)
        val done = notice(FocusNotice.DONE_ID)!!
        assertEquals("Focus complete", done.title())
        assertNull(done.fullScreenIntent)
        done.press("Start again")
        await("restarted") { timer().status == "running" }
    }

    @Test fun rebootRestoresAlarmAndNotification() {
        act(FocusAlarms.START)
        am.cancel(FocusAlarms.intent(ctx, FocusAlarms.DUE)); nm.cancelAll()
        FocusReceiver().onReceive(ctx, Intent(Intent.ACTION_BOOT_COMPLETED))
        await("restored") { alarm() != null && notice(FocusNotice.ID) != null }
        expire()
        act(Intent.ACTION_BOOT_COMPLETED, null)
        assertEquals("idle", timer().status)
    }

    @Test fun lockScreenFollowsPrivacyUnlessOptedIn() {
        act(FocusAlarms.START)
        assertEquals(Notification.VISIBILITY_PRIVATE, notice(FocusNotice.ID)!!.visibility)
        FocusAlarms.setShowOnLockScreen(ctx, true)
        act("refresh", null)
        assertEquals(Notification.VISIBILITY_PUBLIC, notice(FocusNotice.ID)!!.visibility)
    }

    @Test fun screenExplainsExactAlarms() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        app.launch("focus")
        see("Best effort")
        tap("Allow exact alarms")
        see("What Android allows")
        tap("Continue to settings")
        assertEquals(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, shadowOf(ctx as Application).nextStartedActivity.action)
    }
}
