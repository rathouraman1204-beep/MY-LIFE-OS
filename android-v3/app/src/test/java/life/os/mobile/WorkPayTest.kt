package life.os.mobile

import life.os.mobile.core.common.PayRule
import life.os.mobile.core.common.WorkPay
import life.os.mobile.core.database.WorkDayEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class WorkPayTest {
    @Test
    fun monthlyPayUsesRecordedUnitsAndPaidDays() {
        val day = WorkDayEntity("2026-12-08", "present", 1.0, null, null, 0, "", null, "t")
        val rule = PayRule("monthly", 300_000_00, 30, 480)
        assertEquals(10_000_00L, WorkPay.estimate(day, rule))
    }

    @Test
    fun leaveWithoutPayRuleStaysUnpriced() {
        val day = WorkDayEntity("2026-12-08", "leave", 1.0, null, null, 0, "", null, "t")
        assertEquals(0L, WorkPay.estimate(day, null))
    }
}
