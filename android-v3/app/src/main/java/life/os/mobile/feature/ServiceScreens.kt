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
import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import life.os.mobile.widget.*

private fun allowed(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled()

@Composable
fun NotificationsScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val context = LocalContext.current
    val actions = LocalActions.current
    var granted by remember { mutableStateOf(allowed(context)) }
    var denied by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        granted = allowed(context)
        if (granted && denied) { denied = false; vm.setNotifications(true) }
        onPauseOrDispose { }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        denied = !ok
        vm.setNotifications(ok)
    }
    fun openSystem() {
        denied = true
        runCatching { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }
            .onFailure { actions.notify("Open Android settings to allow notifications.") }
    }
    val wanted = state.prefs?.notificationsEnabled == true
    val rule = state.payRule()
    val today = ReminderDigest.forDate(state.today, state.tasks, state.loans, state.savings, state.transactions, rule?.paymentDay, rule?.rateMinor)

    ScreenList(24.dp) {
        if (!granted && (wanted || denied)) item {
            Banner("Android is blocking notifications from LIFE OS.", "warn", Icons.Outlined.NotificationsOff, "Allow") {
                if (!denied && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else openSystem()
            }
        }
        item {
            ListCard {
                SwitchRow("Daily summary", "A notification about open tasks, EMIs, payday, and savings deadlines.", wanted && granted) { on ->
                    when {
                        !on || granted -> vm.setNotifications(on)
                        Build.VERSION.SDK_INT >= 33 && !denied -> ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else -> openSystem()
                    }
                }
            }
        }
        item { Caption("Android checks about twice a day and may deliver the summary a little late.", Modifier.padding(horizontal = 4.dp)) }
        item {
            Section("Due today") {
                if (today.isEmpty()) ListCard { ListRow("Nothing due today", "You're all caught up.", Icons.Outlined.CheckCircle, LocalChromium.current.success) }
                else Rows(today) { r ->
                    val task = state.tasks.find { r.kind == "task" && it.date == state.today && it.title == r.title }
                    ListRow(r.title, task?.let { taskMeta(it) } ?: if (r.kind == "salary" && rule?.basis != "monthly") "Check your pay in Work" else r.detail, iconForKind(r.kind), onClick = { actions.go(routeForKind(r.kind)) }, chevron = true)
                }
            }
        }
    }
}

@Composable
fun PhoneServicesScreen() {
    val c = LocalChromium.current
    val context = LocalContext.current
    val actions = LocalActions.current
    val manager = remember { AppWidgetManager.getInstance(context) }
    val canPin = runCatching { manager.isRequestPinAppWidgetSupported }.getOrDefault(false)
    val widgets = listOf(
        Triple("Today", "Your day at a glance", TodayWidgetProvider::class.java),
        Triple("Tasks", "Open tasks for today", TodoWidgetProvider::class.java),
        Triple("Spending", "What you've spent today", ExpenseWidgetProvider::class.java),
        Triple("Focus", "Status of your focus timer", TimerWidgetProvider::class.java),
    )
    ScreenList(24.dp) {
        item {
            Section("Home screen widgets") {
                Rows(widgets) { (name, detail, cls) ->
                    ListRow(name, detail, Icons.Outlined.Widgets, c.info, trailing = if (!canPin) null else ({
                        LinkButton("Add", {
                            val ok = runCatching { manager.requestPinAppWidget(ComponentName(context, cls), null, null) }.getOrDefault(false)
                            if (!ok) actions.notify("Add it from your home screen's widget picker.")
                        })
                    }))
                }
            }
        }
        item { Caption("Touch and hold your home screen, choose Widgets, and find LIFE OS.", Modifier.padding(horizontal = 4.dp)) }
        item {
            Section("Shortcuts") {
                ListCard {
                    ListRow("JARVIS quick settings tile", "Edit your quick settings panel and drag in the LIFE OS JARVIS tile.", Icons.Outlined.AutoAwesome)
                    Hairline()
                    ListRow("Focus notification", "Shows while a focus session is active. Tap it to return to the timer.", Icons.Outlined.Timer, c.success)
                }
            }
        }
    }
}

@Composable
fun UnavailableScreen() {
    val c = LocalChromium.current
    val actions = LocalActions.current
    ScreenList(24.dp) {
        item { Banner("These V2 features aren't available in V3 yet. They stay off until they've been built and tested on a phone.", "warn", Icons.Outlined.Block) }
        listOf(
            Triple("Cloud sync", "Nothing is uploaded or downloaded. Your data stays on this phone.", Icons.Outlined.CloudOff),
            Triple("Digital Protection", "Blocking Reels, Shorts, and websites isn't included.", Icons.Outlined.Shield),
            Triple("Place alerts", "Location-based reminders and GPS work check-in aren't included.", Icons.Outlined.LocationOff),
            Triple("V2 lock-screen timer", "V3 shows a simple focus notification, without V2's lock-screen controls and exact alarms.", Icons.Outlined.LockClock),
        ).forEach { (title, detail, icon) ->
            item {
                ChromiumCard {
                    CardHeader(title, icon = icon, tint = c.textMuted) { ChromiumStatusIndicator("Unavailable", "muted") }
                    Body(detail)
                    if (title == "Cloud sync") LinkButton("Use a backup file instead", { actions.go(Routes.Backups) })
                }
            }
        }
    }
}
