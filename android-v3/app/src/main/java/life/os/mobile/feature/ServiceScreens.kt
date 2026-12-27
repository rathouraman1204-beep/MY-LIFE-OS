package life.os.mobile.feature

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import life.os.mobile.core.designsystem.ChromiumButton
import life.os.mobile.core.designsystem.ChromiumCard
import life.os.mobile.core.designsystem.ChromiumPageHeader
import life.os.mobile.core.designsystem.ChromiumStatusIndicator
import life.os.mobile.core.designsystem.LocalChromium

@Composable
fun ProtectionScreen() {
    val context = LocalContext.current
    val colors = LocalChromium.current
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ChromiumPageHeader("Digital Protection", "V2 feed blocking stays off in this V3 build until a device test.")
        ChromiumCard {
            Text("Protection", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
            ChromiumStatusIndicator("Not enabled", "warn")
            Text("The current LIFE OS app blocks Reels, Shorts, and selected sites through an accessibility service. V3 does not turn that service on, because a partial port could block the wrong screen and this environment cannot test it.", color = colors.textSecondary)
            Text("You can open Android accessibility settings. Enabling a service here does not start V3 blocking.", color = colors.textMuted, fontSize = 12.sp)
            ChromiumButton("Open accessibility settings", {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun PhoneServicesScreen() {
    val context = LocalContext.current
    val colors = LocalChromium.current
    var status by remember { mutableStateOf(placeStatus(context)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        status = placeStatus(context)
    }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ChromiumPageHeader("Phone services", "Timer notice, widgets, assist tile, and place status.")
        ChromiumCard {
            Text("Available in V3", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
            Text("Focus timer notification, Today widget, task widget, spending widget, focus widget, and the JARVIS quick-settings tile.", color = colors.textSecondary)
        }
        ChromiumCard {
            Text("Places", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
            Text(status, color = colors.textSecondary)
            ChromiumButton("Allow location", { permission.launch(Manifest.permission.ACCESS_FINE_LOCATION) }, Modifier.fillMaxWidth(), filled = false)
            ChromiumButton("Save current location as workplace", {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                    status = "Location permission is required before a workplace can be saved."
                    return@ChromiumButton
                }
                val manager = context.getSystemService(LocationManager::class.java)
                val location = manager.getLastKnownLocation(LocationManager.GPS_PROVIDER) ?: manager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                if (location == null) {
                    status = "No recent location is available yet. Open the phone location and try again."
                } else {
                    context.getSharedPreferences("life_os_v3_places", 0).edit()
                        .putString("work", "${location.latitude},${location.longitude}")
                        .apply()
                    status = "Workplace saved on this phone. Background place alerts are not started."
                }
            }, Modifier.fillMaxWidth())
        }
        ChromiumCard {
            Text("Still in the current LIFE OS app", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
            Text("Background place alerts, exact lock-screen timer alarms, and the protected browser remain in the current app. V3 does not start those background services without a device test.", color = colors.textSecondary)
        }
    }
}

private fun placeStatus(context: android.content.Context): String {
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val saved = context.getSharedPreferences("life_os_v3_places", 0).getString("work", null)
    return when {
        !granted -> "Location permission is off."
        saved.isNullOrBlank() -> "Location permission is on. No workplace is saved."
        else -> "Workplace saved locally. Coordinates stay on this phone."
    }
}
