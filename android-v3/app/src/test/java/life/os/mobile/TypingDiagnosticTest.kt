package life.os.mobile

import life.os.mobile.diagnostics.TypingDiagnosticActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TypingDiagnosticTest {
    @Test
    fun summaryUsesMeasuredSamplesOnly() {
        assertEquals("No keystrokes measured yet.", TypingDiagnosticActivity.summarize(emptyList()))
        val summary = TypingDiagnosticActivity.summarize(listOf(12, 40, 18, 22, 16))
        assertTrue(summary.contains("Keystrokes 5"))
        assertTrue(summary.contains("Median 18 ms"))
        assertTrue(summary.contains("Worst 40 ms"))
    }
}
