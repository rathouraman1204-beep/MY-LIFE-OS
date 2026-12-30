package life.os.mobile.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Opt-in phone-size screenshots:
 * ./gradlew testDebugUnitTest --tests '*ScreenshotCapture*' -Pscreenshots=/tmp/shots -Proutes=today,money
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class ScreenshotCapture(private val route: String, private val theme: String) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun capture() {
        val dir = System.getProperty("lifeos.screenshots").orEmpty()
        assumeTrue(dir.isNotBlank())
        val app = AppHarness(rule)
        val empty = route.endsWith("@empty")
        val target = route.removeSuffix("@empty")
        app.prepare(theme, onboarded = target != "onboarding")
        if (!empty) app.seed()
        app.launch(target.takeUnless { it == "today" || it == "onboarding" })
        app.save(dir, "${route.replace('@', '-')}-$theme")
        app.close()
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = System.getProperty("lifeos.routes").orEmpty().ifBlank { "today" }
            .split(",").flatMap { r -> listOf(arrayOf<Any>(r, "light"), arrayOf<Any>(r, "dark")) }
    }
}
