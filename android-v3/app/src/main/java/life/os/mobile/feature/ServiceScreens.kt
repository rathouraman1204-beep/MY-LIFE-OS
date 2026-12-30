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
            Banner("Android is blocking notifications from AMAX.", "warn", Icons.Rounded.NotificationsOff, "Allow") {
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
                if (today.isEmpty()) ListCard { ListRow("Nothing due today", "You're all caught up.", Icons.Rounded.CheckCircle, LocalChromium.current.success) }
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
        Triple("Today", "Spending, tasks, and focus at a glance", TodayWidgetProvider::class.java),
        Triple("Tasks", "Tick off and add today's tasks", TodoWidgetProvider::class.java),
        Triple("Spending", "Today's total and quick expense entry", ExpenseWidgetProvider::class.java),
        Triple("Focus", "Start, pause, and finish your timer", TimerWidgetProvider::class.java),
    )
    ScreenList(24.dp) {
        item {
            Section("Home screen widgets") {
                Rows(widgets) { (name, detail, cls) ->
                    ListRow(name, detail, routeIcon(mapOf("Today" to "today", "Tasks" to Routes.Planner, "Spending" to "money", "Focus" to Routes.Focus).getValue(name)), c.info, trailing = if (!canPin) null else ({
                        LinkButton("Add", {
                            val ok = runCatching { manager.requestPinAppWidget(ComponentName(context, cls), null, null) }.getOrDefault(false)
                            if (!ok) actions.notify("Add it from your home screen's widget picker.")
                        })
                    }))
                }
            }
        }
        item { Caption("Touch and hold your home screen, choose Widgets, and find AMAX.", Modifier.padding(horizontal = 4.dp)) }
        item {
            Section("Shortcuts") {
                ListCard {
                    ListRow("JARVIS quick settings tile", "Edit your quick settings panel and drag in the AMAX JARVIS tile.", Icons.Rounded.AutoAwesome)
                    Hairline()
                    ListRow("Focus notification", "Shows while a focus session is active, with controls to pause, resume, or finish.", Icons.Rounded.Timer, c.success)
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
        item { Banner("These V2 features aren't available in V3 yet. They stay off until they've been built and tested on a phone.", "warn", Icons.Rounded.Block) }
        listOf(
            Triple("Cloud sync", "Nothing is uploaded or downloaded. Your data stays on this phone.", Icons.Rounded.CloudOff),
            Triple("Digital Protection", "Website filtering and Snapchat blocking aren't included. Reels and Shorts blocking is in Protection.", Icons.Rounded.Shield),
            Triple("Place alerts", "Location-based reminders and GPS work check-in aren't included.", Icons.Rounded.LocationOff),
            Triple("V2 lock-screen timer", "V3's focus notification has basic controls. It doesn't have V2's custom lock-screen panel or exact alarms.", Icons.Rounded.LockClock),
        ).forEach { (title, detail, icon) ->
            item {
                ChromiumCard {
                    CardHeader(title, icon = icon, tint = c.textMuted) { ChromiumStatusIndicator("Unavailable", "muted") }
                    Body(detail)
                    if (title == "Digital Protection") LinkButton("Open Protection", { actions.go(Routes.Protection) })
                    if (title == "Cloud sync") LinkButton("Use a backup file instead", { actions.go(Routes.Backups) })
                }
            }
        }
    }
}
