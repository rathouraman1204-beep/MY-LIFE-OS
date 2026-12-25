package life.os.mobile

import life.os.mobile.core.common.Money
import org.junit.Assert.assertEquals
import org.junit.Test

class MoneyTest {
    @Test
    fun parseAndFormatKeepMinorUnits() {
        assertEquals(125050L, Money.parseToMinor("1250.50"))
        assertEquals(0L, Money.parseToMinor(""))
        assertEquals(6000L, Money.parseToMinor("₹60"))
    }
}
