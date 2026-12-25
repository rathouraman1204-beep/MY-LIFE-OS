package life.os.mobile.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import life.os.mobile.core.designsystem.ChromiumButton
import life.os.mobile.core.designsystem.ChromiumTextField
import life.os.mobile.core.designsystem.LifeOsThemes
import life.os.mobile.core.designsystem.LocalChromium

@Composable
fun OnboardingScreen(onDone: (String, String) -> Unit) {
    val colors = LocalChromium.current
    var name by remember { mutableStateOf("") }
    var style by remember { mutableStateOf("chrome") }
    Column(
        Modifier.fillMaxSize().background(colors.canvasBrush).padding(24.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("LIFE OS", color = colors.accent, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Text("Architect your future.", color = colors.textPrimary, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
        Text("This is the native V3 workspace. The current LIFE OS app stays installed beside it.", color = colors.textSecondary)
        ChromiumTextField(name, { name = it }, "Your name")
        LifeOsThemes.all.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { theme ->
                    val selected = style == theme.id
                    Box(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(24.dp))
                            .background(if (selected) colors.accent else colors.elevated)
                            .border(1.dp, if (selected) colors.accent else colors.border, RoundedCornerShape(24.dp))
                            .clickable { style = theme.id }
                            .padding(14.dp),
                    ) {
                        Text(theme.label, color = if (selected) colors.accentForeground else colors.textPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        ChromiumButton("Enter LIFE OS", { onDone(name, style) }, Modifier.fillMaxWidth())
    }
}
