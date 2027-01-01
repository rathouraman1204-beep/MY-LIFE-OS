package life.os.mobile.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.core.cloud.CloudConfig
import life.os.mobile.core.designsystem.Banner
import life.os.mobile.core.designsystem.Body
import life.os.mobile.core.designsystem.Caption
import life.os.mobile.core.designsystem.ChromiumButton
import life.os.mobile.core.designsystem.ChromiumCard
import life.os.mobile.core.designsystem.ChromiumTextField
import life.os.mobile.core.designsystem.PrimaryButton
import life.os.mobile.core.designsystem.ScreenList
import java.text.DateFormat
import java.util.Date

@Composable
fun CloudScreen(vm: LifeOsViewModel) {
    val dashboard by vm.cloudDashboard.collectAsState()
    val auth by vm.auth.collectAsState()
    var newPassword by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showErrors by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.refreshCloudStatus() }

    ScreenList(24.dp) {
        item {
            Banner(
                if (auth.signedIn) "Signed in to ${CloudConfig.PROJECT_NAME}."
                else "Sign in from the AMAX start screen.",
                if (auth.signedIn) "info" else "warn",
                if (auth.signedIn) Icons.Rounded.Cloud else Icons.Rounded.CloudOff,
            )
        }
        item {
            Section("Account") {
                ChromiumCard {
                    Body(if (auth.signedIn) "Signed in as ${auth.email ?: "owner"}." else "Signed out.")
                    Caption("Session tokens stay in the Android Keystore.")
                }
            }
        }
        item {
            Section("Cloud status") {
                ChromiumCard {
                    Body(dashboard.detail)
                    Caption("Connection: ${if (dashboard.connected) "Online" else "Offline"}")
                    Caption("Authentication: ${if (dashboard.signedIn) "Signed in as ${dashboard.email ?: "owner"}" else "Signed out"}")
                    Caption("Cloud records: ${dashboard.cloudRecords}")
                    Caption("Local records: ${dashboard.localRecords}")
                    Caption("Pending synchronisation: ${dashboard.pending}")
                    Caption("Failed synchronisation: ${dashboard.failed}")
                    Caption("Last successful sync: ${stamp(dashboard.lastSuccessAt)}")
                    Caption("Last attempted sync: ${stamp(dashboard.lastAttemptAt)}")
                    Caption("Sync progress: ${dashboard.progress}")
                }
            }
        }
        if (auth.signedIn) {
            item {
                Section("Security") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ChromiumTextField(newPassword, { newPassword = it }, "New password", password = true)
                        PrimaryButton(if (busy) "Updating…" else "Change password", enabled = !busy) {
                            busy = true
                            vm.changePassword(newPassword) {
                                message = it
                                busy = false
                                newPassword = ""
                            }
                        }
                        ChromiumButton("Sign out", { vm.signOutCloud() }, Modifier, filled = false)
                    }
                }
            }
        }
        item {
            Section("Sync") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton(if (dashboard.running) "Syncing…" else "Sync now", enabled = !busy && !dashboard.running) {
                        busy = true
                        vm.syncCloudNow {
                            message = it
                            busy = false
                        }
                    }
                    ChromiumButton("Retry failed records", {
                        busy = true
                        vm.retryFailedSync {
                            message = it
                            busy = false
                        }
                    }, Modifier, filled = false)
                    ChromiumButton("Refresh cloud data", {
                        busy = true
                        vm.refreshCloudData {
                            message = it
                            busy = false
                        }
                    }, Modifier, filled = false)
                    ChromiumButton("Inspect sync errors", { showErrors = !showErrors }, Modifier, filled = false)
                }
            }
        }
        if (showErrors) {
            item {
                Section("Sync errors") {
                    ChromiumCard {
                        if (dashboard.errors.isEmpty() && dashboard.conflicts.isEmpty()) {
                            Body("No sync errors are stored.")
                        } else {
                            dashboard.errors.forEach { Body(it) }
                            dashboard.conflicts.forEach { Caption(it) }
                        }
                    }
                }
            }
        }
        message?.let { item { Banner(it, "info") } }
    }
}

private fun stamp(value: Long): String =
    if (value <= 0L) "Never" else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(value))
