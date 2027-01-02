package life.os.mobile.ui

import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import life.os.mobile.assist.AssistRoot
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class AssistantFlowTest : UiTest() {
    @Test
    fun settingsOpensDigitalAssistantScreen() {
        start("settings", seeded = false)
        tap("Digital Assistant")
        see("Default assistant")
        see("Set AMAX as default assistant")
        see("Open Android assistant settings")
        see("Verify integration")
        see("does not list a power-button hold", substring = true)
    }

    @Test
    fun assistRootShowsJarvisWithoutTheDashboard() {
        app.prepare(onboarded = true)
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
            rule.activity.setContent { AssistRoot(app.vm) {} }
        }
        app.waitFor("assistant ready") { app.vm.state.value.ready }
        app.settle()
        rule.onNodeWithText("Ask, speak, or record an expense.").assertIsDisplayed()
        rule.onNodeWithText("Expand").assertIsDisplayed()
        rule.onNodeWithContentDescription("Spoken replies off").assertIsDisplayed()
        rule.onNodeWithText("AMAX").assertDoesNotExist()
    }

    private fun openAssist() {
        app.prepare(onboarded = true)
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
            rule.activity.setContent { AssistRoot(app.vm) {} }
        }
        app.waitFor("assistant ready") { app.vm.state.value.ready }
        app.settle()
    }

    @Test
    fun assistKeyboardKeepsComposerVisible() {
        openAssist()
        app.insets()
        val screen = rule.activity.window.decorView
        val closed = rule.onNodeWithTag("jarvis-input").fetchSemanticsNode().boundsInRoot.bottom
        assertTrue(closed <= screen.height)
        app.insets(keyboard = 300)
        val keyboard = with(rule.density) { 300.dp.toPx() }
        val open = rule.onNodeWithTag("jarvis-input").fetchSemanticsNode().boundsInRoot.bottom
        assertTrue("composer $open covered by keyboard at ${screen.height - keyboard}", open <= screen.height - keyboard + 1f)
        rule.onNodeWithText("Expand").assertIsDisplayed()
        app.insets()
        rule.onNodeWithTag("jarvis-input").assertIsDisplayed()
    }

    @Test
    fun assistExpandsAndCollapses() {
        openAssist()
        tap("Expand")
        rule.onNodeWithText("Collapse").assertIsDisplayed()
        tap("Collapse")
        rule.onNodeWithText("Expand").assertIsDisplayed()
    }

    @Test
    fun rupeeButtonReviewsAndSavesThroughTheLedger() {
        openAssist()
        tapIcon("Add expense")
        rule.onNodeWithTag("expense-amount").performTextReplacement("250")
        rule.onNodeWithTag("expense-note").performTextReplacement("Jarvis lunch")
        app.settle()
        tap("Review")
        see("Save expense")
        tap("Save expense")
        await("expense saved") { app.vm.state.value.transactions.any { it.description == "Jarvis lunch" && it.amountMinor == 250_00L } }
        val saved = db { app.db.transactions().all() }.single { it.description == "Jarvis lunch" }
        assertTrue(saved.amountMinor == 250_00L)
    }

    @Test
    fun spokenExpensePhraseStillAsksForConfirmation() {
        openAssist()
        rule.runOnUiThread { app.vm.sendJarvis("I spent 250 rupees on food.") }
        await("finance draft") { app.vm.pendingFinance.value != null }
        see("Confirm expense")
        see("Save")
        assertTrue(app.vm.state.value.transactions.none { it.amountMinor == 250_00L })
    }
}
