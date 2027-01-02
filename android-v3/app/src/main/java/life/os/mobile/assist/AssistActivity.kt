package life.os.mobile.assist

import android.app.KeyguardManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import dagger.hilt.android.AndroidEntryPoint
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.core.designsystem.ChromiumLoadingState
import life.os.mobile.core.designsystem.ChromiumMotion
import life.os.mobile.core.designsystem.ChromiumTheme
import life.os.mobile.core.designsystem.LocalChromiumMotion
import life.os.mobile.feature.AppActions
import life.os.mobile.feature.JarvisScreen
import life.os.mobile.feature.LocalActions
import life.os.mobile.feature.LoginScreen
import life.os.mobile.feature.OnboardingScreen

/** Translucent assistant window. The previous app stays visible behind the bottom sheet. */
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
    var expanded by rememberSaveable { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(0f) }
    val reduced = state.device.reducedMotion || prefs?.reducedMotion == true
    LaunchedEffect(Unit) { visible = true }
    ChromiumTheme("dark") {
        CompositionLocalProvider(LocalChromiumMotion provides ChromiumMotion(reduced, 0)) {
            Box(Modifier.fillMaxSize().background(Color.Transparent)) {
                Box(Modifier.fillMaxSize().clickable(onClick = onClose))
                when {
                    !state.ready || prefs == null -> ChromiumLoadingState()
                    !auth.signedIn -> LoginScreen(viewModel)
                    !prefs.onboardingCompleted -> OnboardingScreen(onboardingTheme, { onboardingTheme = it }, viewModel::completeOnboarding)
                    else -> {
                        val actions = remember(onClose) {
                            AppActions(go = { onClose() }, add = {}, openPlanner = { onClose() }, openTransactions = { onClose() }, notify = { viewModel.notify(it) })
                        }
                        val height = LocalConfiguration.current.screenHeightDp.dp * if (expanded) 0.92f else 0.36f
                        CompositionLocalProvider(LocalActions provides actions) {
                            AnimatedVisibility(
                                visible = visible,
                                modifier = Modifier.align(Alignment.BottomCenter),
                                enter = if (reduced) slideInVertically { 0 } else slideInVertically { it },
                                exit = slideOutVertically { it },
                            ) {
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(height)
                                        .navigationBarsPadding()
                                        .imePadding()
                                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                                        .background(Color(0xFF12141A))
                                        .clickable(enabled = false) {},
                                ) {
                                    Box(
                                        Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp).pointerInput(Unit) {
                                            detectVerticalDragGestures(
                                                onVerticalDrag = { _, amount -> drag += amount },
                                                onDragEnd = {
                                                    if (drag > 80f) onClose() else if (drag < -40f) expanded = true
                                                    drag = 0f
                                                },
                                            )
                                        },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(Modifier.width(42.dp).height(4.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF8E95A3)))
                                    }
                                    Text(
                                        if (expanded) "Collapse" else "Expand",
                                        color = Color(0xFFB7BDC8),
                                        modifier = Modifier.align(Alignment.End).clickable { expanded = !expanded }.padding(horizontal = 16.dp, vertical = 4.dp),
                                    )
                                    JarvisScreen(state, viewModel, compact = !expanded)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
