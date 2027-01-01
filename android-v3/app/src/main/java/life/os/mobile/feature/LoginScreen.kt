package life.os.mobile.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.core.designsystem.Banner
import life.os.mobile.core.designsystem.Body
import life.os.mobile.core.designsystem.ChromiumButton
import life.os.mobile.core.designsystem.ChromiumTextField
import life.os.mobile.core.designsystem.IconBadge
import life.os.mobile.core.designsystem.LocalChromium
import life.os.mobile.core.designsystem.PrimaryButton

@Composable
fun LoginScreen(vm: LifeOsViewModel) {
    val colors = LocalChromium.current
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var resetToken by rememberSaveable { mutableStateOf("") }
    var newPassword by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf("login") }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().background(colors.canvas).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        IconBadge(Icons.Rounded.Lock, size = 64.dp)
        Text("Sign in to AMAX", style = MaterialTheme.typography.headlineLarge, color = colors.textPrimary)
        Body("Use the owner email and password. AMAX restores a saved session automatically.")
        if (mode == "login") {
            ChromiumTextField(email, { email = it }, "Owner email")
            ChromiumTextField(password, { password = it }, "Owner password", password = !showPassword)
            ChromiumButton(if (showPassword) "Hide password" else "Show password", { showPassword = !showPassword }, filled = false)
            PrimaryButton(if (busy) "Signing in…" else "Sign in", enabled = !busy) {
                busy = true
                vm.signInCloud(email, password) {
                    message = it
                    busy = false
                    password = ""
                }
            }
            ChromiumButton("Forgot password", { mode = "forgot"; message = null }, filled = false)
            ChromiumButton("I have a reset token", { mode = "reset"; message = null }, filled = false)
        } else if (mode == "forgot") {
            ChromiumTextField(email, { email = it }, "Owner email")
            PrimaryButton(if (busy) "Sending…" else "Send reset email", enabled = !busy) {
                busy = true
                vm.requestPasswordReset(email) {
                    message = it
                    busy = false
                }
            }
            ChromiumButton("Back to sign in", { mode = "login"; message = null }, filled = false)
        } else {
            ChromiumTextField(resetToken, { resetToken = it }, "Reset token")
            ChromiumTextField(newPassword, { newPassword = it }, "New password", password = !showPassword)
            ChromiumButton(if (showPassword) "Hide password" else "Show password", { showPassword = !showPassword }, filled = false)
            PrimaryButton(if (busy) "Updating…" else "Reset password", enabled = !busy) {
                busy = true
                vm.resetPassword(resetToken, newPassword) {
                    message = it
                    busy = false
                }
            }
            ChromiumButton("Back to sign in", { mode = "login"; message = null }, filled = false)
        }
        message?.let { Banner(it, if (it.startsWith("Signed in") || it.startsWith("If that") || it.startsWith("Password updated")) "info" else "warn") }
    }
}
