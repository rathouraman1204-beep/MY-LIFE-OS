package life.os.mobile

import life.os.mobile.core.common.PayRule
import life.os.mobile.core.common.SalaryLedger
import life.os.mobile.core.common.WorkPay
import life.os.mobile.core.database.TransactionEntity
import life.os.mobile.core.database.WorkDayEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SalaryAndWorkTest {
    @Test
    fun managedSalaryRowIsReusedForTheSameMonth() {
        val expected = salary("2026-12-31", "expected", "Salary expected")
        val imported = salary("2026-12-05", "received", "December salary")
        assertEquals(expected.id, SalaryLedger.managedRowForMonth(listOf(imported, expected), "2026-12")?.id)
        assertNull(SalaryLedger.managedRowForMonth(listOf(imported), "2026-12"))
        assertEquals("2026-02-28", SalaryLedger.paymentDate("2026-02-10", 31))
    }

    @Test
    fun importedAndNativeWorkStatusesPriceTheSameWay() {
        val rule = PayRule("monthly", 300_000_00, 30, 480)
        val worked = WorkDayEntity("2026-12-08", "worked", 1.0, null, null, 0, "", null, "t")
        val present = WorkDayEntity("2026-12-09", "present", 1.0, null, null, 0, "", null, "t")
        val paidLeave = WorkDayEntity("2026-12-10", "paid_leave", 1.0, null, null, 0, "", null, "t")
        val unpaid = WorkDayEntity("2026-12-11", "unpaid_leave", 1.0, null, null, 0, "", null, "t")
        assertEquals(10_000_00L, WorkPay.estimate(worked, rule))
        assertEquals(10_000_00L, WorkPay.estimate(present, rule))
        assertEquals(10_000_00L, WorkPay.estimate(paidLeave, rule))
        assertEquals(0L, WorkPay.estimate(unpaid, rule))
    }

    private fun salary(date: String, status: String, description: String) = TransactionEntity(
        "id-$description", "income", 40_000_00, "cash", null, "Salary", "salary", null,
        date, "t", description, null, false, "none", status, 40_000_00, null, false, "t", "t",
    )
}
