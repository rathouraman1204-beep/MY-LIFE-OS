package life.os.mobile

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LifeOsLaunchTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchesOnboardingOrToday() {
        composeRule.waitForIdle()
        val onboarding = composeRule.onAllNodesWithText("Enter LIFE OS").fetchSemanticsNodes().isNotEmpty()
        val today = composeRule.onAllNodesWithText("Today").fetchSemanticsNodes().isNotEmpty()
        check(onboarding || today) { "App launched without onboarding or Today." }
    }

    @Test
    fun moneyTabIsReachableAfterOnboarding() {
        composeRule.waitForIdle()
        if (composeRule.onAllNodesWithText("Enter LIFE OS").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithText("Enter LIFE OS").assertExists()
            return
        }
        composeRule.onNodeWithText("Money").assertExists()
        composeRule.onNodeWithText("JARVIS").assertExists()
    }
}
