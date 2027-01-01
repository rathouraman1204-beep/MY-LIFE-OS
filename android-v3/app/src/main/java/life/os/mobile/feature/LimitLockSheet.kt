package life.os.mobile.feature

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import life.os.mobile.core.designsystem.AppSheet
import life.os.mobile.core.designsystem.Body
import life.os.mobile.core.designsystem.ChromiumTextField
import life.os.mobile.core.designsystem.FormError
import life.os.mobile.core.designsystem.PrimaryButton
import life.os.mobile.protection.LimitLock

@Composable
fun LimitLockSheet(title: String, onClose: () -> Unit, onUnlocked: () -> Unit) {
    val context = LocalContext.current
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val creating = !LimitLock.isSet(context)
    AppSheet(title, onClose, footer = {
        PrimaryButton(if (creating) "Save password" else "Unlock", password.isNotBlank()) {
            if (creating) {
                when {
                    password != confirm -> error = "The passwords do not match."
                    else -> {
                        error = LimitLock.set(context, password)
                        if (error == null) onUnlocked()
                    }
                }
            } else if (LimitLock.check(context, password)) onUnlocked()
            else error = "That password is wrong."
        }
    }) {
        Body(if (creating) "Set a password first. Removing a search term or an app limit will need this password."
        else "Enter the password to remove this limit.")
        ChromiumTextField(password, { password = it; error = null }, "Password", password = true)
        if (creating) ChromiumTextField(confirm, { confirm = it; error = null }, "Confirm password", password = true)
        FormError(error)
    }
}
