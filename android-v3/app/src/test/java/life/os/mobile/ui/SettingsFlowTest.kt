package life.os.mobile.ui

import android.app.NotificationManager
import androidx.compose.ui.test.*
import life.os.mobile.core.common.JsonLists
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

internal fun sampleBackup(date: String) = """{"app":"LIFE_OS","data":{
  "accounts":[{"id":"v2-acc","name":"V2 Wallet","type":"bank","openingBalanceMinor":100000}],
  "transactions":[{"id":"v2-tx","type":"expense","amountMinor":5000,"accountId":"v2-acc","category":"Transport","date":"$date","description":"Bus"}]
}}"""

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class SettingsFlowTest : UiTest() {
    private fun review(json: String) {
        tap("Paste backup text")
        type("Backup JSON", json)
        tap("Review")
    }

    @Test
    fun appearanceAndProfileAreSaved() {
        start("settings", seeded = false)
        tap("System")
        await("system") { state.prefs?.theme == "system" }
        tap("Subtle")
        await("glass") { state.device.glassLevel == 1 }
        assertFalse(exists("Text size"))
        tap("Asha")
        type("Time zone", "Nowhere")
        tap("Save")
        see("Enter a time zone like Asia/Kolkata.")
        type("Time zone", "Europe/London")
        type("Name", "Meera")
        tap("USD")
        tap("Save")
        await("profile") { state.prefs?.profileName == "Meera" && state.prefs?.currency == "USD" && state.prefs?.timezone == "Europe/London" }
        tap("Expense categories")
        type("New category", "Pets")
        tap("Save")
        await("category") { "Pets" in JsonLists.strings(state.prefs?.customExpenseCategoriesJson) }
    }

    @Test
    fun importNeedsConfirmationAndReimportIsSafe() {
        start("backups")
        val before = state.transactions.map { it.id }.toSet()
        review("""{"app":"other"}""")
        see("That doesn't look like an AMAX or V2 backup file.")
        review(sampleBackup(app.today))
        see("Import this backup?")
        assertEquals(before, db { app.db.transactions().all() }.map { it.id }.toSet())
        tap("Import now")
        see("Backup imported.")
        await("imported") { state.transactions.size == before.size + 1 }
        review(sampleBackup(app.today))
        tap("Import now")
        await("again") { app.vm.backup.value?.let { !it.running && it.error == null } == true }
        assertEquals(before + "v2-tx", db { app.db.transactions().all() }.map { it.id }.toSet())
        assertEquals(1, db { app.db.accounts().all() }.count { it.id == "v2-acc" })
    }

    @Test
    fun failedImportChangesNothing() {
        start("backups", seeded = false)
        review("""{"app":"LIFE_OS","data":{"preferences":[{"profileName":"Changed"}],"accounts":[7]}}""")
        tap("Import now")
        see("Import failed", substring = true)
        assertEquals("Asha", db { app.db.preferences().get() }?.profileName)
    }

    @Test
    fun jarvisIsHonestAboutItsState() {
        start("jarvis", seeded = false)
        see("Disconnected · no AI model")
        type("Message JARVIS", "Hello")
        tapIcon("Send")
        await("reply") { state.jarvis.size == 2 }
        see("JARVIS AI is not connected", substring = true)
        tapIcon("Clear conversation")
        tap("Clear")
        await("cleared") { state.jarvis.isEmpty() }
        tap("Turn on preview replies")
        await("preview") { state.device.jarvisPreview }
        see("Preview · no AI model")
    }

    @Test
    fun remindersAndUnavailableFeatures() {
        start("notifications")
        val on = state.prefs!!.notificationsEnabled
        tap("Daily summary")
        await("toggled") { state.prefs?.notificationsEnabled == !on }
        tap("Evening walk")
        see("Tasks")
        rule.runOnUiThread { life.os.mobile.MainActivity.pendingRoute = "sync" }
        see("Cloud sync is not running", substring = true)
        see("How cloud can be added")
        rule.runOnUiThread { life.os.mobile.MainActivity.pendingRoute = "unavailable" }
        listOf("Cloud sync", "Place alerts").forEach { see(it) }
        assertFalse(exists("Sign in"))
    }

    @Test
    fun blockedNotificationsOfferAFix() {
        shadowOf(app.context.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        app.prepare()
        db { app.repo.updatePreferences { it.copy(notificationsEnabled = true) } }
        app.launch("notifications")
        see("Android is blocking notifications from AMAX.")
        see("Allow")
    }

    @Test
    fun eraseNeedsConfirmation() {
        start("settings")
        tap("Erase all data")
        assertTrue(state.transactions.isNotEmpty())
        tap("Erase everything")
        await("erased") { db { app.db.transactions().all() }.isEmpty() }
    }
}
