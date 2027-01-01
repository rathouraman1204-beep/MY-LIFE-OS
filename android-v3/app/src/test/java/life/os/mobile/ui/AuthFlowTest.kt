package life.os.mobile.ui

import life.os.mobile.core.cloud.CloudSession
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class AuthFlowTest : UiTest() {
    @Test
    fun freshLaunchShowsLoginBeforeTheDashboard() {
        CloudSession.uiTestSignedIn = false
        app.prepare(onboarded = true)
        CloudSession.uiTestSignedIn = false
        app.launch()
        see("Sign in to AMAX")
        see("Owner email")
        see("Forgot password")
        tap("Show password")
        see("Hide password")
        tap("Forgot password")
        see("Send reset email")
        tap("Back to sign in")
        see("Sign in")
        assertFalse(exists("Add expense"))
    }

    @Test
    fun signedInSessionOpensTheDashboard() {
        start()
        assertTrue(app.vm.auth.value.signedIn)
        see("Add expense")
    }
}
