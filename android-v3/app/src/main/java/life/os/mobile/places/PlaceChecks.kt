package life.os.mobile.places

import android.content.Context
import life.os.mobile.core.common.LifeOsTime
import life.os.mobile.core.data.LifeOsRepository
import life.os.mobile.widget.Widgets
import java.time.format.DateTimeFormatter

/** Runs one place check and applies the office check-in and checkout rules. */
object PlaceChecks {
    private val clock = DateTimeFormatter.ofPattern("HH:mm")

    suspend fun run(context: Context, now: Long = System.currentTimeMillis()): PlaceResult {
        val app = context.applicationContext
        val state = PlaceStore.load(app)
        if (!state.checksOn || state.places.isEmpty()) {
            PlaceScheduler.cancel(app)
            return state.lastResult
        }
        val fix = PlaceLocator.current(app, now)
        val result = PlaceReading.classify(fix, state.places.values, System.currentTimeMillis())
        apply(app, result, now)
        PlaceScheduler.schedule(app)
        return result
    }

    suspend fun apply(context: Context, result: PlaceResult, now: Long = System.currentTimeMillis()) {
        val app = context.applicationContext
        val state = PlaceStore.load(app)
        val success = result != PlaceResult.Unavailable
        val (office, event) = PlaceReading.office(state.office, result)
        var session = office
        if (event == OfficeEvent.CheckedIn) {
            val stamp = stamp(app, now)
            session = session.copy(checkInDate = stamp.first, checkInTime = stamp.second)
            markCheckIn(app, stamp.first, stamp.second)
            PlaceNotices.checkedIn(app)
        }
        if (event == OfficeEvent.LeftOffice) PlaceNotices.leftOffice(app)
        if (event == OfficeEvent.Returned) PlaceNotices.clearCheckout(app)
        PlaceStore.save(
            app,
            state.copy(
                lastResult = result,
                lastAttemptAt = now,
                lastSuccessAt = if (success) now else state.lastSuccessAt,
                office = session,
            ),
        )
    }

    suspend fun markCheckout(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        val app = context.applicationContext
        val state = PlaceStore.load(app)
        if (!state.office.checkedIn) return false
        val date = state.office.checkInDate ?: stamp(app, now).first
        val end = stamp(app, now).second
        markCheckOut(app, date, state.office.checkInTime, end)
        PlaceStore.save(app, state.copy(office = OfficeSession()))
        PlaceNotices.checkoutDone(app)
        return true
    }

    private suspend fun markCheckIn(context: Context, date: String, start: String) {
        val repo = repository(context) ?: return
        val existing = repo.savedWorkDay(date)
        if (existing != null && existing.status in setOf("leave", "unpaid_leave", "day_off", "paid_leave")) return
        repo.saveWorkDay(
            date = date,
            status = "worked",
            units = existing?.units?.takeIf { it > 0 } ?: 1.0,
            startTime = existing?.startTime ?: start,
            endTime = existing?.endTime,
            breakMinutes = existing?.breakMinutes ?: 0,
            notes = existing?.notes.orEmpty(),
        )
    }

    private suspend fun markCheckOut(context: Context, date: String, start: String?, end: String) {
        val repo = repository(context) ?: return
        val existing = repo.savedWorkDay(date)
        if (existing != null && existing.status in setOf("leave", "unpaid_leave", "day_off", "paid_leave")) return
        repo.saveWorkDay(
            date = date,
            status = "worked",
            units = existing?.units?.takeIf { it > 0 } ?: 1.0,
            startTime = existing?.startTime ?: start,
            endTime = existing?.endTime ?: end,
            breakMinutes = existing?.breakMinutes ?: 0,
            notes = existing?.notes.orEmpty(),
        )
    }

    private suspend fun stamp(context: Context, now: Long): Pair<String, String> {
        val timezone = runCatching { Widgets.database(context).preferences().get()?.timezone }.getOrNull() ?: "Asia/Kolkata"
        val zone = LifeOsTime.zone(timezone)
        val instant = java.time.Instant.ofEpochMilli(now)
        val local = instant.atZone(zone)
        return local.toLocalDate().toString() to local.toLocalTime().format(clock)
    }

    private fun repository(context: Context): LifeOsRepository? =
        runCatching { Widgets.repository(context) }.getOrNull()
}
