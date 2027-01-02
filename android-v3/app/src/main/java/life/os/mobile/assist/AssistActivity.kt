package life.os.mobile.assist

import android.app.KeyguardManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import dagger.hilt.android.AndroidEntryPoint
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.core.designsystem.ChromiumLoadingState
import life.os.mobile.core.designsystem.ChromiumTheme
import life.os.mobile.core.designsystem.IconAction
import life.os.mobile.core.designsystem.LocalChromium
import life.os.mobile.core.designsystem.LocalChromiumMotion
import life.os.mobile.core.designsystem.ChromiumMotion
import life.os.mobile.feature.AppActions
import life.os.mobile.feature.JarvisScreen
import life.os.mobile.feature.LocalActions
import life.os.mobile.feature.LoginScreen
import life.os.mobile.feature.OnboardingScreen

/** Opens JARVIS directly for the system assistant shortcut. Does not open the dashboard. */
@AndroidEntryPoint
class AssistActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (getSystemService(KeyguardManager::class.java)?.isDeviceLocked == true) {
            finish()
            return
        }
        enableEdgeToEdge()
        setContent { AssistRoot(onClose = { finish() }) }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }
}

@Composable
fun AssistRoot(viewModel: LifeOsViewModel = hiltViewModel(), onClose: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val auth by viewModel.auth.collectAsState()
    val prefs = state.prefs
    var onboardingTheme by rememberSaveable { mutableStateOf("system") }
    val theme = prefs?.theme ?: "system"
    ChromiumTheme(theme) {
        CompositionLocalProvider(
            LocalChromiumMotion provides ChromiumMotion(
                reducedMotion = state.device.reducedMotion || prefs?.reducedMotion == true,
                glassLevel = 0,
            ),
        ) {
            Box(Modifier.fillMaxSize().background(LocalChromium.current.canvas).safeDrawingPadding()) {
                when {
                    !state.ready || prefs == null -> ChromiumLoadingState()
                    !auth.signedIn -> LoginScreen(viewModel)
                    !prefs.onboardingCompleted -> OnboardingScreen(onboardingTheme, { onboardingTheme = it }, viewModel::completeOnboarding)
                    else -> {
                        val actions = remember(onClose) {
                            AppActions(
                                go = { onClose() },
                                add = {},
                                openPlanner = { onClose() },
                                openTransactions = { onClose() },
                                notify = { viewModel.notify(it) },
                            )
                        }
                        CompositionLocalProvider(LocalActions provides actions) {
                            Column(Modifier.fillMaxSize()) {
                                IconAction(Icons.Rounded.Close, "Close JARVIS", onClose)
                                JarvisScreen(state, viewModel)
                            }
                        }
                    }
                }
            }
        }
    }
}
