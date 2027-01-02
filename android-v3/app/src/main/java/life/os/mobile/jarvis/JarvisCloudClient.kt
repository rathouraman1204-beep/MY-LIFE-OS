package life.os.mobile.jarvis

import life.os.mobile.core.cloud.CloudConfig
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class CloudAnswer(
    val text: String,
    val sources: List<Pair<String, String>>,
    val error: String? = null,
)

/** Calls the staging AMAX JARVIS function. The model key never leaves the server. */
class JarvisCloudClient {
    fun ask(accessToken: String, prompt: String, history: List<Pair<String, String>>, lookup: String): CloudAnswer {
        val body = JSONObject()
            .put("prompt", prompt)
            .put("lookup", lookup)
            .put(
                "history",
                JSONArray().also { array ->
                    history.takeLast(8).forEach { (role, content) ->
                        array.put(JSONObject().put("role", role).put("content", content.take(500)))
                    }
                },
            )
        val connection = (URL(CloudConfig.URL + "/functions/v1/amax-jarvis").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 50_000
            doOutput = true
            setRequestProperty("apikey", CloudConfig.ANON_KEY)
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.readText().orEmpty()
            val json = runCatching { JSONObject(text) }.getOrNull()
            if (connection.responseCode !in 200..299 || json == null) {
                CloudAnswer("", emptyList(), json?.optString("error")?.ifBlank { null } ?: "JARVIS could not reach the AI service.")
            } else if (json.has("error")) {
                CloudAnswer("", emptyList(), json.optString("error"))
            } else {
                val sources = buildList {
                    val array = json.optJSONArray("sources") ?: JSONArray()
                    for (i in 0 until array.length()) {
                        val item = array.optJSONObject(i) ?: continue
                        val url = item.optString("url")
                        if (url.startsWith("https://")) add(item.optString("title").ifBlank { url } to url)
                    }
                }
                CloudAnswer(json.optString("answer"), sources)
            }
        } catch (_: Exception) {
            CloudAnswer("", emptyList(), "JARVIS could not reach the AI service.")
        } finally {
            connection.disconnect()
        }
    }
}
