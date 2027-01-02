package life.os.mobile.ui

import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.test.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Opt-in screenshots of interactive states and a small phone. Uses the same -Pscreenshots flag. */
abstract class StateCapture : UiTest() {
    protected val dir: String get() = System.getProperty("lifeos.screenshots").orEmpty()
    protected fun open(route: String?, theme: String = "light") {
        assumeTrue(dir.isNotBlank())
        start(route, theme = theme)
    }
    protected fun drawer(theme: String, name: String) { open(null, theme); tapIcon("Open menu"); app.save(dir, name) }
    protected fun expense(theme: String, name: String) { open(null, theme); tap("Add expense"); app.save(dir, name) }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class SheetCapture : StateCapture() {
    @Test fun expenseLight() = expense("light", "expense-sheet-light")
    @Test fun expenseDark() = expense("dark", "expense-sheet-dark")
    @Test fun drawerLight() = drawer("light", "drawer-light")
    @Test fun drawerDark() = drawer("dark", "drawer-dark")
    private fun scrolled(route: String?, theme: String, name: String) {
        open(route, theme); app.insets()
        rule.onAllNodes(hasScrollToIndexAction())[0].performTouchInput { swipeUp(startY = centerY, endY = centerY - 260f, durationMillis = 600) }
        app.save(dir, name)
    }
    @Test fun scrolledLight() = scrolled(null, "light", "scrolled-today-light")
    @Test fun scrolledDark() = scrolled(null, "dark", "scrolled-today-dark")
    @Test fun scrolledMoney() = scrolled("money", "light", "scrolled-money-light")
    @Test fun chat() {
        open("jarvis", "dark"); app.insets()
        rule.runOnUiThread { repeat(8) { app.vm.sendJarvis("Message number ${it + 1}") } }
        await("chat") { state.jarvis.size >= 8 }
        app.save(dir, "jarvis-chat-dark")
    }
    @Test fun keyboard() { open("jarvis"); app.insets(keyboard = 300); app.save(dir, "jarvis-keyboard-light") }
    @Test fun quickAdd() { open(null); tapIcon("Quick add"); app.save(dir, "quick-add-light") }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class AssistCapture : UiTest() {
    private val dir: String get() = System.getProperty("lifeos.screenshots").orEmpty()
    private fun openAssist() {
        assumeTrue(dir.isNotBlank())
        app.prepare("dark", onboarded = true)
        app.seed()
        rule.runOnUiThread {
            rule.activity.enableEdgeToEdge()
            val secrets = life.os.mobile.core.security.SecretStore(app.context)
            val session = life.os.mobile.core.cloud.CloudSession(secrets)
            app.vm = life.os.mobile.app.LifeOsViewModel(
                app.repo,
                life.os.mobile.core.data.BackupImporter(app.db),
                life.os.mobile.core.data.BackupExporter(app.db),
                app.device,
                session,
                life.os.mobile.core.cloud.CloudSync(app.context, app.db, session, app.device),
                app.context,
            )
            rule.activity.setContent { life.os.mobile.assist.AssistRoot(app.vm) {} }
        }
        app.waitFor("assistant ready") { app.vm.state.value.ready }
        app.settle()
    }
    @Test fun collapsed() { openAssist(); app.insets(); app.save(dir, "assist-collapsed") }
    @Test fun keyboard() { openAssist(); app.insets(keyboard = 300); app.save(dir, "assist-keyboard") }
    @Test fun expanded() { openAssist(); tap("Expand"); app.save(dir, "assist-expanded") }
    @Test fun expense() { openAssist(); tapIcon("Add expense"); app.save(dir, "assist-expense") }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi")
class SmallScreenCapture : StateCapture() {
    @Test fun today() { open(null); app.save(dir, "small-today") }
    @Test fun money() { open("money"); app.save(dir, "small-money") }
    @Test fun jarvis() { open("jarvis"); app.save(dir, "small-jarvis") }
    @Test fun drawer() = drawer("light", "small-drawer")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi", fontScale = 1.5f)
class LargeFontCapture : StateCapture() {
    private fun shot(r: String) { open(r.takeUnless { it == "today" }); app.save(dir, "font150-$r") }
    @Test fun today() = shot("today")
    @Test fun money() = shot("money")
    @Test fun jarvis() = shot("jarvis")
    @Test fun work() = shot("work")
    @Test fun focus() = shot("focus")
    @Test fun settings() = shot("settings")
    @Test fun planner() = shot("planner")
    @Test fun habits() = shot("habits")
    @Test fun drawer() = drawer("dark", "font150-drawer")
    @Test fun expense() = expense("light", "font150-expense")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi", fontScale = 2f)
class HugeFontCapture : StateCapture() {
    private fun shot(r: String) { open(r.takeUnless { it == "today" }); app.save(dir, "font200-$r") }
    @Test fun today() = shot("today")
    @Test fun money() = shot("money")
    @Test fun jarvis() = shot("jarvis")
    @Test fun work() = shot("work")
    @Test fun settings() = shot("settings")
    @Test fun focus() = shot("focus")
    @Test fun drawer() = drawer("light", "font200-drawer")
    @Test fun expense() = expense("light", "font200-expense")
}
