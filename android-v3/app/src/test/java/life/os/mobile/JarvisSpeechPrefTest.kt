package life.os.mobile

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import life.os.mobile.core.prefs.DevicePreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JarvisSpeechPrefTest {
    @Test
    fun spokenRepliesStayOffUntilEnabledAndRatePersists() = runBlocking {
        val prefs = DevicePreferences(ApplicationProvider.getApplicationContext())
        prefs.setJarvisSpeakReplies(false)
        prefs.setJarvisSpeechRate(1f)
        val initial = prefs.flow.first()
        assertFalse(initial.jarvisSpeakReplies)
        assertEquals(1f, initial.jarvisSpeechRate)
        prefs.setJarvisSpeakReplies(true)
        prefs.setJarvisSpeechRate(1.3f)
        val saved = prefs.flow.first()
        assertTrue(saved.jarvisSpeakReplies)
        assertEquals(1.3f, saved.jarvisSpeechRate)
        prefs.setJarvisSpeakReplies(false)
        assertFalse(prefs.flow.first().jarvisSpeakReplies)
    }
}
