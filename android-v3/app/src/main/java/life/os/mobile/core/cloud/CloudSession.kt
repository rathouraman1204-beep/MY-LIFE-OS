package life.os.mobile.core.cloud

import life.os.mobile.core.security.SecretStore
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

data class CloudStatus(
    val configured: Boolean,
    val signedIn: Boolean,
    val email: String?,
    val detail: String,
)

@Singleton
class CloudSession @Inject constructor(
    private val secrets: SecretStore,
) {
    fun status(): CloudStatus {
        val configured = !secrets.get(URL).isNullOrBlank() && !secrets.get(ANON).isNullOrBlank()
        val token = secrets.get(ACCESS)
        val email = secrets.get(EMAIL)
        return when {
            !configured -> CloudStatus(false, false, null, "Cloud URL and publishable key are not stored on this phone.")
            token.isNullOrBlank() -> CloudStatus(true, false, null, "Cloud is configured. Owner sign-in is still required.")
            else -> CloudStatus(true, true, email, "Signed in locally. Sync has not been verified against the live backend.")
        }
    }

    fun saveConfig(url: String, anonKey: String) {
        secrets.put(URL, url.trim().trimEnd('/'))
        secrets.put(ANON, anonKey.trim())
    }

    fun signOut() {
        secrets.put(ACCESS, "")
        secrets.put(REFRESH, "")
        secrets.put(EMAIL, "")
        secrets.put(USER, "")
    }

    fun signIn(email: String, password: String): String {
        val url = secrets.get(URL)?.trim().orEmpty()
        val anon = secrets.get(ANON)?.trim().orEmpty()
        if (url.isBlank() || anon.isBlank()) return "Save the cloud URL and publishable key first."
        if (email.isBlank() || password.isBlank()) return "Enter the owner email and password."
        val endpoint = URL("$url/auth/v1/token?grant_type=password")
        val connection = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("apikey", anon)
            setRequestProperty("Content-Type", "application/json")
            connectTimeout = 15000
            readTimeout = 15000
        }
        return try {
            connection.outputStream.use { it.write("""{"email":${JSONObject.quote(email.trim())},"password":${JSONObject.quote(password)}}""".toByteArray()) }
            val body = (if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.readText().orEmpty()
            if (connection.responseCode !in 200..299) return "Sign-in failed. Check the owner email and password."
            val json = JSONObject(body)
            val access = json.optString("access_token")
            if (access.isBlank()) return "Sign-in failed. The backend did not return a session."
            secrets.put(ACCESS, access)
            secrets.put(REFRESH, json.optString("refresh_token"))
            secrets.put(EMAIL, email.trim())
            secrets.put(USER, json.optJSONObject("user")?.optString("id").orEmpty())
            "Signed in. Records stay on this phone until a verified sync is run."
        } catch (error: Exception) {
            "Sign-in could not reach the cloud service."
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val URL = "supabase_url"
        private const val ANON = "supabase_anon_key"
        private const val ACCESS = "supabase_access_token"
        private const val REFRESH = "supabase_refresh_token"
        private const val EMAIL = "supabase_email"
        private const val USER = "supabase_user_id"
    }
}
