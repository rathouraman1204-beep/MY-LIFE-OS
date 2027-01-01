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

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import life.os.mobile.protection.*

internal fun minutesText(ms: Long) = Labels.duration((ms / 60_000).toInt())

@Composable
internal fun UsageSheet(onClose: () -> Unit) {
    val context = LocalContext.current
    PermissionSheet("Allow usage access",
        "AMAX needs usage access to measure how long you've used the apps you limit today.",
        "Android lets apps with this access see which apps you use and for how long. AMAX counts only today's time in the apps you choose. It doesn't save or send that history.",
        "Choose AMAX and turn on Permit usage access. You can turn it off there at any time.",
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}")).let {
            if (it.resolveActivity(context.packageManager) != null) it else Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        }, onClose)
}

internal fun LazyListScope.limitItems(v: ProtectionView) {
    item { LimitsContent(v) }
    item { SuppressionCard(v) }
}

@Composable
private fun LimitsContent(v: ProtectionView) {
    val c = LocalChromium.current
    val context = LocalContext.current
    val limits = remember(v.tick) { AppLimits.all(context) }
    val usageOn = remember(v.tick) { AppLimits.hasUsageAccess(context) }
    val status = remember(v.tick, v.link) { AppLimits.status(context, limits, v.link) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var usage by remember { mutableStateOf<Map<String, Long>?>(null) }
    var sheet by remember { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(limits, usageOn, v.tick) {
        while (true) {
            now = System.currentTimeMillis()
            usage = withContext(Dispatchers.IO) { AppLimits.usage(context, limits.map { it.pkg }.toSet(), now) }
            delay(30_000)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ChromiumCard {
            CardHeader("App limits", icon = Icons.Rounded.HourglassBottom) { ChromiumStatusIndicator(status.title, status.tone) }
            Body(when (status) {
                ProtectionStatus.Off -> "Set a daily time limit for any app. When time runs out, AMAX closes it and shows your limit."
                ProtectionStatus.NeedsAccess -> "Limits aren't being enforced. ${if (!usageOn) "Usage access" else "Accessibility access"} is needed."
                ProtectionStatus.Disconnected -> "Limits aren't being enforced because Android disconnected the service. Turn AMAX protection off and on in Accessibility settings."
                ProtectionStatus.Problem -> v.link.issue.orEmpty()
                else -> "Watching ${Labels.count(limits.size, "app")}. Time resets at midnight."
            })
            KeyValue("Next reset", "Midnight, ${ProtectionNotices.time(context, AppLimits.nextReset(now))}")
            when {
                status == ProtectionStatus.NeedsAccess -> PrimaryButton(if (!usageOn) "Allow usage access" else "Set up access") { sheet = if (!usageOn) "usage" else "access" }
                status == ProtectionStatus.Disconnected -> PrimaryButton("Fix connection") { sheet = "access" }
                status == ProtectionStatus.Problem -> PrimaryButton("Retry") { Protection.changed() }
                else -> Unit
            }
            ChromiumButton("Add an app limit", { sheet = "pick" }, Modifier.fillMaxWidth(), filled = status == ProtectionStatus.Off || status == ProtectionStatus.Active, icon = Icons.Rounded.Add)
        }
        limits.forEach { l ->
            val name = remember(l.pkg) { AppLimits.label(context, l.pkg) }
            val used = usage?.get(l.pkg)
            val over = used != null && used >= l.limitMs
            ChromiumCard(onClick = { editing = l.pkg }) {
                val (label, tone) = when {
                    status != ProtectionStatus.Active -> "Unavailable" to "bad"
                    l.paused(now) -> "Paused" to "warn"
                    over -> "Limit reached" to "bad"
                    else -> "Within limit" to "ok"
                }
                CardHeader(name, "${Labels.duration(l.minutes)} a day") { ChromiumStatusIndicator(label, tone) }
                if (used == null) Caption(if (usageOn) "Usage isn't available right now." else "Allow usage access to see time used.")
                else {
                    ChromiumProgressIndicator(used.toFloat() / l.limitMs, color = if (over) c.danger else c.accent)
                    Row {
                        Stat("Used", minutesText(used), Modifier.weight(1f))
                        Stat("Remaining", minutesText((l.limitMs - used).coerceAtLeast(0)), Modifier.weight(1f))
                    }
                }
                if (l.paused(now)) Caption("Paused until ${ProtectionNotices.time(context, l.pausedUntil)}")
            }
        }
        Section("Permissions for limits") {
            ListCard {
                ListRow("Usage access", if (usageOn) "On. Measures time in limited apps." else "Off. Needed to measure time used.", Icons.Rounded.QueryStats, onClick = { sheet = "usage" }, chevron = true)
                Hairline()
                ListRow("Accessibility access", if (v.access && v.link.connected) "On and connected" else if (v.access) "On, but disconnected" else "Off. Needed to close an app at its limit.",
                    Icons.Rounded.Accessibility, onClick = { sheet = "access" }, chevron = true)
            }
        }
        Caption("AMAX, your home screen, Settings, and your phone app can't be limited. Limits follow this phone's clock and time zone.", Modifier.padding(horizontal = 4.dp))
    }
    when (sheet) {
        "usage" -> UsageSheet { sheet = null }
        "access" -> AccessSheet { sheet = null }
        "pick" -> AppPicker(limits.map { it.pkg }.toSet(), { sheet = null }) { sheet = null; editing = it }
    }
    editing?.let { pkg ->
        val old = limits.find { it.pkg == pkg }
        var text by rememberText(old?.minutes?.toString() ?: "30")
        val minutes = text.toIntOrNull()?.takeIf { it in 1..1440 }
        AppSheet(AppLimits.label(context, pkg), { editing = null }, footer = {
            PrimaryButton("Save limit", minutes != null) {
                AppLimits.set(context, pkg, minutes!!)
                editing = null
                if (!usageOn) sheet = "usage" else if (!v.access) sheet = "access"
            }
        }) {
            Choices("Daily limit", listOf(15, 30, 45, 60, 90, 120), minutes, { Labels.duration(it) }) { text = it.toString() }
            ChromiumTextField(text, { text = it.filter(Char::isDigit).take(4) }, "Minutes per day", keyboardOptions = NumberKeys, supporting = "Between 1 and 1440")
            if (old != null) {
                if (old.paused(now)) ChromiumButton("Resume limit", { AppLimits.pause(context, pkg, 0); editing = null }, Modifier.fillMaxWidth(), filled = false)
                else {
                    ChromiumButton("Pause for 15 minutes", { AppLimits.pause(context, pkg, System.currentTimeMillis() + Protection.PAUSE_MS); editing = null }, Modifier.fillMaxWidth(), filled = false)
                    ChromiumButton("Pause until midnight", { AppLimits.pause(context, pkg, AppLimits.nextReset(System.currentTimeMillis())); editing = null }, Modifier.fillMaxWidth(), filled = false)
                }
                DeleteButton("Remove limit", "This app will no longer have a daily limit.") { removing = pkg }
            }
        }
    }
    removing?.let { pkg ->
        LimitLockSheet("Remove app limit", { removing = null }) {
            AppLimits.remove(context, pkg)
            removing = null
            editing = null
        }
    }
}

@Composable
private fun AppPicker(taken: Set<String>, onClose: () -> Unit, onPick: (String) -> Unit) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var q by rememberText("")
    LaunchedEffect(Unit) { apps = withContext(Dispatchers.IO) { AppLimits.launchable(context) } }
    AppSheet("Choose an app", onClose) {
        ChromiumTextField(q, { q = it }, "Search apps")
        val list = apps?.filter { it.first !in taken && it.second.contains(q.trim(), true) }
        when {
            list == null -> Caption("Loading apps…")
            list.isEmpty() -> Body("No matching apps.")
            else -> Rows(list.take(60)) { (pkg, name) -> ListRow(name, onClick = { onPick(pkg) }, chevron = true) }
        }
    }
}

@Composable
private fun SuppressionCard(v: ProtectionView) {
    val context = LocalContext.current
    val connected by Suppression.connected.collectAsState()
    val on = remember(v.tick) { Suppression.enabled(context) }
    val access = remember(v.tick, connected) { Suppression.hasAccess(context) }
    val status = remember(v.tick, connected) { Suppression.status(context) }
    var explain by remember { mutableStateOf(false) }
    LaunchedEffect(on, access) { LimitNotificationListener.reconnect(context) }
    Section("Notification suppression") {
        ChromiumCard(padding = 0.dp, spacing = 0.dp) {
            SwitchRow("Hold notifications at the limit", "Optional. Applies only to apps with a limit, after their time runs out.", on) {
                Suppression.set(context, it)
                if (it && !access) explain = true
            }
            if (on) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ChromiumStatusIndicator(status.title, status.tone)
                Body(when (status) {
                    ProtectionStatus.NeedsAccess -> "Nothing is being held. ${if (!access) "Notification access" else "Usage access"} is needed."
                    ProtectionStatus.Disconnected -> "Nothing is being held because Android disconnected the listener. Turn AMAX limit notifications off and on in Notification access."
                    else -> "Notifications from apps over their limit are held until midnight. Calls, alarms, and AMAX notifications always come through."
                })
                Caption("Held notifications return at midnight, even if you turn this off sooner.")
                if (status == ProtectionStatus.NeedsAccess && !access) PrimaryButton("Allow notification access") { explain = true }
                if (status == ProtectionStatus.Disconnected) PrimaryButton("Fix connection") { explain = true }
            }
        }
    }
    if (explain) PermissionSheet("Allow notification access",
        "AMAX needs notification access to hold back notifications from apps that have reached their daily limit.",
        "Android lets apps with this access see and dismiss all notifications. AMAX checks only which app sent a notification. It never reads or saves the message.",
        "Choose AMAX limit notifications and allow access. Turning the switch off here stops suppression right away.",
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) { explain = false }
}
