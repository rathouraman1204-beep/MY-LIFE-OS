package life.os.mobile.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import dev.chrisbanes.haze.HazeState
import life.os.mobile.core.designsystem.ChromiumErrorState
import life.os.mobile.core.designsystem.ChromiumLoadingState
import life.os.mobile.core.designsystem.ChromiumMotion
import life.os.mobile.core.designsystem.ChromiumTheme
import life.os.mobile.core.designsystem.LocalChromiumMotion
import life.os.mobile.core.designsystem.LocalHazeState
import life.os.mobile.feature.AppShell
import life.os.mobile.feature.OnboardingScreen

@Composable
fun LifeOsRoot(viewModel: LifeOsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    val prefs = state.prefs
    val haze = remember { HazeState() }
    val density = LocalDensity.current
    val scale = state.device.textScale
    ChromiumTheme(theme = if (prefs?.theme == "light") "light" else "dark", visualStyle = "classic") {
        CompositionLocalProvider(
            LocalHazeState provides haze,
            LocalChromiumMotion provides ChromiumMotion(
                reducedMotion = state.device.reducedMotion || prefs?.reducedMotion == true,
                glassLevel = state.device.glassLevel,
                textScale = scale,
            ),
            LocalDensity provides Density(density.density, density.fontScale * scale),
        ) {
            when {
                state.error != null -> ChromiumErrorState("Could not open LIFE OS", state.error ?: "")
                !state.ready || prefs == null -> ChromiumLoadingState()
                !prefs.onboardingCompleted -> OnboardingScreen(onDone = viewModel::completeOnboarding)
                else -> AppShell(state, viewModel, haze)
            }
        }
    }
}
