package life.os.mobile

import life.os.mobile.core.common.CalendarEvents
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.YearMonth

class CalendarEventsTest {
    @Test
    fun salaryDayClampsToMonthEndAndLeapDay() {
        assertEquals("2026-02-28", CalendarEvents.salaryDate(YearMonth.of(2026, 2), 31).toString())
        assertEquals("2024-02-29", CalendarEvents.salaryDate(YearMonth.of(2024, 2), 31).toString())
        assertEquals("2026-04-30", CalendarEvents.salaryDate(YearMonth.of(2026, 4), 31).toString())
        assertEquals("2026-01-15", CalendarEvents.salaryDate(YearMonth.of(2026, 1), 15).toString())
    }
}
