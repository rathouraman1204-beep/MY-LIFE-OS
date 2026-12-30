package life.os.mobile.feature

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import life.os.mobile.app.*
import life.os.mobile.core.common.*
import life.os.mobile.core.database.*
import life.os.mobile.core.designsystem.*
import life.os.mobile.core.navigation.*

@Composable
fun OnboardingScreen(theme: String, onTheme: (String) -> Unit, onDone: (String, String) -> Unit) {
    val colors = LocalChromium.current
    var name by rememberSaveable { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().background(colors.canvas).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        IconBadge(Icons.Outlined.WbSunny, size = 64.dp)
        Text("Welcome to LIFE OS", style = MaterialTheme.typography.headlineLarge, color = colors.textPrimary)
        Body("Your money, work, plans, and focus in one place. Everything stays on this phone.")
        ChromiumTextField(name, { name = it }, "Your name")
        FieldLabel("Appearance")
        Segmented(listOf("light", "dark", "system"), theme, onSelect = onTheme)
        ChromiumCard {
            ListPreview(Icons.Outlined.Payments, "Log an expense in a few taps")
            ListPreview(Icons.Outlined.CheckCircle, "Tick off tasks and habits from Today")
            ListPreview(Icons.Outlined.Backup, "Import a V2 backup later in Settings")
        }
        PrimaryButton("Enter LIFE OS") { onDone(name, theme) }
    }
}

@Composable
private fun ListPreview(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, tint = LocalChromium.current.accent)
        Body(text, color = LocalChromium.current.textPrimary)
    }
}
