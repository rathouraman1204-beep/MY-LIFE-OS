package life.os.mobile

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import life.os.mobile.core.cloud.CloudConfig
import life.os.mobile.core.data.LifeOsRepository
import life.os.mobile.core.database.LifeOsDatabase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalOnlyIsolationTest {
    @Test
    fun localOnlyRecordsStayOutOfTheCloudOutbox() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LifeOsDatabase::class.java).allowMainThreadQueries().build()
        val repository = LifeOsRepository(db, context)
        repository.initialize()
        repository.addJarvisMessage("default", "user", "local note")
        repository.rememberSearch("salary")
        val tables = db.outbox().all().map { it.tableName }.toSet()
        assertFalse(tables.any { it.contains("jarvis") || it.contains("place") || it.contains("search") || it.contains("protect") })
        assertTrue(CloudConfig.SYNCED_TABLES.none { it.contains("jarvis") || it.contains("place") })
        db.close()
    }
}
