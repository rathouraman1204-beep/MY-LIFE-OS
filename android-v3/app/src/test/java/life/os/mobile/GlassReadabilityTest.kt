package life.os.mobile

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import life.os.mobile.core.designsystem.DarkPalette
import life.os.mobile.core.designsystem.LightPalette
import androidx.compose.ui.graphics.compositeOver
import life.os.mobile.core.designsystem.backdropTint
import life.os.mobile.core.designsystem.barGlass
import life.os.mobile.core.designsystem.glassColors
import life.os.mobile.core.designsystem.isDarkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassReadabilityTest {
    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    private fun readable(name: String, fg: Color, bg: Color) {
        assertEquals("$name background must be opaque", 1f, bg.alpha)
        val ratio = contrast(fg, bg)
        assertTrue("$name contrast $ratio is below 4.5", ratio >= 4.5f)
    }

    @Test
    fun everyGlassLevelKeepsTextReadableOnOpaqueSurfaces() {
        for (p in listOf(LightPalette, DarkPalette)) {
            for (level in 0..2) {
                val (fill, _) = glassColors(p, level)
                for (bg in listOf(fill, p.surface, p.canvas)) {
                    listOf(p.textPrimary, p.textSecondary, p.textMuted, p.accent, p.success, p.warning, p.danger, p.info)
                        .forEach { readable("dark=${p.dark} level=$level", it, bg) }
                }
            }
            readable("button", p.accentForeground, p.accent)
            readable("chip", p.onAccentSoft, p.accentSoft)
            readable("hero", p.onHero, p.hero)
            readable("hero muted", p.onHeroMuted, p.hero)
            readable("hero glass", p.onHeroMuted, if (p.dark) Color(0xFF3D2F5E) else Color(0xFF52388C))
            listOf(p.accent, p.success, p.warning, p.danger, p.info).forEach { readable("status dark=${p.dark}", it, p.soft(it)) }
        }
    }

    @Test
    fun translucentGlassKeepsContrastOverAnyContent() {
        for (p in listOf(LightPalette, DarkPalette)) for (level in 0..2) {
            listOf(p.textPrimary, p.textSecondary, p.textMuted, p.accent).forEach { readable("backdrop", it, backdropTint(p, level)) }
            for (blurred in listOf(true, false)) for (under in listOf(Color.Black, Color.White, p.hero, p.accent, p.canvas)) {
                val bg = barGlass(p, level, blurred).compositeOver(under)
                readable("bar dark=${p.dark} level=$level", p.textSecondary, bg)
            }
        }
    }

    @Test
    fun systemThemeFollowsTheDevice() {
        assertTrue(isDarkTheme("system", true))
        assertTrue(!isDarkTheme("system", false))
        assertTrue(!isDarkTheme("light", true))
        assertTrue(isDarkTheme("dark", false))
    }
}
