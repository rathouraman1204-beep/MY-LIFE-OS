package life.os.mobile

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import life.os.mobile.core.cloud.CloudConflict
import life.os.mobile.core.cloud.CloudMapper
import life.os.mobile.core.cloud.CloudPayloadCache
import life.os.mobile.core.data.LifeOsRepository
import life.os.mobile.core.database.LifeOsDatabase
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CloudSyncTest {
    @Test
    fun conflictRulesKeepNewerPendingLocalChanges() {
        assertEquals(
            CloudConflict.Action.CONFLICT_KEEP_LOCAL,
            CloudConflict.decide("2026-12-01T00:00:00Z", "2026-12-03T00:00:00Z", "2026-12-02T00:00:00Z", null, true),
        )
        assertEquals(
            CloudConflict.Action.CONFLICT_APPLY_REMOTE,
            CloudConflict.decide("2026-12-01T00:00:00Z", "2026-12-02T00:00:00Z", "2026-12-03T00:00:00Z", null, true),
        )
        assertEquals(
            CloudConflict.Action.DELETE,
            CloudConflict.decide("2026-12-01T00:00:00Z", null, "2026-12-02T00:00:00Z", "2026-12-02T00:00:00Z", true),
        )
        assertEquals(
            CloudConflict.Action.APPLY,
            CloudConflict.decide(null, null, "2026-12-02T00:00:00Z", null, false),
        )
    }

    @Test
    fun v2PayloadsMapIntoRoomWithoutLosingIdsOrAmounts() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        val mapper = CloudMapper(db, CloudPayloadCache(context))
        mapper.apply(
            "accounts",
            "acc-1",
            JSONObject("""{"id":"acc-1","name":"Wallet","type":"bank","openingBalanceMinor":100000,"color":"#C4AAF2","isArchived":false,"createdAt":"2026-12-01T00:00:00Z","updatedAt":"2026-12-01T00:00:00Z"}"""),
            "2026-12-01T00:00:00Z",
        )
        mapper.apply(
            "transactions",
            "tx-1",
            JSONObject("""{"id":"tx-1","type":"expense","amountMinor":1536200,"accountId":"acc-1","category":"Food","date":"2026-12-02","occurredAt":"2026-12-02T10:00:00Z","description":"Lunch","isRecurring":false,"recurrenceRule":"none","createdAt":"2026-12-02T10:00:00Z","updatedAt":"2026-12-02T10:00:00Z"}"""),
            "2026-12-02T10:00:00Z",
        )
        mapper.apply(
            "workDays",
            "2026-12-02",
            JSONObject("""{"id":"2026-12-02","status":"worked","units":1,"breakMinutes":30,"notes":"","updatedAt":"2026-12-02T18:00:00Z"}"""),
            "2026-12-02T18:00:00Z",
        )
        mapper.apply(
            "loans",
            "loan-1",
            JSONObject("""{"id":"loan-1","name":"Bike","emiMinor":250000,"paidInstallments":2,"startDate":"2026-01-01","paymentDay":5,"createdAt":"2026-01-01T00:00:00Z","updatedAt":"2026-12-01T00:00:00Z"}"""),
            "2026-12-01T00:00:00Z",
        )
        mapper.apply("transactions", "tx-1", JSONObject("""{"id":"tx-1","type":"expense","amountMinor":1536200,"accountId":"acc-1","category":"Food","date":"2026-12-02","occurredAt":"2026-12-02T10:00:00Z","description":"Lunch","isRecurring":false,"recurrenceRule":"none","createdAt":"2026-12-02T10:00:00Z","updatedAt":"2026-12-02T10:00:00Z"}"""), "2026-12-02T10:00:00Z")

        assertEquals("Wallet", db.accounts().get("acc-1")?.name)
        assertEquals(1, db.transactions().all().size)
        assertEquals(1_536_200L, db.transactions().get("tx-1")?.amountMinor)
        assertEquals("worked", db.work().allDays().single().status)
        assertEquals(250_000L, db.financeExtra().getLoan("loan-1")?.emiMinor)
        val encoded = mapper.encode("transactions", "tx-1")
        assertEquals("tx-1", encoded?.getString("id"))
        assertEquals(1_536_200L, encoded?.getLong("amountMinor"))
        mapper.deleteLocal("transactions", "tx-1")
        assertEquals(0, db.transactions().all().size)
        db.close()
    }

    @Test
    fun studySessionsAreQueuedForSync() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        val repository = LifeOsRepository(db, context)
        repository.initialize()
        repository.logStudySession("general", 25, "2026-12-02", "Focus")
        val session = db.study().allSessions().single()
        assertTrue(db.outbox().all().any { it.tableName == "studySessions" && it.recordId == session.id && it.op == "upsert" })
        repository.deleteStudySession(session.id)
        assertTrue(db.outbox().all().any { it.tableName == "studySessions" && it.recordId == session.id && it.op == "delete" })
        assertFalse(db.study().allSessions().any { it.id == session.id })
        db.close()
    }
}
