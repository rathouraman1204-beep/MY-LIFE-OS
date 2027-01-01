package life.os.mobile.core.cloud

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import life.os.mobile.core.database.LifeOsDatabase
import life.os.mobile.core.prefs.DevicePreferences
import life.os.mobile.core.work.OutboxWorker
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

data class CloudDashboard(
    val connected: Boolean = false,
    val signedIn: Boolean = false,
    val email: String? = null,
    val detail: String = "Sign in to load cloud records.",
    val cloudRecords: Int = 0,
    val localRecords: Int = 0,
    val pending: Int = 0,
    val failed: Int = 0,
    val lastSuccessAt: Long = 0,
    val lastAttemptAt: Long = 0,
    val progress: String = "Idle",
    val errors: List<String> = emptyList(),
    val conflicts: List<String> = emptyList(),
    val running: Boolean = false,
)

@Singleton
class CloudSync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: LifeOsDatabase,
    private val session: CloudSession,
    private val devicePreferences: DevicePreferences,
) {
    private val mutex = Mutex()
    private val prefs = context.getSharedPreferences("life_os_v3_cloud_sync", Context.MODE_PRIVATE)
    private val cache = CloudPayloadCache(context)
    private val mapper = CloudMapper(db, cache)
    private val _dashboard = MutableStateFlow(CloudDashboard())
    val dashboard: StateFlow<CloudDashboard> = _dashboard

    suspend fun refreshStatus(detail: String? = null) {
        val status = session.status()
        _dashboard.value = snapshot(
            connected = online(),
            signedIn = status.signedIn,
            email = status.email,
            detail = detail ?: status.detail,
            running = _dashboard.value.running,
            progress = _dashboard.value.progress,
        )
    }

    suspend fun restoreAndSync(): String {
        if (!session.accessToken().isNullOrBlank() || !session.refreshToken().isNullOrBlank()) {
            if (session.accessToken().isNullOrBlank()) session.restore()
            else session.ensureFreshSession()
        }
        refreshStatus()
        return if (session.status().signedIn) syncNow(fullPull = cursor() == 0L) else session.status().detail
    }

    suspend fun syncNow(fullPull: Boolean = false): String = mutex.withLock {
        val attemptAt = System.currentTimeMillis()
        prefs.edit().putLong(LAST_ATTEMPT, attemptAt).apply()
        _dashboard.value = snapshot(progress = "Starting sync", running = true, detail = "Sync in progress.")
        if (!online()) {
            val message = "No internet connection. Local changes stay queued."
            rememberFailure(message)
            refreshStatus(message)
            _dashboard.value = _dashboard.value.copy(running = false, progress = "Waiting for a connection")
            return message
        }
        session.ensureFreshSession()?.let {
            rememberFailure(it)
            refreshStatus(it)
            _dashboard.value = _dashboard.value.copy(running = false, progress = "Sign-in required")
            return it
        }
        if (CloudSession.uiTestSignedIn) {
            refreshStatus("UI test session. Cloud sync is skipped.")
            _dashboard.value = _dashboard.value.copy(running = false, progress = "Idle")
            return "UI test session. Cloud sync is skipped."
        }
        if (!session.status().signedIn) {
            val message = "Sign in first."
            refreshStatus(message)
            _dashboard.value = _dashboard.value.copy(running = false, progress = "Sign-in required")
            return message
        }
        session.requireOwner()?.let {
            rememberFailure(it)
            refreshStatus(it)
            _dashboard.value = _dashboard.value.copy(running = false, progress = "Owner check failed")
            return it
        }
        return try {
            _dashboard.value = _dashboard.value.copy(progress = "Downloading cloud records")
            val pulled = pull(fullPull || cursor() == 0L)
            dropUnusedSeedAccount()
            _dashboard.value = _dashboard.value.copy(progress = "Uploading local changes")
            val pushed = push()
            val cloudCount = countCloud()
            prefs.edit()
                .putLong(LAST_SUCCESS, System.currentTimeMillis())
                .putInt(CLOUD_COUNT, cloudCount)
                .putString(LAST_ERROR, "")
                .apply()
            val message = "Synced. Downloaded $pulled changes and uploaded $pushed records."
            refreshStatus(message)
            _dashboard.value = _dashboard.value.copy(running = false, progress = "Idle", cloudRecords = cloudCount)
            message
        } catch (error: Exception) {
            val message = error.message ?: "Sync failed."
            rememberFailure(message)
            refreshStatus(message)
            _dashboard.value = _dashboard.value.copy(running = false, progress = "Failed")
            message
        }
    }

    suspend fun retryFailed(): String {
        prefs.edit().putString(FAILED_IDS, "[]").apply()
        return syncNow(fullPull = false)
    }

    suspend fun refreshCloud(): String = syncNow(fullPull = true)

    fun errors(): List<String> = readList(ERRORS)
    fun conflicts(): List<String> = readList(CONFLICTS)

    fun schedule() = enqueue(context)

    private suspend fun pull(fullPull: Boolean): Int {
        val token = session.accessToken() ?: error("Sign in first.")
        val userId = session.userId() ?: error("The signed-in session has no user id.")
        var cursor = if (fullPull) 0L else cursor()
        var applied = 0
        while (true) {
            val path = "/rest/v1/life_os_records?select=user_id,table_name,record_id,payload,updated_at,deleted_at,server_seq" +
                "&user_id=eq.$userId&server_seq=gt.$cursor&order=server_seq.asc&limit=${CloudConfig.PAGE_SIZE}"
            val response = CloudHttp.request("GET", path, token)
            if (!response.ok) error("Could not download records. ${response.body.take(180)}")
            val rows = response.jsonArray()
            if (rows.length() == 0) break
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                if (applyRemote(row)) applied++
                cursor = row.optLong("server_seq", cursor)
            }
            prefs.edit().putLong(CURSOR, cursor).apply()
            if (rows.length() < CloudConfig.PAGE_SIZE) break
        }
        return applied
    }

    private suspend fun applyRemote(row: JSONObject): Boolean {
        val table = row.optString("table_name")
        val recordId = row.optString("record_id")
        if (table !in CloudConfig.SYNCED_TABLES || recordId.isBlank()) return false
        val pending = db.outbox().get("$table:$recordId")
        val payload = row.optJSONObject("payload") ?: JSONObject().put("id", recordId)
        val firstProfile = table == "preferences" &&
            db.preferences().get()?.onboardingCompleted != true &&
            payload.optBoolean("onboardingCompleted")
        val localTs = if (firstProfile) null else mapper.localTimestamp(table, recordId)
        val exists = if (firstProfile) false else mapper.exists(table, recordId)
        val deletedAt = if (row.isNull("deleted_at")) null else row.optString("deleted_at")
        val action = CloudConflict.decide(localTs, pending?.updatedAt, row.optString("updated_at"), deletedAt, exists)
        return when (action) {
            CloudConflict.Action.APPLY, CloudConflict.Action.CONFLICT_APPLY_REMOTE -> {
                mapper.apply(table, recordId, payload, row.optString("updated_at"))
                mapper.glassLevel(payload)?.let { devicePreferences.setGlassLevel(it) }
                if (pending != null) db.outbox().delete(pending.id)
                if (action == CloudConflict.Action.CONFLICT_APPLY_REMOTE) {
                    addConflict("$table:$recordId kept the newer cloud copy.")
                }
                true
            }
            CloudConflict.Action.DELETE -> {
                mapper.deleteLocal(table, recordId)
                if (pending != null) db.outbox().delete(pending.id)
                true
            }
            CloudConflict.Action.CONFLICT_KEEP_LOCAL -> {
                addConflict("$table:$recordId kept the newer local change.")
                false
            }
            CloudConflict.Action.KEEP_LOCAL -> false
        }
    }

    private suspend fun push(): Int {
        val token = session.accessToken() ?: error("Sign in first.")
        val userId = session.userId() ?: error("The signed-in session has no user id.")
        val pending = db.outbox().all()
        if (pending.isEmpty()) return 0
        var uploaded = 0
        val failed = mutableListOf<String>()
        pending.chunked(CloudConfig.PUSH_CHUNK).forEach { chunk ->
            val rows = JSONArray()
            val ready = mutableListOf<life.os.mobile.core.database.SyncOutboxEntity>()
            for (item in chunk) {
                if (item.tableName !in CloudConfig.SYNCED_TABLES) {
                    db.outbox().delete(item.id)
                    continue
                }
                val payload = mapper.encode(item.tableName, item.recordId) ?: JSONObject().put("id", item.recordId)
                if (payload.optBoolean("isDemo")) {
                    db.outbox().delete(item.id)
                    continue
                }
                val row = JSONObject()
                    .put("user_id", userId)
                    .put("table_name", item.tableName)
                    .put("record_id", item.recordId)
                    .put("payload", payload)
                    .put("updated_at", item.updatedAt)
                    .put("deleted_at", if (item.op == "delete") item.updatedAt else JSONObject.NULL)
                    .put("device_id", session.deviceId())
                    .put("idempotency_key", "${item.tableName}:${item.recordId}:${item.queuedAt}")
                rows.put(row)
                ready += item
            }
            if (rows.length() == 0) return@forEach
            val response = CloudHttp.request(
                "POST",
                "/rest/v1/life_os_records?on_conflict=user_id,table_name,record_id",
                token,
                rows.toString(),
                mapOf("Prefer" to "resolution=merge-duplicates,return=minimal"),
            )
            if (!response.ok) {
                ready.forEach { failed += "${it.id}: ${response.body.take(160)}" }
                error("Could not upload records. ${response.body.take(180)}")
            }
            for (item in ready) {
                val latest = db.outbox().get(item.id)
                if (latest != null && latest.queuedAt == item.queuedAt && latest.op == item.op && latest.updatedAt == item.updatedAt) {
                    db.outbox().delete(item.id)
                    uploaded++
                }
            }
        }
        prefs.edit().putString(FAILED_IDS, JSONArray(failed).toString()).apply()
        return uploaded
    }

    private suspend fun dropUnusedSeedAccount() {
        val accounts = db.accounts().all()
        if (accounts.size < 2) return
        val transactions = db.transactions().all()
        accounts.filter { it.name == "Cash" && it.openingBalanceMinor == 0L && it.institution == null }.forEach { seed ->
            val used = transactions.any { it.accountId == seed.id || it.toAccountId == seed.id }
            val queued = db.outbox().get("accounts:${seed.id}") != null
            if (!used && !queued && accounts.any { it.id != seed.id }) db.accounts().delete(seed.id)
        }
    }

    private fun countCloud(): Int {
        val token = session.accessToken() ?: return prefs.getInt(CLOUD_COUNT, 0)
        val userId = session.userId() ?: return prefs.getInt(CLOUD_COUNT, 0)
        val response = CloudHttp.request(
            "GET",
            "/rest/v1/life_os_records?select=record_id&user_id=eq.$userId&deleted_at=is.null",
            token,
            extraHeaders = mapOf("Prefer" to "count=exact", "Range" to "0-0"),
        )
        if (!response.ok) return prefs.getInt(CLOUD_COUNT, 0)
        val range = response.headers["content-range"].orEmpty()
        return range.substringAfter("/", "").toIntOrNull() ?: response.jsonArray().length()
    }

    private suspend fun snapshot(
        connected: Boolean = online(),
        signedIn: Boolean = session.status().signedIn,
        email: String? = session.email(),
        detail: String = session.status().detail,
        running: Boolean = false,
        progress: String = "Idle",
    ) = CloudDashboard(
        connected = connected,
        signedIn = signedIn,
        email = email,
        detail = detail,
        cloudRecords = prefs.getInt(CLOUD_COUNT, 0),
        localRecords = mapper.localRecordCount(),
        pending = db.outbox().all().size,
        failed = readList(FAILED_IDS).size,
        lastSuccessAt = prefs.getLong(LAST_SUCCESS, 0),
        lastAttemptAt = prefs.getLong(LAST_ATTEMPT, 0),
        progress = progress,
        errors = readList(ERRORS),
        conflicts = readList(CONFLICTS),
        running = running,
    )

    private fun rememberFailure(message: String) {
        val errors = (listOf(message) + readList(ERRORS)).distinct().take(20)
        prefs.edit().putString(LAST_ERROR, message).putString(ERRORS, JSONArray(errors).toString()).apply()
    }

    private fun addConflict(message: String) {
        val conflicts = (listOf(message) + readList(CONFLICTS)).distinct().take(20)
        prefs.edit().putString(CONFLICTS, JSONArray(conflicts).toString()).apply()
    }

    private fun readList(key: String): List<String> {
        val raw = prefs.getString(key, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            buildList { for (i in 0 until array.length()) add(array.getString(i)) }
        }.getOrDefault(emptyList())
    }

    private fun cursor(): Long = prefs.getLong(CURSOR, 0)
    private fun online(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    companion object {
        fun enqueue(context: Context) {
            runCatching {
                val request = OneTimeWorkRequestBuilder<OutboxWorker>()
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
                WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
            }
        }

        private const val CURSOR = "cursor"
        private const val LAST_SUCCESS = "last_success"
        private const val LAST_ATTEMPT = "last_attempt"
        private const val LAST_ERROR = "last_error"
        private const val ERRORS = "errors"
        private const val CONFLICTS = "conflicts"
        private const val FAILED_IDS = "failed_ids"
        private const val CLOUD_COUNT = "cloud_count"
        private const val NOW = "life-os-v3-cloud-sync-now"
    }
}
