package life.os.mobile

import life.os.mobile.core.common.CsvLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvLedgerTest {
    @Test
    fun parseAcceptsV2HeadersAndRejectsBadRows() {
        val csv = """
            Date,Type,Description,Category,Amount
            2026-12-08,expense,Lunch,Dining & Coffee,120.50
            bad,expense,Skip,General,10
        """.trimIndent()
        val result = CsvLedger.parse(csv)
        assertEquals(1, result.validRows.size)
        assertEquals(12050L, result.validRows.first().amountMinor)
        assertTrue(result.errors.isNotEmpty())
        assertEquals("2026-12-08|12050|cash|lunch", CsvLedger.importHash("2026-12-08", 12050, "cash", "Lunch"))
    }
}
