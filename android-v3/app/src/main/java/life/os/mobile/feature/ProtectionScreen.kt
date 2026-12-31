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
import life.os.mobile.protection.*

@Composable
fun ProtectionScreen(initial: String = "feeds") {
    var section by rememberSaveable { mutableStateOf(initial) }
    val c = LocalChromium.current
    val context = LocalContext.current
    val actions = LocalActions.current
    val link by Protection.link.collectAsState()
    val revision by Protection.revision.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    var explain by rememberSaveable { mutableStateOf(false) }
    var denied by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        tick++
        Protection.changed()
        onPauseOrDispose { }
    }
    val config = remember(revision, tick) { Protection.load(context) }
    val access = remember(revision, tick, link) { Protection.hasAccess(context) }
    val notify = remember(revision, tick) { ProtectionNotices.allowed(context) }
    val muted = remember(revision, tick) { !ProtectionNotices.allowed(context, ProtectionNotices.STATUS_CHANNEL) || !ProtectionNotices.allowed(context, ProtectionNotices.BLOCK_CHANNEL) }
    val now = System.currentTimeMillis()
    val status = Protection.status(config, access, link, now)
    LaunchedEffect(config.pausedUntil) {
        val wait = config.pausedUntil - System.currentTimeMillis()
        if (wait > 0) { kotlinx.coroutines.delay(wait + 300); tick++ }
    }

    val appInfo = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
    fun open(intent: Intent) {
        if (runCatching { context.startActivity(intent) }.isFailure && runCatching { context.startActivity(appInfo) }.isFailure)
            actions.notify("Open Android settings to change this.")
    }
    fun openAccess() = open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    fun openNotices() = open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        denied = !ok
        tick++
        Protection.changed()
    }
    fun allowNotices() = if (Build.VERSION.SDK_INT >= 33 && !denied && !notify) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else openNotices()

    val view = ProtectionView(config, access, link, status, revision + tick)
    LaunchedEffect(revision) { ProtectionHealth.sync(context) }
    ScreenList {
        item { FilterRow(listOf("feeds", "limits", "web", "setup"), section, { mapOf("feeds" to "Feeds", "limits" to "App limits", "web" to "Websites", "setup" to "Setup & help").getValue(it) }) { section = it } }
        if (section == "limits") limitItems(view)
        if (section == "web") item { WebFilterContent(view) }
        if (section == "feeds") {
        item {
            ChromiumCard {
                CardHeader("Feed protection", icon = Icons.Rounded.Shield) { ChromiumStatusIndicator(status.title, status.tone) }
                val names = ProtectionNotices.feedNames(config)
                Body(when (status) {
                    ProtectionStatus.Off -> "Nothing is being blocked. Choose a feed below to begin."
                    ProtectionStatus.NeedsAccess -> "Nothing is being blocked yet. Turn on AMAX protection in Android's Accessibility settings."
                    ProtectionStatus.Disconnected -> "Nothing is being blocked. Access is on, but Android hasn't connected the service. Turn AMAX protection off and on again in Accessibility settings."
                    ProtectionStatus.Problem -> "${link.issue.orEmpty()} Blocking is stopped until you retry."
                    ProtectionStatus.Paused -> "Nothing is blocked until ${ProtectionNotices.time(context, config.pausedUntil)}."
                    ProtectionStatus.Unverified -> "AMAX is watching Snapchat but hasn't recognized the selected sections on this phone yet."
                    ProtectionStatus.Waiting -> "The service is ready. $names will be blocked while a focus timer runs."
                    ProtectionStatus.Active -> "Watching for $names. ${if (config.blockedToday == 0) "Nothing blocked yet today." else "Blocked ${Labels.count(config.blockedToday, "time")} today."}"
                })
                when (status) {
                    ProtectionStatus.NeedsAccess -> PrimaryButton("Set up access") { explain = true }
                    ProtectionStatus.Disconnected -> PrimaryButton("Open Accessibility settings") { openAccess() }
                    ProtectionStatus.Problem -> PrimaryButton("Retry") { Protection.changed() }
                    ProtectionStatus.Paused -> PrimaryButton("Resume now") { Protection.resume(context) }
                    ProtectionStatus.Waiting -> PrimaryButton("Go to focus timer") { actions.go(Routes.Focus) }
                    ProtectionStatus.Active -> ChromiumButton("Pause for 15 minutes", { Protection.pause(context) }, Modifier.fillMaxWidth(), filled = false)
                    ProtectionStatus.Unverified -> PrimaryButton("Check Snapchat layout") { actions.go(Routes.SnapCheck) }
                    ProtectionStatus.Off -> Unit
                }
            }
        }
        if (config.anyFeedRule && (!notify || muted)) item {
            Banner(if (notify) "Some protection notifications are turned off in Android." else "Notifications are off, so AMAX can't tell you when it blocks a feed.",
                "warn", Icons.Rounded.NotificationsOff, "Allow") { allowNotices() }
        }
        item {
            Section("Feeds to block") {
                ListCard {
                    Feed.entries.forEachIndexed { i, f ->
                        if (i > 0) Hairline()
                        SwitchRow(f.label, f.keeps, f in config.feeds) { on ->
                            Protection.update(context) { it.copy(feeds = if (on) it.feeds + f else it.feeds - f) }
                            if (on && !access) explain = true
                        }
                    }
                }
            }
        }
        item { Section("Snapchat") { SnapchatRules(ProtectionView(config, access, link, status, revision + tick)) { explain = true } } }
        item {
            Section("Payment apps") {
                ChromiumCard {
                    Body("Paytm, Google Pay, PhonePe, WhatsApp Pay, and other payment apps stop working while AMAX accessibility is on. Those apps check Android's list of enabled accessibility services. AMAX cannot stay on that list and hide from them.")
                    Body("Turn AMAX accessibility off before you pay. After paying, turn AMAX protection back on in Accessibility settings. Google Pay may also need a phone restart.")
                    if (access) PrimaryButton("Turn off AMAX accessibility") {
                        if (!Protection.stopAccessibilityForPayment()) openAccess()
                    } else PrimaryButton("Open accessibility settings") { openAccess() }
                }
            }
        }
        item {
            Section("When to block") {
                Segmented(listOf(false, true), config.focusOnly, { if (it) "During focus" else "Always" }) { v -> Protection.update(context) { it.copy(focusOnly = v) } }
            }
        }
        }
        if (section == "setup") {
        item {
            Section("Notifications") {
                ListCard {
                    SwitchRow("Blocked feed alerts", "A quiet alert after AMAX takes you back", config.alertOnBlock) { v -> Protection.update(context) { it.copy(alertOnBlock = v) } }
                    Hairline()
                    SwitchRow("Status notification", "Shown while protection is on or paused, with pause and resume", config.showStatus) { v -> Protection.update(context) { it.copy(showStatus = v) } }
                    Hairline()
                    ListRow("Lock screen and notification settings", "Android's privacy setting controls what appears on your lock screen.", Icons.Rounded.Lock, onClick = { openNotices() }, chevron = true)
                }
            }
        }
        item {
            Section("Permissions and recovery") {
                ListCard {
                    ListRow("Accessibility access", when {
                        access && link.connected -> "On and connected"
                        access -> "On, but the service isn't connected"
                        else -> "Off. Required to recognize feeds and go back."
                    }, Icons.Rounded.Accessibility, onClick = { if (access) openAccess() else explain = true }, chevron = true)
                    Hairline()
                    ListRow("Notifications", if (notify) "Allowed" else "Off. Optional, but needed for alerts.", Icons.Rounded.Notifications, onClick = { allowNotices() }, chevron = true)
                    Hairline()
                    ListRow("Battery settings", when {
                        DeviceHealth.restricted(context) -> "Android is restricting AMAX in the background."
                        DeviceHealth.unrestricted(context) -> "Unrestricted"
                        else -> "Optimized. Android may stop AMAX in the background."
                    }, Icons.Rounded.BatteryChargingFull,
                        onClick = { open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }, chevron = true)
                    Hairline()
                    ListRow("App info", "Use this for restricted settings or your phone maker's background options.", Icons.Rounded.Info, onClick = { open(appInfo) }, chevron = true)
                }
            }
        }
        item {
            Section(if (DeviceHealth.vivo()) "Keeping AMAX running on Vivo" else "If protection keeps stopping") {
                ChromiumCard {
                    Body("1. Turn AMAX protection off and on again in Accessibility settings.")
                    Body("2. In App info, allow background activity and set battery use to Unrestricted.")
                    Body(if (DeviceHealth.vivo()) "3. In iManager or Settings, allow Autostart for AMAX and allow high background power usage. Lock AMAX in Recents if that option exists."
                    else "3. On Vivo, Xiaomi, Oppo, and similar phones, also allow Autostart for AMAX.")
                    Caption("Android doesn't tell apps about phone makers' own battery switches. If one of them stops AMAX, protection shows as Disconnected. Force-stopping AMAX also stops protection.")
                }
            }
        }
        item {
            Section("What to expect") {
                ChromiumCard {
                    Body("AMAX recognizes feeds by their layout in the Instagram, YouTube, and Snapchat apps. An app update, split screen, or a browser can stop it from working, so blocking isn't guaranteed.")
                    Body("AMAX checks layout and, in Snapchat, the labels of selected tabs. Messages aren't read, and AMAX keeps just today's total and the latest Snapchat result.")
                }
            }
        }
        }
    }

    if (explain) AppSheet("Allow accessibility access", { explain = false }, footer = {
        PrimaryButton("Continue to settings") { explain = false; openAccess() }
        ChromiumButton("Not now", { explain = false }, Modifier.fillMaxWidth(), filled = false)
    }) {
        Body("Android gives accessibility services broad access to the screen. AMAX uses it only for the apps covered by your rules, to spot blocked screens and leave them.")
        Body("It checks layout names, sizes, selected Snapchat tabs, and browser addresses if you turn on the browser filter. It doesn't read your messages, take screenshots, or send anything off this phone.")
        Title("How to turn it on")
        Body("In Accessibility, open Downloaded apps or Installed apps, choose AMAX protection, and turn it on. You can turn it off there at any time.")
        if (Build.VERSION.SDK_INT >= 33) {
            Body("If Android says the setting is restricted, open App info, tap the three-dot menu, and choose Allow restricted settings.")
            LinkButton("Open App info", { open(appInfo) })
        }
    }
}
