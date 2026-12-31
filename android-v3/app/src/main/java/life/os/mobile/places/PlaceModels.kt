package life.os.mobile.places

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class PlaceId(val key: String, val label: String) {
    Home("home", "Home"),
    Office("office", "Office"),
    Gym("gym", "Gym"),
    ;

    companion object {
        fun fromKey(key: String?) = entries.find { it.key == key }
    }
}

enum class PlaceResult(val key: String, val label: String) {
    Home("home", "Home"),
    Office("office", "Office"),
    Gym("gym", "Gym"),
    Other("other", "Other location"),
    Unavailable("unavailable", "Location unavailable"),
    ;

    companion object {
        fun fromKey(key: String?) = entries.find { it.key == key } ?: Unavailable
        fun fromPlace(id: PlaceId) = when (id) {
            PlaceId.Home -> Home
            PlaceId.Office -> Office
            PlaceId.Gym -> Gym
        }
    }
}

data class SavedPlace(
    val id: PlaceId,
    val latitude: Double,
    val longitude: Double,
    val radiusM: Int = PlaceReading.DEFAULT_RADIUS_M,
)

data class PlaceFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyM: Float,
    val at: Long,
)

data class OfficeSession(
    val checkedIn: Boolean = false,
    val checkoutPending: Boolean = false,
    val checkInDate: String? = null,
    val checkInTime: String? = null,
)

enum class OfficeEvent { None, CheckedIn, LeftOffice, Returned }

data class PlaceState(
    val checksOn: Boolean = false,
    val places: Map<PlaceId, SavedPlace> = emptyMap(),
    val lastResult: PlaceResult = PlaceResult.Unavailable,
    val lastSuccessAt: Long = 0,
    val lastAttemptAt: Long = 0,
    val nextCheckAt: Long = 0,
    val office: OfficeSession = OfficeSession(),
)

/** Classifies a fix only when the reading is fresh, accurate, and clearly inside or outside each saved place. */
object PlaceReading {
    const val DEFAULT_RADIUS_M = 150
    const val MIN_RADIUS_M = 50
    const val MAX_RADIUS_M = 500
    const val MAX_ACCURACY_M = 100f
    const val MAX_AGE_MS = 120_000L

    fun distanceM(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Float {
        val earth = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2) * sin(dLng / 2)
        return (2 * earth * atan2(sqrt(a), sqrt(1 - a))).toFloat()
    }

    fun usable(fix: PlaceFix?, now: Long): Boolean {
        if (fix == null) return false
        if (!fix.accuracyM.isFinite() || fix.accuracyM <= 0f || fix.accuracyM > MAX_ACCURACY_M) return false
        val age = now - fix.at
        return age in 0..MAX_AGE_MS && fix.latitude in -90.0..90.0 && fix.longitude in -180.0..180.0
    }

    fun classify(fix: PlaceFix?, places: Collection<SavedPlace>, now: Long): PlaceResult {
        if (!usable(fix, now) || fix == null) return PlaceResult.Unavailable
        val confident = mutableListOf<Pair<SavedPlace, Float>>()
        var uncertain = false
        places.forEach { place ->
            val distance = distanceM(fix.latitude, fix.longitude, place.latitude, place.longitude)
            if (!distance.isFinite()) {
                uncertain = true
                return@forEach
            }
            when {
                distance + fix.accuracyM <= place.radiusM -> confident += place to distance
                distance - fix.accuracyM > place.radiusM -> Unit
                else -> uncertain = true
            }
        }
        if (confident.size == 1) return PlaceResult.fromPlace(confident[0].first.id)
        if (confident.size > 1) {
            val ranked = confident.sortedBy { it.second }
            val nearer = ranked[0]
            val next = ranked[1]
            return if (nearer.second + fix.accuracyM < next.second - fix.accuracyM) PlaceResult.fromPlace(nearer.first.id)
            else PlaceResult.Unavailable
        }
        return if (uncertain) PlaceResult.Unavailable else PlaceResult.Other
    }

    fun office(session: OfficeSession, result: PlaceResult): Pair<OfficeSession, OfficeEvent> = when {
        result == PlaceResult.Unavailable -> session to OfficeEvent.None
        result == PlaceResult.Office && !session.checkedIn -> session.copy(checkedIn = true, checkoutPending = false) to OfficeEvent.CheckedIn
        result == PlaceResult.Office && session.checkoutPending -> session.copy(checkoutPending = false) to OfficeEvent.Returned
        result != PlaceResult.Office && session.checkedIn && !session.checkoutPending ->
            session.copy(checkoutPending = true) to OfficeEvent.LeftOffice
        else -> session to OfficeEvent.None
    }
}
