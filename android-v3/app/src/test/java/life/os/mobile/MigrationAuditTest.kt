package life.os.mobile

import life.os.mobile.core.data.MigrationAudit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationAuditTest {
    @Test
    fun reportsCountsBrokenLinksAndUnsupportedKeys() {
        val raw = """
            {"app":"LIFE_OS","data":{
              "accounts":[{"id":"cash"}],
              "transactions":[{"id":"t1","accountId":"missing"},{"id":"t1","accountId":"cash"}],
              "activeTimer":[{"id":"active"}],
              "tasks":[{"id":"task-1"}]
            }}
        """.trimIndent()
        val report = MigrationAudit.inspect(raw)
        assertEquals(1, report.sourceCounts["accounts"])
        assertEquals(2, report.sourceCounts["transactions"])
        assertEquals(1, report.sourceCounts["tasks"])
        assertTrue(report.unsupportedKeys.contains("activeTimer"))
        assertTrue(report.duplicateIds.any { it.contains("t1") })
        assertTrue(report.brokenLinks.any { it.contains("missing") })
    }
}
