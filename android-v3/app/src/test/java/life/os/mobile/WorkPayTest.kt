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
    fun daysOffArePaidAndOnlyUnpaidLeaveIsCut() {
        fun day(i: Int, s: String) = WorkDayEntity("2026-12-%02d".format(i), s, 1.0, null, null, 0, "", null, "t")
        val statuses = List(21) { "worked" } + "paid_leave" + List(5) { "unpaid_leave" } + List(4) { "day_off" }
        val month = statuses.mapIndexed { i, s -> day(i + 1, s) }
        assertEquals(15_600_00L, WorkPay.monthEstimate(month, PayRule("daily", 600_00, 30, 480)))
        assertEquals(800_00L, WorkPay.estimate(day(1, "day_off"), PayRule("hourly", 100_00, 30, 480)))
        val full = (1..31).map { day(it, if (it % 5 == 0) "day_off" else "worked") }
        assertEquals(26_000_00L, WorkPay.monthEstimate(full, PayRule("monthly", 26_000_00, 26, 480)))
    }

    @Test
    fun leaveWithoutPayRuleStaysUnpriced() {
        val day = WorkDayEntity("2026-12-08", "leave", 1.0, null, null, 0, "", null, "t")
        assertEquals(0L, WorkPay.estimate(day, null))
    }
}
