package life.os.mobile

import life.os.mobile.places.OfficeEvent
import life.os.mobile.places.OfficeSession
import life.os.mobile.places.PlaceFix
import life.os.mobile.places.PlaceId
import life.os.mobile.places.PlaceReading
import life.os.mobile.places.PlaceResult
import life.os.mobile.places.SavedPlace
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaceReadingTest {
    private val office = SavedPlace(PlaceId.Office, 12.9716, 77.5946, 150)
    private val home = SavedPlace(PlaceId.Home, 12.9352, 77.6245, 150)
    private val now = 1_700_000_000_000L

    private fun fix(lat: Double, lng: Double, accuracy: Float = 20f, age: Long = 5_000) =
        PlaceFix(lat, lng, accuracy, now - age)

    @Test
    fun confidentOfficeIsOffice() {
        assertEquals(PlaceResult.Office, PlaceReading.classify(fix(12.9716, 77.5946), listOf(office, home), now))
    }

    @Test
    fun farAwayIsOther() {
        assertEquals(PlaceResult.Other, PlaceReading.classify(fix(13.05, 77.70), listOf(office, home), now))
    }

    @Test
    fun edgeOverlapIsUnavailable() {
        // About 150 m north of the office, with 20 m accuracy, so the circle crosses the edge.
        assertEquals(PlaceResult.Unavailable, PlaceReading.classify(fix(12.97295, 77.5946, 20f), listOf(office), now))
    }

    @Test
    fun staleOrRoughFixIsUnavailable() {
        assertEquals(PlaceResult.Unavailable, PlaceReading.classify(fix(12.9716, 77.5946, age = 180_000), listOf(office), now))
        assertEquals(PlaceResult.Unavailable, PlaceReading.classify(fix(12.9716, 77.5946, accuracy = 140f), listOf(office), now))
        assertEquals(PlaceResult.Unavailable, PlaceReading.classify(null, listOf(office), now))
    }

    @Test
    fun officeCheckInHappensOnceThenCheckoutWaitsForAConfidentLeave() {
        val start = OfficeSession()
        val (checked, first) = PlaceReading.office(start, PlaceResult.Office)
        assertEquals(OfficeEvent.CheckedIn, first)
        assertEquals(OfficeEvent.None, PlaceReading.office(checked, PlaceResult.Office).second)
        assertEquals(OfficeEvent.None, PlaceReading.office(checked, PlaceResult.Unavailable).second)
        val (left, leave) = PlaceReading.office(checked, PlaceResult.Home)
        assertEquals(OfficeEvent.LeftOffice, leave)
        assertEquals(OfficeEvent.None, PlaceReading.office(left, PlaceResult.Other).second)
        assertEquals(OfficeEvent.Returned, PlaceReading.office(left, PlaceResult.Office).second)
    }
}
