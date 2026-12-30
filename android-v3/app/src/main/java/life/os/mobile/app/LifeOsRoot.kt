package life.os.mobile.app

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*

import android.app.Activity
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import life.os.mobile.core.designsystem.*
import life.os.mobile.feature.AppShell
import life.os.mobile.feature.OnboardingScreen

@Composable
fun LifeOsRoot(viewModel: LifeOsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    val prefs = state.prefs
    val density = LocalDensity.current
    val scale = state.device.textScale
    var onboardingTheme by rememberSaveable { mutableStateOf("system") }
    val theme = if (prefs != null && !prefs.onboardingCompleted) onboardingTheme else prefs?.theme ?: "system"
    val dark = isDarkTheme(theme, isSystemInDarkTheme())
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    ChromiumTheme(theme) {
        CompositionLocalProvider(
            LocalChromiumMotion provides ChromiumMotion(
                reducedMotion = state.device.reducedMotion || prefs?.reducedMotion == true,
                glassLevel = state.device.glassLevel,
                textScale = scale,
            ),
            LocalDensity provides Density(density.density, density.fontScale * scale),
        ) {
            Box(Modifier.fillMaxSize().background(LocalChromium.current.canvas)) {
                when {
                    state.error != null -> ChromiumErrorState("Could not open LIFE OS", state.error ?: "", "Try again", viewModel::boot)
                    !state.ready || prefs == null -> ChromiumLoadingState()
                    !prefs.onboardingCompleted -> OnboardingScreen(onboardingTheme, { onboardingTheme = it }, viewModel::completeOnboarding)
                    else -> AppShell(state, viewModel)
                }
            }
        }
    }
}
