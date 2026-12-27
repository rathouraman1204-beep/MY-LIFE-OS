package life.os.mobile.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import life.os.mobile.core.designsystem.ChromiumButton
import life.os.mobile.core.designsystem.ChromiumTextField
import life.os.mobile.core.designsystem.LocalChromium

@Composable
fun OnboardingScreen(onDone: (String, String) -> Unit) {
    val colors = LocalChromium.current
    var name by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("dark") }
    Column(
        Modifier.fillMaxSize().background(colors.canvas).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("LIFE OS", color = colors.accent, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, letterSpacing = 1.4.sp)
        Text("Set up your workspace", color = colors.textPrimary, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
        Text("Choose light or dark. You can change this later in Settings.", color = colors.textSecondary, fontSize = 15.sp)
        ChromiumTextField(name, { name = it }, "Your name")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ChromiumButton("Dark", { mode = "dark" }, Modifier.weight(1f), filled = mode == "dark")
            ChromiumButton("Light", { mode = "light" }, Modifier.weight(1f), filled = mode == "light")
        }
        ChromiumButton("Enter LIFE OS", { onDone(name, mode) }, Modifier.fillMaxWidth())
    }
}
