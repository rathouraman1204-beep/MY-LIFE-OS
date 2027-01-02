package life.os.mobile.assist

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.service.voice.VoiceInteractionService

/** Reads the phone's assistant role and checks that AMAX registered the required components. */
object AssistantIntegration {
    const val ROLE_ASSISTANT = "android.app.role.ASSISTANT"

    data class Status(
        val roleAvailable: Boolean,
        val amaxIsDefault: Boolean,
        val currentPackage: String?,
        val currentLabel: String,
    )

    data class Check(val label: String, val ok: Boolean, val detail: String)

    fun assistIntent(context: Context): Intent =
        Intent(context, AssistActivity::class.java)
            .setAction(Intent.ACTION_ASSIST)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    fun status(context: Context): Status {
        val roleAvailable = roleAvailable(context)
        val held = roleHeld(context)
        val current = currentAssistantPackage(context)
        val amax = held || current == context.packageName
        val label = when {
            amax -> "AMAX"
            current.isNullOrBlank() -> "None selected"
            else -> appLabel(context, current) ?: current
        }
        return Status(roleAvailable, amax, if (amax) context.packageName else current, label)
    }

    fun requestRoleIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < 29) return null
        val roles = context.getSystemService(RoleManager::class.java) ?: return null
        if (!roles.isRoleAvailable(RoleManager.ROLE_ASSISTANT) || roles.isRoleHeld(RoleManager.ROLE_ASSISTANT)) return null
        return roles.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT)
    }

    fun systemSettingsIntent(context: Context): Intent {
        val voice = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
        if (voice.resolveActivity(context.packageManager) != null) return voice
        return Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
    }

    fun verify(context: Context): List<Check> {
        val pm = context.packageManager
        val assist = Intent(Intent.ACTION_ASSIST).setPackage(context.packageName)
        val assistTarget = pm.resolveActivity(assist, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.name
        val voice = ComponentName(context, AmaxVoiceInteractionService::class.java)
        val session = ComponentName(context, AmaxVoiceInteractionSessionService::class.java)
        val recognition = ComponentName(context, AmaxRecognitionService::class.java)
        val voiceInfo = runCatching { pm.getServiceInfo(voice, PackageManager.GET_META_DATA) }.getOrNull()
        return listOf(
            Check(
                "Assist activity",
                assistTarget == AssistActivity::class.java.name,
                assistTarget ?: "Android did not resolve ACTION_ASSIST to AMAX.",
            ),
            Check(
                "Voice interaction service",
                voiceInfo?.permission == "android.permission.BIND_VOICE_INTERACTION",
                voiceInfo?.name ?: "Voice interaction service is missing.",
            ),
            Check(
                "Assistant session",
                runCatching { pm.getServiceInfo(session, 0) }.isSuccess,
                session.className,
            ),
            Check(
                "Recognition service",
                runCatching { pm.getServiceInfo(recognition, 0) }.isSuccess,
                recognition.className,
            ),
            Check(
                "Assist support flag",
                voiceInfo?.metaData?.containsKey(VoiceInteractionService.SERVICE_META_DATA) == true,
                "android.voice_interaction metadata",
            ),
            Check(
                "Default assistant role",
                roleAvailable(context),
                if (roleHeld(context)) "AMAX currently holds the assistant role." else "The assistant role is available on this phone.",
            ),
        )
    }

    fun activationMethods(context: Context): List<String> {
        val methods = mutableListOf<String>()
        if (roleAvailable(context)) {
            methods += "Select AMAX in Android Settings under Default apps, Digital assistant app."
        }
        val assist = Intent(Intent.ACTION_ASSIST).setPackage(context.packageName)
        if (context.packageManager.resolveActivity(assist, PackageManager.MATCH_DEFAULT_ONLY) != null) {
            methods += "After AMAX is the default assistant, the phone's existing assistant shortcut invokes AMAX."
        }
        methods += "This build does not list a power-button hold or a navigation gesture, because Android does not expose which Vivo shortcut is assigned."
        return methods
    }

    private fun roleAvailable(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        return context.getSystemService(RoleManager::class.java)?.isRoleAvailable(RoleManager.ROLE_ASSISTANT) == true
    }

    private fun roleHeld(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        return context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
    }

    private fun currentAssistantPackage(context: Context): String? {
        val keys = listOf("assistant", "voice_interaction_service")
        for (key in keys) {
            val raw = Settings.Secure.getString(context.contentResolver, key) ?: continue
            val component = ComponentName.unflattenFromString(raw)
            if (component != null) return component.packageName
            if (raw.isNotBlank()) return raw.substringBefore('/')
        }
        return null
    }

    private fun appLabel(context: Context, packageName: String): String? = runCatching {
        val info = context.packageManager.getApplicationInfo(packageName, 0)
        context.packageManager.getApplicationLabel(info).toString()
    }.getOrNull()
}
