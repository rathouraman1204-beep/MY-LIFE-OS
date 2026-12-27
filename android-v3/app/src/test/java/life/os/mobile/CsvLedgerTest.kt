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

    @Test
    fun parseKeepsTransfersAndAccountNames() {
        val csv = """
            Date,Type,Description,Category,Amount,Account,ToAccount,Essentiality,Notes
            2026-12-08,transfer,Move cash,Transfer,500.00,Cash,Bank,,wallet
        """.trimIndent()
        val row = CsvLedger.parse(csv).validRows.single()
        assertEquals("transfer", row.type)
        assertEquals("Cash", row.accountName)
        assertEquals("Bank", row.toAccountName)
        assertEquals(50_000L, row.amountMinor)
    }
}
