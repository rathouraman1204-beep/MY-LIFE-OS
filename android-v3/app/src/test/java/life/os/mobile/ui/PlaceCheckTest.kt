package life.os.mobile.ui

import android.app.NotificationManager
import kotlinx.coroutines.runBlocking
import life.os.mobile.places.PlaceChecks
import life.os.mobile.places.PlaceFix
import life.os.mobile.places.PlaceId
import life.os.mobile.places.PlaceLocator
import life.os.mobile.places.PlaceNotices
import life.os.mobile.places.PlaceResult
import life.os.mobile.places.PlaceState
import life.os.mobile.places.PlaceStore
import life.os.mobile.places.SavedPlace
import life.os.mobile.widget.Widgets
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class PlaceCheckTest : UiTest() {
    private val office = SavedPlace(PlaceId.Office, 12.9716, 77.5946)
    private val home = SavedPlace(PlaceId.Home, 12.9352, 77.6245)

    @After
    fun clearPlaces() {
        PlaceLocator.override = null
        PlaceStore.override = null
        Widgets.override = null
        PlaceStore.clear(app.context)
    }

    @Test
    fun officeArrivalChecksInAndLeavingAsksForCheckout() {
        start("places")
        Widgets.override = app.db to app.repo
        PlaceStore.override = PlaceState(checksOn = true, places = mapOf(PlaceId.Office to office, PlaceId.Home to home))
        val now = System.currentTimeMillis()
        PlaceLocator.override = { PlaceFix(office.latitude, office.longitude, 15f, now) }
        assertEquals(PlaceResult.Office, db { PlaceChecks.run(app.context, now) })
        val checked = PlaceStore.load(app.context)
        assertTrue(checked.office.checkedIn)
        assertFalse(checked.office.checkoutPending)
        val day = db { app.repo.savedWorkDay(app.today) }
        assertEquals("worked", day?.status)
        assertNotNull(day?.startTime)
        val notices = shadowOf(app.context.getSystemService(NotificationManager::class.java))
        assertEquals("Checked in at the office", notices.getNotification(PlaceNotices.CHECK_IN_ID).extras.getString("android.title"))

        PlaceLocator.override = { PlaceFix(home.latitude, home.longitude, 15f, System.currentTimeMillis()) }
        assertEquals(PlaceResult.Home, db { PlaceChecks.run(app.context) })
        val left = PlaceStore.load(app.context)
        assertTrue(left.office.checkedIn)
        assertTrue(left.office.checkoutPending)
        assertEquals("Checkout", notices.getNotification(PlaceNotices.CHECK_OUT_ID).extras.getString("android.title"))

        assertTrue(db { PlaceChecks.markCheckout(app.context) })
        val done = PlaceStore.load(app.context)
        assertFalse(done.office.checkedIn)
        assertNotNull(db { app.repo.savedWorkDay(app.today) }?.endTime)
    }

    @Test
    fun placesScreenCanSaveAndStaysOffTheBackup() {
        start("settings")
        tap("Places")
        see("Save current location")
        see("Home can ask whether you want to finish work there after cloud AI is ready.")
        PlaceStore.save(app.context, PlaceState(places = mapOf(PlaceId.Office to office)))
        val backup = db { life.os.mobile.core.data.BackupExporter(app.db).exportJson() }
        assertFalse(backup.contains("12.9716"))
        assertFalse(backup.contains("77.5946"))
    }
}
