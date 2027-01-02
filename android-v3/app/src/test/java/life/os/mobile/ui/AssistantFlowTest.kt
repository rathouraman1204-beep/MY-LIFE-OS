package life.os.mobile.ui

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import life.os.mobile.assist.AssistRoot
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
}
