package life.os.mobile.core.cloud

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class CloudHttpResponse(
    val code: Int,
    val body: String,
    val headers: Map<String, String>,
) {
    val ok: Boolean get() = code in 200..299
    fun jsonObject(): JSONObject = if (body.isBlank()) JSONObject() else JSONObject(body)
    fun jsonArray(): JSONArray = if (body.isBlank()) JSONArray() else JSONArray(body)
}

object CloudHttp {
    fun request(
        method: String,
        path: String,
        accessToken: String? = null,
        body: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): CloudHttpResponse {
        val connection = (URL(CloudConfig.URL + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("apikey", CloudConfig.ANON_KEY)
            setRequestProperty("Authorization", "Bearer ${accessToken ?: CloudConfig.ANON_KEY}")
            setRequestProperty("Accept", "application/json")
            extraHeaders.forEach { (key, value) -> setRequestProperty(key, value) }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        return try {
            if (body != null) connection.outputStream.use { it.write(body.toByteArray()) }
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.readText().orEmpty()
            val headers = connection.headerFields
                .filterKeys { it != null }
                .mapKeys { it.key.lowercase() }
                .mapValues { it.value?.firstOrNull().orEmpty() }
            CloudHttpResponse(connection.responseCode, text, headers)
        } finally {
            connection.disconnect()
        }
    }
}
