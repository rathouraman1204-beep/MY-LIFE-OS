package life.os.mobile.core.cloud

import life.os.mobile.core.security.SecretStore
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

data class CloudStatus(
    val configured: Boolean,
    val signedIn: Boolean,
    val email: String?,
    val detail: String,
    val userId: String? = null,
)

@Singleton
class CloudSession @Inject constructor(
    private val secrets: SecretStore,
) {
    fun status(): CloudStatus = life.os.mobile.diagnostics.PerfProbe.section("cloud.status") {
        statusNow()
    }

    private fun statusNow(): CloudStatus {
        if (uiTestSignedIn) return CloudStatus(true, true, "ui-test@local", "Signed in for UI tests.", "ui-test")
        val token = secrets.get(ACCESS)
        val email = secrets.get(EMAIL)
        val userId = secrets.get(USER)
        return when {
            token.isNullOrBlank() -> CloudStatus(true, false, null, "Sign in with the owner email and password to open AMAX.")
            else -> CloudStatus(true, true, email, "Signed in to ${CloudConfig.PROJECT_NAME}.", userId)
        }
    }

    fun accessToken(): String? = secrets.get(ACCESS)?.takeIf { it.isNotBlank() }
    fun refreshToken(): String? = secrets.get(REFRESH)?.takeIf { it.isNotBlank() }
    fun userId(): String? = secrets.get(USER)?.takeIf { it.isNotBlank() }
    fun email(): String? = secrets.get(EMAIL)?.takeIf { it.isNotBlank() }
    fun deviceId(): String {
        val existing = secrets.get(DEVICE)
        if (!existing.isNullOrBlank()) return existing
        val created = "v3-" + java.util.UUID.randomUUID().toString()
        secrets.put(DEVICE, created)
        return created
    }

    fun signOut() {
        val token = accessToken()
        if (!token.isNullOrBlank()) {
            runCatching { CloudHttp.request("POST", "/auth/v1/logout", token) }
        }
        secrets.put(ACCESS, "")
        secrets.put(REFRESH, "")
        secrets.put(EMAIL, "")
        secrets.put(USER, "")
    }

    fun restore(): String {
        if (uiTestSignedIn) return status().detail
        val refresh = refreshToken() ?: return status().detail
        return refreshSession(refresh)
    }

    fun ensureFreshSession(): String? {
        val access = accessToken() ?: return "Sign in first."
        val expiresAt = secrets.get(EXPIRES)?.toLongOrNull() ?: 0L
        if (expiresAt == 0L || expiresAt - System.currentTimeMillis() > 60_000) return null
        val refresh = refreshToken() ?: return "The saved session expired. Sign in again."
        val message = refreshSession(refresh)
        return if (accessToken().isNullOrBlank()) message else null
    }

    fun signIn(email: String, password: String): String {
        if (email.isBlank() || password.isBlank()) return "Enter the owner email and password."
        val response = try {
            CloudHttp.request(
                "POST",
                "/auth/v1/token?grant_type=password",
                body = """{"email":${JSONObject.quote(email.trim())},"password":${JSONObject.quote(password)}}""",
            )
        } catch (_: Exception) {
            return "Sign-in could not reach the cloud service."
        }
        if (!response.ok) return authError(response)
        return storeSession(response.jsonObject(), email.trim())
    }

    fun requestPasswordReset(email: String): String {
        if (email.isBlank()) return "Enter the owner email."
        val response = try {
            CloudHttp.request(
                "POST",
                "/auth/v1/recover",
                body = """{"email":${JSONObject.quote(email.trim())}}""",
            )
        } catch (_: Exception) {
            return "Password reset could not reach the cloud service."
        }
        return if (response.ok) "If that owner email is registered, a reset message was sent."
        else "Password reset failed. ${response.jsonObject().optString("msg").ifBlank { "Try again." }}"
    }

    fun updatePassword(password: String): String {
        if (password.length < 8) return "Use a password with at least 8 characters."
        val token = accessToken() ?: return "Sign in first."
        val response = try {
            CloudHttp.request("PUT", "/auth/v1/user", token, """{"password":${JSONObject.quote(password)}}""")
        } catch (_: Exception) {
            return "Password change could not reach the cloud service."
        }
        return if (response.ok) "Password updated."
        else "Password change failed. ${response.jsonObject().optString("msg").ifBlank { "Try again." }}"
    }

    fun resetPassword(recoveryToken: String, password: String): String {
        if (recoveryToken.isBlank()) return "Paste the reset token from the email."
        if (password.length < 8) return "Use a password with at least 8 characters."
        val response = try {
            CloudHttp.request("PUT", "/auth/v1/user", recoveryToken.trim(), """{"password":${JSONObject.quote(password)}}""")
        } catch (_: Exception) {
            return "Password reset could not reach the cloud service."
        }
        if (!response.ok) return "Password reset failed. Check the reset token and try again."
        return storeSession(response.jsonObject(), response.jsonObject().optString("email"))
    }

    fun requireOwner(): String? {
        if (uiTestSignedIn) return null
        val token = accessToken() ?: return "Sign in first."
        val response = try {
            CloudHttp.request("POST", "/rest/v1/rpc/is_allowed_owner", token, "{}")
        } catch (_: Exception) {
            return "Could not confirm owner access."
        }
        if (!response.ok) return "Owner access could not be confirmed. ${response.body.take(180)}"
        val allowed = response.body.trim().equals("true", ignoreCase = true)
        if (!allowed) {
            signOut()
            return "This account is not the authorised LIFE OS owner."
        }
        return null
    }

    private fun refreshSession(refresh: String): String {
        val response = try {
            CloudHttp.request(
                "POST",
                "/auth/v1/token?grant_type=refresh_token",
                body = """{"refresh_token":${JSONObject.quote(refresh)}}""",
            )
        } catch (_: Exception) {
            return "Could not restore the saved session."
        }
        if (!response.ok) {
            signOut()
            return "The saved session expired. Sign in again."
        }
        return storeSession(response.jsonObject(), email().orEmpty())
    }

    private fun storeSession(json: JSONObject, email: String): String {
        val access = json.optString("access_token")
        if (access.isBlank()) return "Sign-in failed. The backend did not return a session."
        secrets.put(ACCESS, access)
        secrets.put(REFRESH, json.optString("refresh_token"))
        secrets.put(EMAIL, email.ifBlank { json.optJSONObject("user")?.optString("email").orEmpty() })
        secrets.put(USER, json.optJSONObject("user")?.optString("id").orEmpty())
        val expiresIn = json.optLong("expires_in", 3600)
        secrets.put(EXPIRES, (System.currentTimeMillis() + expiresIn * 1000).toString())
        val ownerError = requireOwner()
        return ownerError ?: "Signed in. Loading cloud records."
    }

    private fun authError(response: CloudHttpResponse): String {
        val json = runCatching { response.jsonObject() }.getOrNull()
        val code = json?.optString("error_code").orEmpty()
        val message = json?.optString("msg").orEmpty().ifBlank { json?.optString("error_description").orEmpty() }
        return when {
            code == "invalid_credentials" || response.code == 400 -> "Sign-in failed. Check the owner email and password."
            response.code == 429 -> "Too many sign-in attempts. Wait and try again."
            message.isNotBlank() -> "Sign-in failed. $message"
            else -> "Sign-in failed. Check the owner email and password."
        }
    }

    companion object {
        @Volatile var uiTestSignedIn: Boolean = false
        private const val ACCESS = "supabase_access_token"
        private const val REFRESH = "supabase_refresh_token"
        private const val EMAIL = "supabase_email"
        private const val USER = "supabase_user_id"
        private const val EXPIRES = "supabase_expires_at"
        private const val DEVICE = "supabase_device_id"
    }
}
