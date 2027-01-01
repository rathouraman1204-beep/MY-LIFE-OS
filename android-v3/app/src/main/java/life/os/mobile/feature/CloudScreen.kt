package life.os.mobile.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.core.designsystem.Banner
import life.os.mobile.core.designsystem.Body
import life.os.mobile.core.designsystem.Caption
import life.os.mobile.core.designsystem.ChromiumButton
import life.os.mobile.core.designsystem.ChromiumCard
import life.os.mobile.core.designsystem.ChromiumTextField
import life.os.mobile.core.designsystem.PrimaryButton
import life.os.mobile.core.designsystem.ScreenList

@Composable
fun CloudScreen(vm: LifeOsViewModel) {
    var tick by remember { mutableIntStateOf(0) }
    val status = remember(tick) { vm.cloudStatus() }
    var url by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    ScreenList(24.dp) {
        item {
            Banner("Cloud sync is not running. Records stay on this phone until a verified sync is built and tested.", "warn", Icons.Rounded.CloudOff)
        }
        item {
            Section("Status") {
                ChromiumCard {
                    Body(status.detail)
                    Caption(if (status.signedIn) "Signed in as ${status.email ?: "owner"}." else "Owner sign-in is only for a later sync. It does not upload anything now.")
                }
            }
        }
        item {
            Section("How cloud can be added") {
                ChromiumCard {
                    Body("1. Use the same Supabase project as the current LIFE OS app.")
                    Body("2. Save the project URL and publishable key on this phone. Do not put them in git.")
                    Body("3. Sign in with the owner email and password.")
                    Body("4. After that, a sync can send the local outbox to life_os_records and pull newer records back.")
                    Body("5. Finance records need a conflict rule before sync is turned on. Last write wins is not safe enough for money.")
                    Caption("This build can save the cloud details and sign in. It does not upload or download records.")
                }
            }
        }
        item {
            Section("Cloud details") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChromiumTextField(url, { url = it }, "Cloud URL", supporting = "https://your-project.supabase.co")
                    ChromiumTextField(key, { key = it }, "Publishable key", password = true)
                    PrimaryButton("Save cloud details") {
                        message = vm.saveCloudConfig(url, key)
                        tick++
                    }
                }
            }
        }
        item {
            Section("Owner sign-in") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChromiumTextField(email, { email = it }, "Owner email")
                    ChromiumTextField(password, { password = it }, "Owner password", password = true)
                    PrimaryButton(if (busy) "Signing in…" else "Sign in", enabled = !busy) {
                        busy = true
                        vm.signInCloud(email, password) {
                            message = it
                            busy = false
                            password = ""
                            tick++
                        }
                    }
                    if (status.signedIn) ChromiumButton("Sign out", { vm.signOutCloud(); tick++ }, Modifier, filled = false)
                }
            }
        }
        message?.let { item { Banner(it, "info") } }
    }
}
