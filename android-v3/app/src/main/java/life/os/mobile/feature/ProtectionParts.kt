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

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.compose.LifecycleResumeEffect
import life.os.mobile.protection.*

internal class ProtectionView(val config: ProtectionConfig, val access: Boolean, val link: ServiceLink, val status: ProtectionStatus, val tick: Int)

@Composable
internal fun rememberProtection(): ProtectionView {
    val context = LocalContext.current
    val link by Protection.link.collectAsState()
    val revision by Protection.revision.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val config = remember(revision, tick) { Protection.load(context) }
    val access = remember(revision, tick, link) { Protection.hasAccess(context) }
    return ProtectionView(config, access, link, Protection.status(config, access, link, System.currentTimeMillis()), revision + tick)
}

internal fun appInfoIntent(context: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

@Composable
internal fun rememberSettingsOpener(): (Intent) -> Unit {
    val context = LocalContext.current
    val actions = LocalActions.current
    return { intent ->
        if (runCatching { context.startActivity(intent) }.isFailure && runCatching { context.startActivity(appInfoIntent(context)) }.isFailure)
            actions.notify("Open Android settings to change this.")
    }
}

/** Explains a special permission before sending the user to Android. */
@Composable
internal fun PermissionSheet(title: String, why: String, allows: String, steps: String, intent: Intent, onClose: () -> Unit) {
    val open = rememberSettingsOpener()
    AppSheet(title, onClose, footer = {
        PrimaryButton("Continue to settings") { onClose(); open(intent) }
        ChromiumButton("Not now", onClose, Modifier.fillMaxWidth(), filled = false)
    }) {
        Body(why)
        FieldLabel("What Android allows")
        Body(allows)
        FieldLabel("How to turn it on")
        Body(steps)
    }
}

@Composable
internal fun AccessSheet(onClose: () -> Unit) = PermissionSheet(
    "Allow accessibility access",
    "AMAX uses accessibility access to recognize the screens and apps you chose to limit and to leave them.",
    "Android gives accessibility services broad access to the screen. AMAX checks only the apps covered by your rules, and the address bar of supported browsers if you turn that on. It doesn't read messages, take screenshots, or send anything off this phone.",
    "Open Downloaded apps or Installed apps, choose AMAX protection, and turn it on. If Android calls it restricted, open App info and choose Allow restricted settings from the three-dot menu.",
    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), onClose,
)

internal fun snapState(rule: SnapRule, v: ProtectionView): Pair<String, String> = when {
    rule !in v.config.snap -> "Off" to "muted"
    rule != SnapRule.All && SnapRule.All in v.config.snap -> "Covered by full block" to "muted"
    v.status != ProtectionStatus.Active && v.status != ProtectionStatus.Unverified -> v.status.title to v.status.tone
    rule != SnapRule.All && rule !in v.config.snapVerified -> "Not verified" to "warn"
    else -> "Active" to "ok"
}

@Composable
internal fun SnapchatRules(v: ProtectionView, needAccess: () -> Unit) {
    val context = LocalContext.current
    val actions = LocalActions.current
    var confirm by remember { mutableStateOf(false) }
    fun set(rule: SnapRule, on: Boolean) {
        Protection.update(context) { it.copy(snap = if (on) it.snap + rule else it.snap - rule) }
        if (on && !v.access) needAccess()
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ListCard {
            SnapRule.sections.forEach { r ->
                val (label, _) = snapState(r, v)
                SwitchRow("Snapchat ${r.label}", if (r in v.config.snap) "Status: $label" else "Blocks this section. Chat and camera stay available.", r in v.config.snap) { set(r, it) }
                Hairline()
            }
            SwitchRow("Block all of Snapchat", if (SnapRule.All in v.config.snap) "Status: ${snapState(SnapRule.All, v).first}. Includes chat and camera." else "Optional. Also blocks chat and camera.", SnapRule.All in v.config.snap) {
                if (it) confirm = true else set(SnapRule.All, false)
            }
            Hairline()
            ListRow("Snapchat diagnostics", "Check which sections AMAX can recognize", Icons.Rounded.Troubleshoot, onClick = { actions.go(Routes.SnapCheck) }, chevron = true)
        }
        if (SnapRule.All in v.config.snap) {
            Banner("All of Snapchat is blocked, including chat. Turn that off to keep chat available and block only Spotlight, Stories, or Discover.", "warn", Icons.Rounded.Info)
        } else if (v.config.snap.any { it !in v.config.snapVerified }) {
            Banner("Section blocking isn't verified on this phone yet. Open the section once so AMAX can recognize it. Chat stays available.", "warn", Icons.AutoMirrored.Rounded.HelpOutline)
        }
    }
    if (confirm) ConfirmDialog("Block all of Snapchat?", "You won't be able to use Snapchat chat or camera while protection is on.", "Block all", onDismiss = { confirm = false }) { set(SnapRule.All, true) }
}

