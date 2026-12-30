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
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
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

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.compose.LifecycleResumeEffect
import life.os.mobile.core.work.FocusAlarms
import life.os.mobile.core.work.FocusNotice
import life.os.mobile.widget.Widgets

@Composable
internal fun FocusAlerts(countdown: Boolean) {
    val context = LocalContext.current
    val open = rememberSettingsOpener()
    var exact by remember { mutableStateOf(FocusAlarms.exactAllowed(context)) }
    var notify by remember { mutableStateOf(FocusNotice.allowed(context)) }
    var lock by remember { mutableStateOf(FocusAlarms.showOnLockScreen(context)) }
    var explain by remember { mutableStateOf(false) }
    var denied by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        val e = FocusAlarms.exactAllowed(context)
        val n = FocusNotice.allowed(context)
        if (e != exact || n != notify) Widgets.restoreFocus(context)
        exact = e; notify = n
        onPauseOrDispose { }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        denied = !ok; notify = FocusNotice.allowed(context)
        if (ok) Widgets.restoreFocus(context)
    }
    val noticeSettings = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    Section("Alerts and lock screen") {
        ListCard {
            if (countdown) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CardHeader("End-of-timer alert", icon = Icons.Rounded.Alarm) {
                        ChromiumStatusIndicator(if (exact) "Exact alarm" else "Best effort", if (exact) "ok" else "warn")
                    }
                    Body(if (exact) "Android will alert you right when the countdown ends, even if the screen is off."
                    else "Without Alarms & reminders access, Android may deliver the alert several minutes late. Your session is still saved with the correct length.")
                    if (!exact) ChromiumButton("Allow exact alarms", { explain = true }, Modifier.fillMaxWidth(), filled = false)
                }
                Hairline()
            }
            ListRow("Timer notification", if (notify) "On, with pause, resume, and finish" else "Off. Turn on to control the timer from notifications.",
                if (notify) Icons.Rounded.Notifications else Icons.Rounded.NotificationsOff, onClick = {
                    if (!notify && !denied && Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                        ask.launch(Manifest.permission.POST_NOTIFICATIONS) else open(noticeSettings)
                }, chevron = true)
            Hairline()
            SwitchRow("Always show controls on lock screen", if (lock) "Timer controls stay visible even when sensitive content is hidden." else "Follows Android's lock-screen privacy setting.", lock) {
                lock = it; FocusAlarms.setShowOnLockScreen(context, it); Widgets.restoreFocus(context)
            }
        }
    }
    if (explain) PermissionSheet("Allow exact alarms",
        "AMAX uses exact alarms only to end a focus countdown on time.",
        "This lets AMAX wake the phone at a precise time. If you skip it or turn it off later, the timer keeps working and the alert may arrive late.",
        "Turn on Allow setting alarms and reminders, then come back.",
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))) { explain = false }
}
