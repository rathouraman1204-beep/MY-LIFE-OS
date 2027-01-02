package life.os.mobile.diagnostics

import android.os.Bundle
import android.os.SystemClock
import android.view.Choreographer
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Isolated typing screen. No database, network, observers, or glass effects.
 * If this screen is also slow, the stall is outside AMAX screen state.
 */
class TypingDiagnosticActivity : ComponentActivity() {
    private val samples = mutableListOf<Long>()
    private var pendingKeyAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PerfProbe.install(application)
        PerfProbe.note("typing diagnostic opened")
        setContent {
            var text by remember { mutableStateOf("") }
            var summary by remember { mutableStateOf("Type in the field. Latency is keystroke to the next frame.") }
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("Typing check", style = TextStyle(fontSize = 22.sp, color = Color(0xFF1F1B24)))
                Text(
                    "This screen has one text field. It does not open the database, network, or AMAX observers.",
                    style = TextStyle(fontSize = 14.sp, color = Color(0xFF4F4957)),
                )
                BasicTextField(
                    value = text,
                    onValueChange = { next ->
                        pendingKeyAt = SystemClock.elapsedRealtimeNanos()
                        text = next
                        Choreographer.getInstance().postFrameCallback {
                            if (pendingKeyAt == 0L) return@postFrameCallback
                            val ms = (SystemClock.elapsedRealtimeNanos() - pendingKeyAt) / 1_000_000
                            pendingKeyAt = 0L
                            samples += ms
                            summary = summarize(samples)
                            PerfProbe.note("typing sample ${ms} ms chars=${next.length}")
                        }
                    },
                    textStyle = TextStyle(fontSize = 18.sp, color = Color(0xFF1F1B24)),
                    cursorBrush = SolidColor(Color(0xFF5E40A0)),
                    modifier = Modifier.padding(vertical = 8.dp),
                    decorationBox = { inner ->
                        Column {
                            if (text.isEmpty()) Text("Type here", color = Color(0xFF8A8390), fontSize = 18.sp)
                            inner()
                        }
                    },
                )
                Text(summary, style = TextStyle(fontSize = 14.sp, color = Color(0xFF1F1B24)))
                Text(
                    "Results are also written to the app perf log.",
                    style = TextStyle(fontSize = 13.sp, color = Color(0xFF625C69)),
                )
            }
        }
    }

    override fun onDestroy() {
        if (samples.isNotEmpty()) PerfProbe.note("typing diagnostic closed ${summarize(samples)}")
        super.onDestroy()
    }

    companion object {
        fun summarize(samples: List<Long>): String {
            if (samples.isEmpty()) return "No keystrokes measured yet."
            val sorted = samples.sorted()
            val p50 = sorted[sorted.size / 2]
            val p95 = sorted[((sorted.size - 1) * 95) / 100]
            val worst = sorted.last()
            return "Keystrokes ${samples.size}. Median ${p50} ms. p95 ${p95} ms. Worst ${worst} ms."
        }
    }
}