@Composable
fun SnapCheckScreen() {
    val context = LocalContext.current
    val v = rememberProtection()
    var explain by remember { mutableStateOf(false) }
    val report = remember(v.tick) { SnapDiagnostics.last(context) }
    val trace = remember(v.tick) { SnapTrace.last(context) }
    val installed = remember(v.tick) { SnapDiagnostics.version(context) != null }
    val verified = remember(v.tick) { SnapDiagnostics.verified(context) }
    val checking = SnapDiagnostics.checking()
    val collecting = SnapTrace.collecting(context)
    val ready = v.access && v.link.connected
    var copied by remember { mutableStateOf(false) }
    ScreenList {
        if (!installed) item { Banner("Snapchat isn't installed on this phone.", "warn", Icons.Rounded.Info) }
        item {
            ChromiumCard {
                CardHeader("Layout check", icon = Icons.Rounded.Troubleshoot) {
                    ChromiumStatusIndicator(if (checking) "Checking" else if (ready) "Ready" else "Unavailable", if (checking) "info" else if (ready) "ok" else "bad")
                }
                KeyValue("Accessibility access", if (v.access) "On" else "Off")
                KeyValue("Service", if (v.link.connected) "Connected" else "Not connected")
                Body(if (checking) "Open one Snapchat section before ${ProtectionNotices.time(context, SnapDiagnostics.checkUntil)}, then come back. Snapchat blocking is paused during the check."
                else "For one minute, AMAX reports which section it sees without blocking Snapchat.")
                when {
                    checking -> {
                        PrimaryButton("Open Snapchat") { context.packageManager.getLaunchIntentForPackage(SnapDetector.PKG)?.let { runCatching { context.startActivity(it) } } }
                        ChromiumButton("Stop check", { SnapDiagnostics.stopCheck() }, Modifier.fillMaxWidth(), filled = false)
                    }
                    ready -> PrimaryButton("Start layout check", installed) { SnapDiagnostics.startCheck() }
                    else -> PrimaryButton(if (v.access) "Fix connection" else "Set up access") { explain = true }
                }
            }
        }
        item {
            Section("Detection pipeline") {
                ChromiumCard {
                    KeyValue("Accessibility service", if (!v.access) "Off" else if (v.link.connected) "Connected" else "Enabled, not connected")
                    KeyValue("Last event", trace.event.ifEmpty { "None yet" })
                    if (trace.at > 0) KeyValue("Event time", ProtectionNotices.time(context, trace.at))
                    KeyValue("Event package", trace.pkg.ifEmpty { "None" })
                    KeyValue("Event class", trace.cls.ifEmpty { "None" })
                    KeyValue("Foreground package", trace.foreground.ifEmpty { "None" })
                    KeyValue("Detected section", trace.section.ifEmpty { "None" })
                    KeyValue("Matched rule", trace.rule.ifEmpty { "None" })
                    KeyValue("Blocking action", trace.action.ifEmpty { "None" })
                    KeyValue("Last error", trace.error.ifEmpty { "None" })
                    if (trace.labels.isNotEmpty()) KeyValue("Bottom labels", trace.labels)
                    if (trace.nodes > 0) KeyValue("Layout items checked", "${trace.nodes} (${trace.ids} named)")
                    Caption("Open Snapchat, visit Home, Spotlight, Stories, and Discover, then come back here. Only bottom navigation labels are kept. Messages are not read or saved.")
                }
            }
        }
        item {
            Section("Full diagnostics") {
                ChromiumCard {
                    Body("Collect for up to 15 minutes while blocking stays on. Visit Chat, Camera, Spotlight, Stories, and Discover, then export the report.")
                    if (checking) Caption("Stop the layout check first. That check pauses Snapchat blocking, so Discover blocks would not be recorded.")
                    if (collecting) {
                        PrimaryButton("Open Snapchat") { context.packageManager.getLaunchIntentForPackage(SnapDetector.PKG)?.let { runCatching { context.startActivity(it) } } }
                        ChromiumButton("Stop collecting", { SnapTrace.stop(context) }, Modifier.fillMaxWidth(), filled = false)
                    } else PrimaryButton("Start collecting", ready) { SnapTrace.start(context) }
                    ChromiumButton("Copy full diagnostics", { SnapTrace.copy(context); copied = true }, Modifier.fillMaxWidth(), filled = false)
                    ChromiumButton("Export as TXT", { SnapTrace.share(context, json = false) }, Modifier.fillMaxWidth(), filled = false)
                    ChromiumButton("Export as JSON", { SnapTrace.share(context, json = true) }, Modifier.fillMaxWidth(), filled = false)
                    if (copied) Caption("Full diagnostics copied.")
                    Caption("The report includes app version, Android version, device model, detection decisions, and failed attempts. It does not include messages, passwords, or personal Snapchat information.")
                }
            }
        }
        item {
            Section("Latest result") {
                ChromiumCard {
                    if (report == null) Body("No Snapchat screen has been checked yet.")
                    else {
                        CardHeader(if (report.method == "App opened") "Snapchat" else report.section.label, ProtectionNotices.time(context, report.at)) {
                            ChromiumStatusIndicator(if (report.blocked) "Blocked" else "Not blocked", if (report.blocked) "ok" else "muted")
                        }
                        Body(report.reason)
                        if (report.method.isNotEmpty()) KeyValue("Recognized by", report.method)
                        if (report.nodes > 0) KeyValue("Layout items checked", "${report.nodes} (${report.ids} named)")
                    }
                }
            }
        }
        item {
            Section("Sections in this Snapchat version") {
                Rows(SnapRule.sections) { r ->
                    val seen = r in verified
                    ListRow(r.label, if (r in v.config.snap) "Blocking: ${snapState(r, v).first}" else "Blocking is off") {
                        ChromiumStatusIndicator(if (seen) "Recognized" else "Not seen yet", if (seen) "ok" else "muted")
                    }
                }
            }
        }
        item {
            ChromiumCard {
                Title("If a section isn't recognized")
                Body("Snapchat changes its layout often, and some versions hide the details AMAX needs. Detection works best with Snapchat in English. Discover may appear inside the Stories tab. AMAX checks again after each Snapchat update.")
                Body("Discover sits on the Stories page. Blocking Discover leaves that page. Chat and camera stay available unless Block all of Snapchat is on.")
                if (SnapRule.All !in v.config.snap) {
                    var confirm by remember { mutableStateOf(false) }
                    ChromiumButton("Block all of Snapchat", { confirm = true }, Modifier.fillMaxWidth(), filled = false)
                    if (confirm) ConfirmDialog("Block all of Snapchat?", "You won't be able to use Snapchat chat or camera while protection is on.", "Block all", onDismiss = { confirm = false }) {
                        Protection.update(context) { it.copy(snap = it.snap + SnapRule.All) }
                        if (!v.access) explain = true
                    }
                }
                Caption("Only the latest result is kept: a section name, a reason, and counts. Messages and Snaps are never read or saved.")
            }
        }
    }
    if (explain) AccessSheet { explain = false }
}
