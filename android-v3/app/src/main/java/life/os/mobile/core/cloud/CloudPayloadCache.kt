package life.os.mobile.core.cloud

import android.content.Context
import org.json.JSONObject
import java.io.File

/** Keeps original V2 payload fields that V3 Room rows do not store. */
class CloudPayloadCache(context: Context) {
    private val file = File(context.filesDir, "cloud_payload_cache.json")

    @Synchronized
    fun get(table: String, recordId: String): JSONObject? {
        val root = read()
        val key = "$table:$recordId"
        return if (root.has(key)) root.getJSONObject(key) else null
    }

    @Synchronized
    fun put(table: String, recordId: String, payload: JSONObject) {
        val root = read()
        root.put("$table:$recordId", payload)
        file.writeText(root.toString())
    }

    @Synchronized
    fun remove(table: String, recordId: String) {
        val root = read()
        root.remove("$table:$recordId")
        file.writeText(root.toString())
    }

    private fun read(): JSONObject {
        if (!file.exists()) return JSONObject()
        return runCatching { JSONObject(file.readText()) }.getOrDefault(JSONObject())
    }
}
