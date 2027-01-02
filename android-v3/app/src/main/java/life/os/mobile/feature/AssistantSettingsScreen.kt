package life.os.mobile.feature

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import life.os.mobile.app.LifeOsUiState
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.assist.AssistantIntegration
import life.os.mobile.core.designsystem.Banner
import life.os.mobile.core.designsystem.Body
import life.os.mobile.core.designsystem.Caption
import life.os.mobile.core.designsystem.ChromiumStatusIndicator
import life.os.mobile.core.designsystem.Hairline
import life.os.mobile.core.designsystem.ListCard
import life.os.mobile.core.designsystem.ListRow
import life.os.mobile.core.designsystem.PrimaryButton
import life.os.mobile.core.designsystem.ScreenList
import life.os.mobile.core.designsystem.SwitchRow

@Composable
fun AssistantSettingsScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val context = LocalContext.current
    val actions = LocalActions.current
    var status by remember { mutableStateOf(AssistantIntegration.status(context)) }
    var checks by remember { mutableStateOf(AssistantIntegration.verify(context)) }
    val lifecycle = LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = AssistantIntegration.status(context)
                checks = AssistantIntegration.verify(context)
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        status = AssistantIntegration.status(context)
        checks = AssistantIntegration.verify(context)
    }

    ScreenList(24.dp) {
        item {
            Banner(
                if (status.amaxIsDefault) "AMAX is the default digital assistant on this phone."
                else "Current default assistant: ${status.currentLabel}.",
                if (status.amaxIsDefault) "success" else "info",
                Icons.Rounded.AutoAwesome,
            )
        }
        item {
            Section("Default assistant") {
                ListCard {
                    ListRow("Current default", status.currentLabel, Icons.Rounded.AutoAwesome)
                    Hairline()
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryButton(if (status.amaxIsDefault) "AMAX is selected" else "Set AMAX as default assistant") {
                            val request = AssistantIntegration.requestRoleIntent(context)
                            when {
                                status.amaxIsDefault -> actions.notify("AMAX is already the default assistant.")
                                request != null -> roleLauncher.launch(request)
                                else -> context.startActivity(AssistantIntegration.systemSettingsIntent(context))
                            }
                        }
                        PrimaryButton("Open Android assistant settings") {
                            context.startActivity(AssistantIntegration.systemSettingsIntent(context))
                        }
                        PrimaryButton("Verify integration") {
                            checks = AssistantIntegration.verify(context)
                            status = AssistantIntegration.status(context)
                            val failed = checks.count { !it.ok }
                            actions.notify(if (failed == 0) "AMAX assistant components are registered." else "$failed assistant checks failed.")
                        }
                    }
                }
            }
        }
        item {
            Section("Activation") {
                ListCard {
                    AssistantIntegration.activationMethods(context).forEachIndexed { index, method ->
                        if (index > 0) Hairline()
                        ListRow(method, null, Icons.Rounded.Settings)
                    }
                }
            }
        }
        item {
            Section("Assistant preferences") {
                ListCard {
                    SwitchRow(
                        "Preview replies",
                        "Show sample replies that are clearly labeled. They aren't AI output.",
                        state.device.jarvisPreview,
                    ) { vm.setJarvisPreview(it) }
                }
            }
        }
        item {
            Section("Permissions and troubleshooting") {
                ListCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Body("AMAX must be signed in before JARVIS opens. Assistant messages stay on this phone.")
                        Body("The assistant shortcut does not turn on Accessibility, notification access, or usage access.")
                        Body("JARVIS voice input uses the phone's speech screen. This assistant registration does not record audio in the background.")
                        Caption("Android ${Build.VERSION.RELEASE}. If AMAX is missing from the assistant list, open Android assistant settings and look for AMAX.")
                    }
                }
            }
        }
        item {
            Section("Integration checks") {
                ListCard {
                    checks.forEachIndexed { index, check ->
                        if (index > 0) Hairline()
                        ListRow(
                            check.label,
                            check.detail,
                            Icons.Rounded.CheckCircle,
                            trailing = { ChromiumStatusIndicator(if (check.ok) "Ready" else "Missing", if (check.ok) "success" else "warn") },
                        )
                    }
                }
            }
        }
    }
}
