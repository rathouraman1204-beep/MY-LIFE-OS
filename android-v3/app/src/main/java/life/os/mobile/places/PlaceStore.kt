package life.os.mobile.places

import android.content.Context
import life.os.mobile.core.security.SecretStore
import org.json.JSONObject

/** Encrypted on-device place settings. Coordinates never go into the JSON backup. */
object PlaceStore {
    private const val KEY = "amax_places"
    @Volatile var override: PlaceState? = null
    @Volatile private var memory: PlaceState? = null

    fun load(context: Context): PlaceState {
        override?.let { return it }
        memory?.let { return it }
        val raw = life.os.mobile.diagnostics.PerfProbe.section("places.load") {
            runCatching { SecretStore(context.applicationContext).get(KEY) }.getOrNull()
        } ?: return PlaceState()
        return runCatching { decode(raw) }.getOrDefault(PlaceState()).also { memory = it }
    }

    fun save(context: Context, state: PlaceState) {
        val clean = state.copy(places = state.places.mapValues { (_, place) ->
            place.copy(radiusM = place.radiusM.coerceIn(PlaceReading.MIN_RADIUS_M, PlaceReading.MAX_RADIUS_M))
        })
        override = if (override != null) clean else override
        memory = clean
        runCatching { SecretStore(context.applicationContext).put(KEY, encode(clean)) }
    }

    fun clear(context: Context) {
        override = null
        memory = PlaceState()
        runCatching { SecretStore(context.applicationContext).delete(KEY) }
        PlaceScheduler.cancel(context)
        PlaceNotices.clear(context)
    }

    fun encode(state: PlaceState): String {
        val places = JSONObject()
        state.places.forEach { (id, place) ->
            places.put(id.key, JSONObject().put("lat", place.latitude).put("lng", place.longitude).put("radius", place.radiusM))
        }
        return JSONObject()
            .put("checksOn", state.checksOn)
            .put("places", places)
            .put("lastResult", state.lastResult.key)
            .put("lastSuccessAt", state.lastSuccessAt)
            .put("lastAttemptAt", state.lastAttemptAt)
            .put("nextCheckAt", state.nextCheckAt)
            .put("officeCheckedIn", state.office.checkedIn)
            .put("officeCheckoutPending", state.office.checkoutPending)
            .put("officeCheckInDate", state.office.checkInDate ?: "")
            .put("officeCheckInTime", state.office.checkInTime ?: "")
            .toString()
    }

    fun decode(raw: String): PlaceState {
        val json = JSONObject(raw)
        val placesJson = json.optJSONObject("places") ?: JSONObject()
        val places = PlaceId.entries.mapNotNull { id ->
            val item = placesJson.optJSONObject(id.key) ?: return@mapNotNull null
            val lat = item.optDouble("lat", Double.NaN)
            val lng = item.optDouble("lng", Double.NaN)
            if (!lat.isFinite() || !lng.isFinite()) return@mapNotNull null
            id to SavedPlace(id, lat, lng, item.optInt("radius", PlaceReading.DEFAULT_RADIUS_M))
        }.toMap()
        return PlaceState(
            checksOn = json.optBoolean("checksOn"),
            places = places,
            lastResult = PlaceResult.fromKey(json.optString("lastResult")),
            lastSuccessAt = json.optLong("lastSuccessAt"),
            lastAttemptAt = json.optLong("lastAttemptAt"),
            nextCheckAt = json.optLong("nextCheckAt"),
            office = OfficeSession(
                checkedIn = json.optBoolean("officeCheckedIn"),
                checkoutPending = json.optBoolean("officeCheckoutPending"),
                checkInDate = json.optString("officeCheckInDate").ifBlank { null },
                checkInTime = json.optString("officeCheckInTime").ifBlank { null },
            ),
        )
    }
}
