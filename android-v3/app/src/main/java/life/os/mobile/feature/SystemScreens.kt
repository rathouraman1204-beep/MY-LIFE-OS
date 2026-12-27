package life.os.mobile.feature

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import life.os.mobile.app.LifeOsUiState
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.core.designsystem.ChromiumButton
import life.os.mobile.core.designsystem.ChromiumCard
import life.os.mobile.core.designsystem.ChromiumDialog
import life.os.mobile.core.designsystem.ChromiumStatusIndicator
import life.os.mobile.core.designsystem.ChromiumTextField
import life.os.mobile.core.designsystem.LifeOsThemes
import life.os.mobile.core.designsystem.LocalChromium

@Composable
fun SyncScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    var url by remember { mutableStateOf("") }
    var anon by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val status = viewModel.cloudStatus()
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        life.os.mobile.core.designsystem.ChromiumPageHeader("Cloud sync", "Unavailable in this build. Local records stay on this phone.")
        ChromiumCard {
            Text("Cloud sync", color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
            ChromiumStatusIndicator("Unavailable", "warn")
            Text("Two-way sync is not running. The background worker only checks the local queue and does not upload.", color = LocalChromium.current.textSecondary)
            Text(status.detail, color = LocalChromium.current.textSecondary)
            status.email?.let { Text("Last local sign-in label: $it", color = LocalChromium.current.accent) }
            Text("${state.outboxCount} local changes stay on this phone. Nothing is uploaded from this build.", color = LocalChromium.current.accent)
        }
        ChromiumTextField(url, { url = it }, "Supabase URL")
        ChromiumTextField(anon, { anon = it }, "Publishable key")
        ChromiumButton("Save cloud configuration", { viewModel.saveCloudConfig(url, anon); anon = "" }, Modifier.fillMaxWidth())
        ChromiumTextField(email, { email = it }, "Owner email")
        ChromiumTextField(password, { password = it }, "Owner password", password = true)
        ChromiumButton("Try sign-in", { viewModel.signInOwner(email, password); password = "" }, Modifier.fillMaxWidth(), filled = false)
        Text("Sign-in is unverified and does not start upload or download.", color = LocalChromium.current.textMuted, fontSize = 12.sp)
        ChromiumButton("Sign out", { viewModel.signOutOwner() }, Modifier.fillMaxWidth(), filled = false)
        Text("The publishable key and session are stored in the Android Keystore on this phone. They are not written into Git.", color = LocalChromium.current.textMuted, fontSize = 12.sp)
    }
}

@Composable
fun HonestServiceScreen(title: String, detail: String) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        life.os.mobile.core.designsystem.ChromiumPageHeader(title, "Status of the earlier Android service.")
        ChromiumCard {
            Text(title, color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
            ChromiumStatusIndicator("Not restored in this V3 package", "warn")
            Text(detail, color = LocalChromium.current.textSecondary)
            Text("The current LIFE OS app can keep running these services until a device-tested native port is approved.", color = LocalChromium.current.textMuted, fontSize = 12.sp)
        }
    }
}

@Composable
fun NotificationsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ChromiumCard {
            Text("Notifications", color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
            Text("When this is on, LIFE OS V3 reminds you about today’s open tasks, EMI due dates, salary day, and savings deadlines.", color = LocalChromium.current.textSecondary)
            Text("If Android denies notification permission, open system app settings for LIFE OS V3 and allow notifications. The switch alone cannot deliver a notification.", color = LocalChromium.current.textMuted, fontSize = 12.sp)
            ChromiumButton(
                if (state.prefs?.notificationsEnabled == true) "Notifications on" else "Notifications off",
                {
                    val turningOn = state.prefs?.notificationsEnabled != true
                    if (turningOn && android.os.Build.VERSION.SDK_INT >= 33) {
                        permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                    viewModel.setNotifications(turningOn)
                },
                Modifier.fillMaxWidth(),
            )
        }
        val rule = life.os.mobile.core.common.WorkPay.parse(state.workSettings?.payRuleJson)
        val reminders = life.os.mobile.core.common.ReminderDigest.forDate(
            state.today, state.tasks, state.loans, state.savings, state.transactions, rule?.paymentDay, rule?.rateMinor,
        )
        ChromiumCard {
            Text("Today", color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
            if (reminders.isEmpty()) Text("Nothing is due today.", color = LocalChromium.current.textMuted)
            reminders.forEach { reminder ->
                Text("${reminder.title} · ${reminder.detail}", color = LocalChromium.current.textSecondary)
            }
        }
    }
}

@Composable
fun BackupsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    SettingsBackupBlock(state, viewModel)
}

