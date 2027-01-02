package life.os.mobile

import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import life.os.mobile.assist.AmaxRecognitionService
import life.os.mobile.assist.AmaxVoiceInteractionService
import life.os.mobile.assist.AmaxVoiceInteractionSessionService
import life.os.mobile.assist.AssistActivity
import life.os.mobile.assist.AssistantIntegration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AssistantIntegrationTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test
    fun assistActionResolvesToJarvisActivity() {
        val resolved = context.packageManager.resolveActivity(
            Intent(Intent.ACTION_ASSIST).setPackage(context.packageName),
            PackageManager.MATCH_DEFAULT_ONLY,
        )
        assertEquals(AssistActivity::class.java.name, resolved?.activityInfo?.name)
    }

    @Test
    fun voiceInteractionComponentsAreRegistered() {
        val pm = context.packageManager
        val voice = pm.getServiceInfo(android.content.ComponentName(context, AmaxVoiceInteractionService::class.java), PackageManager.GET_META_DATA)
        assertEquals("android.permission.BIND_VOICE_INTERACTION", voice.permission)
        assertTrue(voice.metaData.containsKey("android.voice_interaction"))
        pm.getServiceInfo(android.content.ComponentName(context, AmaxVoiceInteractionSessionService::class.java), 0)
        pm.getServiceInfo(android.content.ComponentName(context, AmaxRecognitionService::class.java), 0)
        val checks = AssistantIntegration.verify(context)
        assertTrue(checks.filter { it.label != "Default assistant role" }.all { it.ok })
    }

    @Test
    fun activationListDoesNotClaimUnverifiedVivoShortcuts() {
        val methods = AssistantIntegration.activationMethods(context)
        assertTrue(methods.any { it.contains("does not list a power-button hold or a navigation gesture") })
        assertTrue(methods.none { it.contains("Hold the power button") })
    }
}
