package life.os.mobile

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import life.os.mobile.core.data.BackupImporter
import life.os.mobile.core.data.LifeOsRepository
import life.os.mobile.core.database.LifeOsDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoomPersistenceTest {
    @Test
    fun recordsSurviveDatabaseReopenAndBackupImportKeepsIds() { runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "life-os-persistence-test.db"
        context.deleteDatabase(name)

        val first = Room.databaseBuilder(context, LifeOsDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = LifeOsRepository(first, context)
        repository.initialize()
        repository.updatePreferences { it.copy(onboardingCompleted = true, profileName = "Local") }
        repository.addAccount("Cash", "cash", 10_000_00)
        val accountId = first.accounts().all().first { it.name == "Cash" }.id
        repository.addTransaction("expense", 12_050, accountId, "Dining & Coffee", "Lunch", "2026-12-08")
        repository.addTask("Pay rent", "2026-12-08")
        first.close()

        val reopened = Room.databaseBuilder(context, LifeOsDatabase::class.java, name).allowMainThreadQueries().build()
        assertEquals(1, reopened.transactions().all().count { it.description == "Lunch" })
        assertEquals(12_050L, reopened.transactions().all().first { it.description == "Lunch" }.amountMinor)
        assertEquals(1, reopened.tasks().all().count { it.title == "Pay rent" })

        val importer = BackupImporter(reopened)
        val backup = """
            {"app":"LIFE_OS","data":{
              "preferences":[{"profileName":"Imported","onboardingCompleted":false,"currency":"INR","timezone":"Asia/Kolkata","theme":"light","updatedAt":"t"}],
              "accounts":[{"id":"$accountId","name":"Cash","type":"cash","openingBalanceMinor":1000000,"color":"#fff","isArchived":false,"isDemo":false,"createdAt":"t","updatedAt":"t"}],
              "transactions":[{"id":"imported-tx","type":"income","amountMinor":500000,"accountId":"$accountId","category":"Salary","date":"2026-12-01","occurredAt":"t","description":"Imported salary","isRecurring":false,"recurrenceRule":"none","isDemo":false,"createdAt":"t","updatedAt":"t","incomeSource":"salary","incomeStatus":"received"}]
            }}
        """.trimIndent()
        val report = importer.importJson(backup)
        assertTrue(report.rejected == 0)
        assertEquals(1, reopened.transactions().all().count { it.description == "Lunch" })
        assertEquals("imported-tx", reopened.transactions().all().first { it.description == "Imported salary" }.id)
        assertEquals(500000L, reopened.transactions().all().first { it.id == "imported-tx" }.amountMinor)
        assertEquals("2026-12-01", reopened.transactions().all().first { it.id == "imported-tx" }.date)
        assertEquals(accountId, reopened.transactions().all().first { it.id == "imported-tx" }.accountId)
        assertEquals(true, reopened.preferences().get()?.onboardingCompleted)
        assertEquals("Imported", reopened.preferences().get()?.profileName)
        assertEquals("light", reopened.preferences().get()?.theme)
        val again = importer.importJson(backup)
        assertTrue(again.rejected == 0)
        assertEquals(1, reopened.transactions().all().count { it.id == "imported-tx" })
        assertEquals(1, reopened.transactions().all().count { it.description == "Lunch" })
        reopened.close()
        context.deleteDatabase(name)
    } }
}