@Composable
fun SettingsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(state.prefs?.profileName.orEmpty()) }
    var tagline by remember { mutableStateOf(state.prefs?.tagline.orEmpty()) }
    var studyTarget by remember { mutableStateOf((state.prefs?.dailyStudyTargetMinutes ?: 120).toString()) }
    var currency by remember { mutableStateOf(state.prefs?.currency ?: "INR") }
    var timezone by remember { mutableStateOf(state.prefs?.timezone ?: "Asia/Kolkata") }
    var confirmWipe by remember { mutableStateOf(false) }
    var expenseCats by remember { mutableStateOf(state.prefs?.customExpenseCategoriesJson?.removePrefix("[")?.removeSuffix("]")?.replace("\"", "").orEmpty()) }
    var taskCats by remember { mutableStateOf(state.prefs?.customTaskCategoriesJson?.removePrefix("[")?.removeSuffix("]")?.replace("\"", "").orEmpty()) }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        life.os.mobile.core.designsystem.ChromiumPageHeader("Settings", "Profile, appearance, categories, and backups.")
        Text("Profile", color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
        ChromiumTextField(name, { name = it }, "Name")
        ChromiumTextField(tagline, { tagline = it }, "Tagline")
        ChromiumTextField(currency, { currency = it }, "Currency")
        ChromiumTextField(timezone, { timezone = it }, "Timezone")
        ChromiumTextField(studyTarget, { studyTarget = it }, "Daily study target minutes")
        ChromiumButton("Save profile", { viewModel.updateProfile(name, currency, timezone, studyTarget, tagline) }, Modifier.fillMaxWidth())
        Text("Appearance", color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("dark" to "Dark", "light" to "Light").forEach { (id, label) ->
                ChromiumButton(label, { viewModel.setAppearance(theme = id) }, Modifier.weight(1f), filled = (state.prefs?.theme == "light") == (id == "light"))
            }
        }
        ChromiumButton(if (state.device.reducedMotion) "Reduced motion on" else "Reduced motion off", { viewModel.setReducedMotion(!state.device.reducedMotion) }, Modifier.fillMaxWidth(), filled = false)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Glass off", 1 to "Glass low", 2 to "Glass full").forEach { (level, label) ->
                ChromiumButton(label, { viewModel.setGlassLevel(level) }, Modifier.weight(1f), filled = state.device.glassLevel == level)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChromiumButton("Smaller text", { viewModel.setTextScale(state.device.textScale - 0.1f) }, Modifier.weight(1f), filled = false)
            ChromiumButton("Larger text", { viewModel.setTextScale(state.device.textScale + 0.1f) }, Modifier.weight(1f), filled = false)
        }
        Text("Categories", color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
        ChromiumTextField(expenseCats, { expenseCats = it }, "Expense categories, comma separated")
        ChromiumTextField(taskCats, { taskCats = it }, "Task categories, comma separated")
        ChromiumButton("Save categories", { viewModel.updateCategories(expenseCats, taskCats) }, Modifier.fillMaxWidth(), filled = false)
        SettingsBackupBlock(state, viewModel)
        ChromiumButton("Wipe local V3 data", { confirmWipe = true }, Modifier.fillMaxWidth(), filled = false)
        Text("Package ${context.packageName} is a side-by-side V3 development build. The current LIFE OS app is unchanged.", color = LocalChromium.current.textMuted, fontSize = 12.sp)
    }
    if (confirmWipe) {
        ChromiumDialog("Wipe local V3 data?", onDismiss = { confirmWipe = false }) {
            Text("This clears the V3 Room database on this phone. It does not touch the current LIFE OS app.", color = LocalChromium.current.textSecondary)
            ChromiumButton("Wipe V3 data", { viewModel.wipeData(); confirmWipe = false }, Modifier.fillMaxWidth())
            ChromiumButton("Cancel", { confirmWipe = false }, Modifier.fillMaxWidth(), filled = false)
        }
    }
}

@Composable
private fun SettingsBackupBlock(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var backup by remember { mutableStateOf("") }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (raw.isNotBlank()) viewModel.importBackup(raw)
    }
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val json = viewModel.exportBackup()
            context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
        }
    }
    ChromiumCard {
        Text("Bring data from the current LIFE OS app", color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
        Text("V3 cannot open the current app’s private Dexie databases life_os_db or life_os_db_v2 while it installs beside that app. Export a JSON backup from the current LIFE OS app, then import it here. The active timer and unsynced outbox are not in that backup.", color = LocalChromium.current.textSecondary)
        Text("Accounts ${state.accounts.size} · Transactions ${state.transactions.size} · Loans ${state.loans.size} · Savings ${state.savings.size} · Tasks ${state.tasks.size} · Habits ${state.allHabits.size} · Journal ${state.journal.size}", color = LocalChromium.current.accent, fontSize = 13.sp)
    }
    ChromiumButton("Import backup file", { importPicker.launch("application/json") }, Modifier.fillMaxWidth())
    ChromiumTextField(backup, { backup = it }, "Or paste backup JSON", singleLine = false)
    ChromiumButton("Import pasted backup", { viewModel.importBackup(backup) }, Modifier.fillMaxWidth(), filled = false)
    ChromiumButton("Export V3 backup", { exportPicker.launch("life-os-v3-backup.json") }, Modifier.fillMaxWidth(), filled = false)
    state.importMessage?.let { Text(it, color = LocalChromium.current.accent) }
}
