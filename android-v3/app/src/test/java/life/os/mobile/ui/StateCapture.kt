package life.os.mobile.ui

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
    protected fun open(route: String?, theme: String = "light", scale: Float = 1f) {
        assumeTrue(dir.isNotBlank())
        app.prepare(theme)
        db { app.device.setTextScale(scale) }
        app.seed()
        app.launch(route)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class SheetCapture : StateCapture() {
    private fun expense(theme: String) {
        open(null, theme)
        tap("Add expense")
        rule.onNodeWithTag("expense-amount").performTextReplacement("250")
        tap("Petrol")
        app.save(dir, "expense-sheet-$theme")
    }
    private fun backup(theme: String) {
        open("backups", theme)
        tap("Paste backup text")
        type("Backup JSON", db { app.vm.exportBackup() })
        tap("Review")
        app.save(dir, "import-review-$theme")
        tap("Import now")
        see("Backup imported.")
        app.save(dir, "import-done-$theme")
    }
    private fun jarvis(theme: String) {
        open("jarvis", theme)
        tap("Turn on preview replies")
        await("preview") { state.device.jarvisPreview }
        tap("What EMI is due soon?")
        await("reply") { state.jarvis.size == 2 }
        app.save(dir, "jarvis-chat-$theme")
    }
    @Test fun expenseLight() = expense("light")
    @Test fun expenseDark() = expense("dark")
    @Test fun backupLight() = backup("light")
    @Test fun backupDark() = backup("dark")
    @Test fun jarvisLight() = jarvis("light")
    @Test fun jarvisDark() = jarvis("dark")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi")
class SmallScreenCapture : StateCapture() {
    private fun shot(route: String) { open(route.takeUnless { it == "today" }); app.save(dir, "small-$route") }
    @Test fun today() = shot("today")
    @Test fun money() = shot("money")
    @Test fun work() = shot("work")
    @Test fun focus() = shot("focus")
    @Test fun settings() = shot("settings")
    @Test fun largeText() { open(null, scale = 1.3f); app.save(dir, "small-today-large-text") }
    @Test fun expense() { open(null); tap("Add expense"); app.save(dir, "small-expense") }
}
