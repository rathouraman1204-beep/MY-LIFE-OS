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
import life.os.mobile.core.data.MigrationAudit
import life.os.mobile.core.data.MigrationAuditReport

@Composable
fun SettingsScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    val actions = LocalActions.current
    val prefs = state.prefs ?: return
    var sheet by rememberSaveable { mutableStateOf("") }
    var wipe by remember { mutableStateOf(false) }
    val close = { sheet = "" }

    ScreenList(24.dp) {
        item {
            ListCard { ListRow(prefs.profileName, "${prefs.currency} · ${prefs.timezone.replace('_', ' ')}", Icons.Rounded.Person, onClick = { sheet = "profile" }, chevron = true) }
        }
        item {
            Section("Appearance") {
                ListCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FieldLabel("Theme")
                        Segmented(listOf("light", "dark", "system"), prefs.theme) { vm.setAppearance(theme = it) }
                        Spacer(Modifier.height(4.dp))
                        FieldLabel("Glass effect")
                        Segmented(listOf(0, 1, 2), state.device.glassLevel, { listOf("Off", "Subtle", "Full")[it] }) { vm.setGlassLevel(it) }
                        Caption(if (blurSupported()) "Adds translucency and a soft edge to cards, and blurs what scrolls behind the bottom bar." else "Adds translucency and a soft edge. Background blur needs Android 12 or later.")
                    }
                    Hairline()
                    SwitchRow("Reduce motion", if (systemMotionOff()) "On because Android animations are turned off" else "Turn off transitions and navigation animation", LocalChromiumMotion.current.reducedMotion) { vm.setReducedMotion(it) }
                }
            }
        }
        item {
            Section("Preferences") {
                ListCard {
                    ListRow("Daily focus target", if (prefs.dailyStudyTargetMinutes > 0) Labels.duration(prefs.dailyStudyTargetMinutes) else "Off", Icons.Rounded.Timer, c.info, { sheet = "focus" }, chevron = true)
                    Hairline()
                    ListRow("Expense categories", Labels.count(state.expenseCategories().size, "category", "categories"), Icons.Rounded.Category, onClick = { sheet = "expense" }, chevron = true)
                    Hairline()
                    ListRow("Task categories", Labels.count(state.taskCategories().size, "category", "categories"), Icons.Rounded.CheckCircle, c.success, { sheet = "task" }, chevron = true)
                    Hairline()
                    ListRow("Reminders", if (prefs.notificationsEnabled) "On" else "Off", Icons.Rounded.Notifications, c.warning, { actions.go(Routes.Notifications) }, chevron = true)
                    Hairline()
                    ListRow("Places", "Home, office, and gym stay on this phone", Icons.Rounded.LocationOn, c.info, { actions.go(Routes.Places) }, chevron = true)
                    Hairline()
                    ListRow("Widgets & shortcuts", "Home screen widgets and the JARVIS tile", Icons.Rounded.Widgets, c.info, { actions.go(Routes.Phone) }, chevron = true)
                    Hairline()
                    ListRow("Digital Assistant", "Make AMAX the phone's default assistant", Icons.Rounded.AutoAwesome, c.info, { actions.go(Routes.Assistant) }, chevron = true)
                }
            }
        }
        item {
            Section("Your data") {
                ListCard {
                    ListRow("Backup & import", "Save a copy or bring in V2 data", Icons.Rounded.Backup, c.success, { actions.go(Routes.Backups) }, chevron = true)
                    Hairline()
                    ListRow("Cloud", "Owner sign-in and record sync", Icons.Rounded.Cloud, c.info, { actions.go(Routes.Cloud) }, chevron = true)
                    Hairline()
                    ListRow("Erase all data", "Remove everything in this app", Icons.Rounded.DeleteForever, c.danger, { wipe = true })
                }
            }
        }
        item {
            Section("About") {
                ListCard {
                    ListRow("Unavailable in V3", "Place alerts and other V2 features", Icons.Rounded.Block, c.textMuted, { actions.go(Routes.Unavailable) }, chevron = true)
                    Hairline()
                    ListRow("AMAX", "Version ${life.os.mobile.BuildConfig.VERSION_NAME} (${life.os.mobile.BuildConfig.VERSION_CODE})", Icons.Rounded.Info, c.textMuted)
                    if (life.os.mobile.BuildConfig.DEBUG || life.os.mobile.BuildConfig.BUILD_TYPE == "profileable") {
                        Hairline()
                        val context = LocalContext.current
                        ListRow("Typing check", "Measure keyboard response on a screen with no database", Icons.Rounded.Speed, c.info, {
                            context.startActivity(android.content.Intent(context, life.os.mobile.diagnostics.TypingDiagnosticActivity::class.java))
                        }, chevron = true)
                    }
                }
            }
        }
    }
    when (sheet) {
        "profile" -> {
            var name by rememberText(prefs.profileName)
            var currency by rememberText(prefs.currency)
            var zone by rememberText(prefs.timezone)
            val device = java.time.ZoneId.systemDefault().id
            FormSheet("Profile", close, validate = {
                requireAll(name.isNotBlank() to "Enter your name.", runCatching { java.time.ZoneId.of(zone.trim()) }.isSuccess to "Enter a time zone like Asia/Kolkata.")
            }, onSave = { vm.updatePrefs { it.copy(profileName = name.trim(), currency = currency, timezone = zone.trim()) } }) {
                ChromiumTextField(name, { name = it }, "Name")
                Choices("Currency", withCurrent(listOf("INR", "USD", "EUR", "GBP"), prefs.currency), currency, { it }) { currency = it }
                if (currency != prefs.currency) Banner("Existing amounts keep their numbers. They aren't converted.", "warn")
                ChromiumTextField(zone, { zone = it }, "Time zone", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                if (zone != device) LinkButton("Use this phone's time zone ($device)", { zone = device })
            }
        }
        "focus" -> {
            var minutes by rememberText(prefs.dailyStudyTargetMinutes.toString())
            FormSheet("Daily focus target", close, validate = { requireAll(((minutes.toIntOrNull() ?: -1) in 0..960) to "Enter between 0 and 960 minutes.") },
                onSave = { vm.updatePrefs { it.copy(dailyStudyTargetMinutes = minutes.toInt()) } }) {
                NumberField(minutes, { minutes = it }, "Minutes per day", supporting = "Enter 0 to turn the target off.")
                Choices(null, listOf("30", "60", "90", "120", "180"), minutes, { Labels.duration(it.toInt()) }) { minutes = it }
            }
        }
        "expense" -> CategorySheet("Expense categories", state.expenseCategories(), close) { l -> vm.updatePrefs { it.copy(customExpenseCategoriesJson = JsonLists.encode(l)) } }
        "task" -> CategorySheet("Task categories", state.taskCategories(), close) { l -> vm.updatePrefs { it.copy(customTaskCategoriesJson = JsonLists.encode(l)) } }
    }
    if (wipe) ConfirmDialog("Erase all data?", "Every record in AMAX on this phone will be permanently deleted. Export a backup first if you might need it. The V2 app isn't affected.", "Erase everything", onDismiss = { wipe = false }) { vm.wipeData() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategorySheet(title: String, initial: List<String>, onClose: () -> Unit, onSave: (List<String>) -> Unit) {
    var json by rememberText(JsonLists.encode(initial))
    var draft by rememberText("")
    val list = JsonLists.strings(json)
    fun withDraft() = if (draft.isBlank() || list.any { it.equals(draft.trim(), true) }) list else list + draft.trim()
    FormSheet(title, onClose, validate = { requireAll(withDraft().isNotEmpty() to "Keep at least one category.") }, onSave = { onSave(withDraft()) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChromiumTextField(draft, { draft = it }, "New category", Modifier.weight(1f))
            IconAction(Icons.Rounded.AddCircle, "Add category", { json = JsonLists.encode(withDraft()); draft = "" }, LocalChromium.current.accent)
        }
        Caption("Tap a category to remove it. Existing records keep their category.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            list.forEach { cat -> ChromiumChip(cat, false, { json = JsonLists.encode(list - cat) }, icon = Icons.Rounded.Close) }
        }
    }
}

private fun tableLabel(key: String) = when (key) {
    "loanPayments" -> "EMI payments"
    "savingsContributions" -> "Savings deposits"
    "codingItems" -> "Coding items"
    "learningNodes" -> "Topics"
    "studySessions" -> "Focus sessions"
    "workDays" -> "Attendance"
    "workSettings" -> "Pay settings"
    "habitLogs" -> "Habit check-ins"
    else -> Labels.of(key.replace(Regex("([a-z])([A-Z])"), "$1 $2").lowercase())
}

@Composable
private fun CountList(counts: Map<String, Int>) {
    val shown = counts.filter { it.value > 0 && it.key != "preferences" }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (shown.isEmpty()) Caption("No records in this backup.")
        shown.forEach { (k, v) -> KeyValue(tableLabel(k), if (k == "workSettings") "Included" else v.toString()) }
    }
}

@Composable
fun BackupsScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    val outcome by vm.backup.collectAsState()
    var pending by remember { mutableStateOf<Pair<String, MigrationAuditReport>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var pasting by rememberSaveable { mutableStateOf(false) }
    fun review(raw: String) {
        problem = null
        vm.clearBackupOutcome()
        runCatching { MigrationAudit.inspect(raw) }
            .onSuccess { pending = raw to it }
            .onFailure { problem = "That doesn't look like an AMAX or V2 backup file." }
    }
    val pick = rememberTextPicker { review(it) }
    val export = rememberTextSaver("application/json") { vm.exportBackup() }

    ScreenList(24.dp) {
        problem?.let { item { Banner(it, "bad", Icons.Rounded.Error) } }
        outcome?.let { o ->
            item {
                when {
                    o.running -> Banner("Importing your backup…", "info", Icons.Rounded.HourglassTop)
                    o.error != null -> Banner("Import failed and nothing was changed. ${o.error}", "bad", Icons.Rounded.Error)
                    else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Banner("Backup imported." + if (o.rejected > 0) " ${Labels.count(o.rejected, "record")} couldn't be read and ${if (o.rejected == 1) "was" else "were"} skipped." else "", if (o.rejected > 0) "warn" else "ok", Icons.Rounded.CheckCircle)
                        ChromiumCard { CountList(o.imported) }
                    }
                }
            }
        }
        item {
            ChromiumCard {
                CardHeader("Save a backup", "Export everything to one JSON file.", Icons.Rounded.SaveAlt, c.success)
                PrimaryButton("Export backup") { export("amax-backup-${state.today}.json") }
            }
        }
        item {
            ChromiumCard {
                CardHeader("Import a backup", "Works with backups from AMAX and the V2 app.", Icons.Rounded.UploadFile)
                Body("In V2, open Data and Backups and export a full backup. Then choose that file here. You'll see what's inside before anything changes.")
                ChromiumButton("Choose backup file", pick, Modifier.fillMaxWidth(), enabled = outcome?.running != true, filled = false)
                LinkButton("Paste backup text", { pasting = true })
            }
        }
        item {
            Section("On this phone") {
                ChromiumCard {
                    listOf("Accounts" to state.allAccounts.size, "Transactions" to state.transactions.size, "Loans" to state.loans.size,
                        "Savings goals" to state.savings.size, "Tasks" to state.tasks.size, "Habits" to state.allHabits.size,
                        "Journal entries" to state.journal.size, "Goals" to state.goals.size).forEach { (k, v) -> KeyValue(k, v.toString()) }
                }
            }
        }
    }
    if (pasting) {
        var text by remember { mutableStateOf("") }
        FormSheet("Paste backup", { pasting = false }, "Review", { requireAll(text.isNotBlank() to "Paste the backup text first.") }, { review(text.trim()) }) {
            ChromiumTextField(text, { text = it }, "Backup JSON", singleLine = false, minLines = 4, modifier = Modifier.heightIn(max = 240.dp))
        }
    }
    pending?.let { (raw, audit) ->
        FormSheet("Import this backup?", { pending = null }, "Import now", { null }, { vm.importBackup(raw) }) {
            Body("Records already imported from this backup will be replaced with the backup's version. Records you added separately in V3 are kept.")
            if ((audit.sourceCounts["preferences"] ?: 0) > 0) Banner("Your profile, theme, and categories will also be replaced.", "warn")
            CountList(audit.sourceCounts)
            val issues = audit.missingIds.size + audit.duplicateIds.size
            if (issues > 0) Banner("${Labels.count(issues, "record")} in this file ${if (issues == 1) "has" else "have"} a missing or repeated ID.", "warn")
            if (audit.unsupportedKeys.isNotEmpty()) Caption("Not imported: ${audit.unsupportedKeys.joinToString { tableLabel(it) }}")
        }
    }
}
