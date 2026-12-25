package life.os.mobile.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

data class LifeOsThemeSpec(
    val id: String,
    val label: String,
    val mode: String,
    val gradient: Boolean = false,
)

object LifeOsThemes {
    val all = listOf(
        LifeOsThemeSpec("dusk", "Dusk", "dark"),
        LifeOsThemeSpec("orbit", "Orbit", "dark"),
        LifeOsThemeSpec("iron", "Iron Man", "dark"),
        LifeOsThemeSpec("daylight", "Daylight", "light"),
        LifeOsThemeSpec("graphite", "Graphite", "dark"),
        LifeOsThemeSpec("sage", "Sage", "light"),
        LifeOsThemeSpec("classic", "Classic", "system"),
        LifeOsThemeSpec("aurora", "Aurora", "dark", gradient = true),
        LifeOsThemeSpec("ember", "Ember", "dark", gradient = true),
        LifeOsThemeSpec("ocean", "Ocean", "dark", gradient = true),
        LifeOsThemeSpec("midnight", "Midnight", "dark"),
        LifeOsThemeSpec("chrome", "Chromium", "dark", gradient = true),
    )

    fun spec(id: String) = all.find { it.id == id } ?: all.first()
}

object ChromiumColors {
    val CanvasDark = Color(0xFF121116)
    val SurfaceDark = Color(0xFF1C1B22)
    val ElevatedDark = Color(0xFF27252E)
    val BorderDark = Color(0xFF3A3744)
    val TextPrimaryDark = Color(0xFFF7F3EE)
    val TextSecondaryDark = Color(0xFFC9C0CC)
    val TextMutedDark = Color(0xFF9E95A6)
    val AccentDark = Color(0xFFCDB6F8)
    val AccentForegroundDark = Color(0xFF221833)
    val SuccessDark = Color(0xFF9ED4B6)
    val WarningDark = Color(0xFFF0C48A)
    val DangerDark = Color(0xFFF3A8AE)

    val CanvasLight = Color(0xFFF4F1EB)
    val SurfaceLight = Color(0xFFFFFDF9)
    val ElevatedLight = Color(0xFFEFEAE3)
    val BorderLight = Color(0xFFE0D8CE)
    val TextPrimaryLight = Color(0xFF221E28)
    val TextSecondaryLight = Color(0xFF5C5563)
    val AccentLight = Color(0xFF5B3D96)
}

object ChromiumSpace {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

object ChromiumRadius {
    val sm = 14.dp
    val md = 22.dp
    val lg = 28.dp
    val pill = 999.dp
}
