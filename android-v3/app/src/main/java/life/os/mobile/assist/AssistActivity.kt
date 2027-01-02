package life.os.mobile.assist

import android.app.KeyguardManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.core.designsystem.AmaxMotion
import life.os.mobile.core.designsystem.ChromiumLoadingState
import life.os.mobile.core.designsystem.ChromiumMotion
import life.os.mobile.core.designsystem.ChromiumTheme
import life.os.mobile.core.designsystem.LocalChromiumMotion
import life.os.mobile.feature.AppActions
import life.os.mobile.feature.JarvisScreen
import life.os.mobile.feature.LocalActions
import life.os.mobile.feature.LoginScreen
import life.os.mobile.feature.OnboardingScreen
import kotlin.math.roundToInt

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
    val reduced = state.device.reducedMotion || prefs?.reducedMotion == true
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val screen = LocalConfiguration.current.screenHeightDp.dp
    val liftPx = WindowInsets.ime.union(WindowInsets.navigationBars).getBottom(density)
    val lift = with(density) { liftPx.toDp() }
    val available = (screen - lift).coerceAtLeast(220.dp)
    val desired = screen * if (expanded) 0.92f else 0.36f
    val target = minOf(desired, available - 8.dp)
    val height by animateDpAsState(target, AmaxMotion.settle(reduced), label = "sheet")
    val travel = remember { Animatable(1f) }
    var drag by remember { mutableFloatStateOf(0f) }
    val dragSettle = remember { Animatable(0f) }
    var settling by remember { mutableStateOf(false) }
    val dragShown = if (settling) dragSettle.value else drag
    LaunchedEffect(reduced) {
        if (reduced) travel.snapTo(0f) else travel.animateTo(0f, AmaxMotion.settle(false))
    }
    fun dismiss() {
        scope.launch {
            if (!reduced) travel.animateTo(1f, AmaxMotion.settle(false))
            onClose()
        }
    }
    ChromiumTheme("dark") {
        CompositionLocalProvider(LocalChromiumMotion provides ChromiumMotion(reduced, 0)) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier.fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.38f * (1f - travel.value).coerceIn(0f, 1f)))
                        .clickable(onClick = { dismiss() }),
                )
                when {
                    !state.ready || prefs == null -> ChromiumLoadingState()
                    !auth.signedIn -> LoginScreen(viewModel)
                    !prefs.onboardingCompleted -> OnboardingScreen(onboardingTheme, { onboardingTheme = it }, viewModel::completeOnboarding)
                    else -> {
                        val actions = remember(onClose) {
                            AppActions(go = { onClose() }, add = {}, openPlanner = { onClose() }, openTransactions = { onClose() }, notify = { viewModel.notify(it) })
                        }
                        val sheetPx = with(density) { height.toPx() }
                        CompositionLocalProvider(LocalActions provides actions) {
                            Column(
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                                    .fillMaxWidth()
                                    .height(height)
                                    .offset { IntOffset(0, ((travel.value * sheetPx) + dragShown).roundToInt()) }
                                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                                    .background(Color(0xE612141A))
                                    .clickable(enabled = false) {},
                            ) {
                                Box(
                                    Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp).draggable(
                                        orientation = Orientation.Vertical,
                                        state = rememberDraggableState { delta ->
                                            settling = false
                                            val next = drag + delta
                                            drag = if (expanded) next.coerceAtLeast(-72f) else next.coerceAtLeast(0f)
                                        },
                                        onDragStopped = { velocity ->
                                            when {
                                                drag > 120f || velocity > 900f -> dismiss()
                                                else -> {
                                                    if (drag < -48f || velocity < -700f) expanded = true
                                                    scope.launch {
                                                        dragSettle.snapTo(drag)
                                                        settling = true
                                                        dragSettle.animateTo(0f, AmaxMotion.settle(reduced))
                                                        drag = 0f
                                                        settling = false
                                                    }
                                                }
                                            }
                                        },
                                    ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(Modifier.width(42.dp).height(4.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF8E95A3)))
                                }
                                Text(
                                    if (expanded) "Collapse" else "Expand",
                                    color = Color(0xFFB7BDC8),
                                    modifier = Modifier.align(Alignment.End).clickable { expanded = !expanded }.padding(horizontal = 16.dp, vertical = 4.dp),
                                )
                                JarvisScreen(state, viewModel, compact = !expanded, handleIme = false, onNeedRoom = { expanded = true })
                            }
                        }
                    }
                }
            }
        }
    }
}
