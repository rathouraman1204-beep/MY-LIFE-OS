package life.os.mobile.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

data class ChromiumPalette(
    val canvas: Color,
    val canvasEnd: Color,
    val surface: Color,
    val elevated: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val accentForeground: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val metal: Color,
    val iron: Boolean,
    val dark: Boolean,
    val gradient: Boolean,
) {
    val canvasBrush: Brush
        get() = if (gradient) Brush.verticalGradient(listOf(canvas, canvasEnd)) else Brush.verticalGradient(listOf(canvas, canvas))
}

val LocalChromium = staticCompositionLocalOf { paletteFor("dusk", dark = true) }

private val ChromiumTypography = Typography(
    displayLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, letterSpacing = (-0.6).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 0.2.sp),
)

fun paletteFor(style: String, dark: Boolean): ChromiumPalette {
    val spec = LifeOsThemes.spec(style)
    return when (style) {
        "iron" -> ChromiumPalette(
            canvas = Color(0xFF0B0708), canvasEnd = Color(0xFF1A0C0C),
            surface = Color(0xCC1A1214), elevated = Color(0xFF26181A), border = Color(0x66FFDA83),
            textPrimary = Color(0xFFFFF4DE), textSecondary = Color(0xFFE2C9A0), textMuted = Color(0xFFB89A78),
            accent = Color(0xFFFFDA83), accentForeground = Color(0xFF1A1208),
            success = Color(0xFF8FE0C0), warning = Color(0xFFFFC56E), danger = Color(0xFFFF8A80),
            metal = Color(0xFF5AEAFF), iron = true, dark = true, gradient = true,
        )
        "orbit" -> darkPalette(Color(0xFF101018), Color(0xFF181824), Color(0xFFC9B6FF), Color(0xFF8EA2FF), spec.gradient)
        "graphite" -> darkPalette(Color(0xFF121314), Color(0xFF1B1C1E), Color(0xFFE8E8EA), Color(0xFFB8B8BE), false)
        "midnight" -> darkPalette(Color(0xFF07080C), Color(0xFF101218), Color(0xFF9EB6FF), Color(0xFF6E82C9), false)
        "aurora" -> darkPalette(Color(0xFF101428), Color(0xFF1A2744), Color(0xFF8EF0D8), Color(0xFF7AB8FF), true)
        "ember" -> darkPalette(Color(0xFF1A0E0C), Color(0xFF2A1410), Color(0xFFFFB086), Color(0xFFFF7A59), true)
        "ocean" -> darkPalette(Color(0xFF07161C), Color(0xFF0C2830), Color(0xFF7EE0E8), Color(0xFF4FB4C9), true)
        "chrome" -> darkPalette(Color(0xFF101114), Color(0xFF1A1C22), Color(0xFFD7DEE8), Color(0xFF9AA7B8), true)
        "sage" -> lightPalette(Color(0xFFEFF3EA), Color(0xFFF7FAF4), Color(0xFF3F6B45), Color(0xFF6E8F62))
        "daylight" -> lightPalette(Color(0xFFF3F6FB), Color(0xFFF8FBFF), Color(0xFF1F5FBF), Color(0xFF4C86D8))
        "classic" -> if (dark) darkPalette(ChromiumColors.CanvasDark, Color(0xFF1A1820), ChromiumColors.AccentDark, ChromiumColors.AccentDark, false)
        else lightPalette(ChromiumColors.CanvasLight, ChromiumColors.SurfaceLight, ChromiumColors.AccentLight, ChromiumColors.AccentLight)
        else -> if (dark) darkPalette(Color(0xFF14121A), Color(0xFF1E1A28), Color(0xFFD3B6FF), Color(0xFFB79AE8), false)
        else lightPalette(ChromiumColors.CanvasLight, ChromiumColors.SurfaceLight, ChromiumColors.AccentLight, ChromiumColors.AccentLight)
    }
}

private fun darkPalette(canvas: Color, end: Color, accent: Color, metal: Color, gradient: Boolean) = ChromiumPalette(
    canvas = canvas, canvasEnd = end,
    surface = Color(0xCC1C1B22), elevated = Color(0xFF27252E), border = Color(0xFF3C3946),
    textPrimary = ChromiumColors.TextPrimaryDark, textSecondary = ChromiumColors.TextSecondaryDark, textMuted = ChromiumColors.TextMutedDark,
    accent = accent, accentForeground = Color(0xFF16141C),
    success = ChromiumColors.SuccessDark, warning = ChromiumColors.WarningDark, danger = ChromiumColors.DangerDark,
    metal = metal, iron = false, dark = true, gradient = gradient,
)

private fun lightPalette(canvas: Color, surface: Color, accent: Color, metal: Color) = ChromiumPalette(
    canvas = canvas, canvasEnd = canvas, surface = surface, elevated = ChromiumColors.ElevatedLight, border = ChromiumColors.BorderLight,
    textPrimary = ChromiumColors.TextPrimaryLight, textSecondary = ChromiumColors.TextSecondaryLight, textMuted = Color(0xFF746C78),
    accent = accent, accentForeground = Color.White,
    success = Color(0xFF21704E), warning = Color(0xFF925315), danger = Color(0xFFAD3A46),
    metal = metal, iron = false, dark = false, gradient = false,
)

@Composable
fun ChromiumTheme(
    theme: String,
    visualStyle: String,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val spec = LifeOsThemes.spec(visualStyle)
    val dark = when {
        spec.mode == "light" -> false
        spec.mode == "system" || theme == "system" -> systemDark
        theme == "light" -> false
        else -> true
    }
    val palette = paletteFor(visualStyle, dark)
    val scheme = if (palette.dark) {
        darkColorScheme(
            primary = palette.accent, onPrimary = palette.accentForeground,
            background = palette.canvas, surface = palette.surface,
            onBackground = palette.textPrimary, onSurface = palette.textPrimary, error = palette.danger,
        )
    } else {
        lightColorScheme(
            primary = palette.accent, onPrimary = palette.accentForeground,
            background = palette.canvas, surface = palette.surface,
            onBackground = palette.textPrimary, onSurface = palette.textPrimary, error = palette.danger,
        )
    }
    CompositionLocalProvider(LocalChromium provides palette) {
        MaterialTheme(colorScheme = scheme, typography = ChromiumTypography, content = content)
    }
}
