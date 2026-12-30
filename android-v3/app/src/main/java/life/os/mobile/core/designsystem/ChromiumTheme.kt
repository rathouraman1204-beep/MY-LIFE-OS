package life.os.mobile.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Palette colours are opaque. Translucent glass fills are derived from them and tested at their worst case. */
data class ChromiumPalette(
    val canvas: Color,
    val surface: Color,
    val elevated: Color,
    val border: Color,
    val outline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val accentForeground: Color,
    val accentSoft: Color,
    val onAccentSoft: Color,
    val hero: Color,
    val onHero: Color,
    val onHeroMuted: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val info: Color,
    val dark: Boolean,
) {
    /** Opaque tint of [color] over the card surface. */
    fun soft(color: Color): Color = color.copy(alpha = if (dark) 0.18f else 0.12f).compositeOver(surface)
}

val LightPalette = ChromiumPalette(
    canvas = Color(0xFFF5F3EF), surface = Color(0xFFFFFEFC), elevated = Color(0xFFEFECE6),
    border = Color(0xFFE3DED6), outline = Color(0xFF8A8390),
    textPrimary = Color(0xFF1F1B24), textSecondary = Color(0xFF4F4957), textMuted = Color(0xFF625C69),
    accent = Color(0xFF5E40A0), accentForeground = Color.White,
    accentSoft = Color(0xFFEAE3F7), onAccentSoft = Color(0xFF3B2470),
    hero = Color(0xFF3E2A6E), onHero = Color.White, onHeroMuted = Color(0xFFDDD3F2),
    success = Color(0xFF1D6B49), warning = Color(0xFF8A4F0E), danger = Color(0xFFB02E3C), info = Color(0xFF1F5F99),
    dark = false,
)

val DarkPalette = ChromiumPalette(
    canvas = Color(0xFF131217), surface = Color(0xFF1E1C24), elevated = Color(0xFF2A2832),
    border = Color(0xFF34313D), outline = Color(0xFF8C8596),
    textPrimary = Color(0xFFF5F2F7), textSecondary = Color(0xFFCFC9D6), textMuted = Color(0xFFAFA8B8),
    accent = Color(0xFFCBB5F7), accentForeground = Color(0xFF24163F),
    accentSoft = Color(0xFF3A2F52), onAccentSoft = Color(0xFFE6DAFF),
    hero = Color(0xFF33274F), onHero = Color(0xFFF7F3FF), onHeroMuted = Color(0xFFD2C7EA),
    success = Color(0xFF8FD3AE), warning = Color(0xFFF0C48A), danger = Color(0xFFF5A3AA), info = Color(0xFF9CC8F2),
    dark = true,
)

val LocalChromium = staticCompositionLocalOf { DarkPalette }

fun isDarkTheme(theme: String?, systemDark: Boolean): Boolean = when (theme) {
    "light" -> false
    "system" -> systemDark
    else -> true
}

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, spacing: Double = 0.0) = TextStyle(
    fontFamily = FontFamily.SansSerif, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp,
    letterSpacing = spacing.sp, fontFeatureSettings = "tnum",
)

private val AppTypography = Typography(
    displaySmall = style(34, 40, FontWeight.Bold, -0.5),
    headlineLarge = style(28, 34, FontWeight.Bold, -0.4),
    headlineMedium = style(24, 30, FontWeight.Bold, -0.3),
    headlineSmall = style(20, 26, FontWeight.SemiBold, -0.2),
    titleLarge = style(20, 26, FontWeight.SemiBold),
    titleMedium = style(16, 22, FontWeight.SemiBold),
    titleSmall = style(14, 20, FontWeight.SemiBold),
    bodyLarge = style(16, 22),
    bodyMedium = style(14, 20),
    bodySmall = style(13, 18),
    labelLarge = style(14, 20, FontWeight.SemiBold),
    labelMedium = style(12, 16, FontWeight.Medium),
    labelSmall = style(11, 14, FontWeight.Medium),
)

@Composable
fun ChromiumTheme(theme: String, content: @Composable () -> Unit) {
    val p = if (isDarkTheme(theme, isSystemInDarkTheme())) DarkPalette else LightPalette
    val base = if (p.dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = p.accent, onPrimary = p.accentForeground,
        primaryContainer = p.accentSoft, onPrimaryContainer = p.onAccentSoft,
        inversePrimary = if (p.dark) LightPalette.accent else DarkPalette.accent,
        secondary = p.accent, onSecondary = p.accentForeground,
        secondaryContainer = p.accentSoft, onSecondaryContainer = p.onAccentSoft,
        tertiary = p.info, onTertiary = p.accentForeground,
        tertiaryContainer = p.soft(p.info), onTertiaryContainer = p.textPrimary,
        background = p.canvas, onBackground = p.textPrimary,
        surface = p.surface, onSurface = p.textPrimary,
        surfaceVariant = p.elevated, onSurfaceVariant = p.textSecondary,
        surfaceTint = p.surface,
        inverseSurface = if (p.dark) Color(0xFFEDE9F0) else Color(0xFF2C2833),
        inverseOnSurface = if (p.dark) Color(0xFF1F1B24) else Color(0xFFF5F2F7),
        error = p.danger, onError = if (p.dark) Color(0xFF3A0D12) else Color.White,
        errorContainer = p.soft(p.danger), onErrorContainer = p.danger,
        outline = p.outline, outlineVariant = p.border, scrim = Color.Black,
        surfaceBright = p.surface, surfaceDim = p.canvas,
        surfaceContainerLowest = p.surface, surfaceContainerLow = p.surface, surfaceContainer = p.surface,
        surfaceContainerHigh = p.surface, surfaceContainerHighest = p.elevated,
    )
    CompositionLocalProvider(LocalChromium provides p) {
        MaterialTheme(
            colorScheme = scheme,
            typography = AppTypography,
            shapes = Shapes(
                extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp),
                medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp),
            ),
        ) {
            CompositionLocalProvider(LocalContentColor provides p.textPrimary, content = content)
        }
    }
}
