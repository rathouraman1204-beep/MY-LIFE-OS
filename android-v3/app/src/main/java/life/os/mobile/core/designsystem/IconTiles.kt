package life.os.mobile.core.designsystem

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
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

/** Base colours for section icon tiles. Each is dark enough for a white glyph. */
enum class IconHue(val base: Color) {
    Violet(Color(0xFF7B55D9)), Indigo(Color(0xFF5560D6)), Blue(Color(0xFF2F78D4)), Teal(Color(0xFF13857F)),
    Green(Color(0xFF23915A)), Orange(Color(0xFFD9681A)), Amber(Color(0xFFC27C0A)), Pink(Color(0xFFD2457F)),
    Red(Color(0xFFD5404F)), Slate(Color(0xFF6E6A7C)),
}

private val hues: Map<String, IconHue> = buildMap {
    fun add(h: IconHue, vararg names: String) = names.forEach { put(it, h) }
    add(IconHue.Violet, "AutoAwesome", "Person", "Category", "Assessment", "DateRange", "Home", "Build")
    add(IconHue.Indigo, "CheckCircle", "AccountBalance", "School", "EventNote", "TaskAlt", "Code", "PieChart")
    add(IconHue.Blue, "CalendarMonth", "CalendarToday", "EventAvailable", "DirectionsCar", "SwapHoriz", "Widgets", "CloudUpload", "Backup")
    add(IconHue.Teal, "AccountBalanceWallet", "Payments", "Timer", "MenuBook", "EditNote", "TrendingUp")
    add(IconHue.Green, "Savings", "SouthWest", "ShoppingCart", "ShoppingBasket", "Flag", "SaveAlt", "UploadFile")
    add(IconHue.Orange, "Restaurant", "LocalFireDepartment", "Work", "LocalCafe", "LocalGasStation")
    add(IconHue.Amber, "WbSunny", "Lightbulb", "Bolt", "Notifications", "BeachAccess", "Warning")
    add(IconHue.Pink, "Favorite", "Celebration", "RocketLaunch", "SportsEsports")
    add(IconHue.Red, "CreditCard", "DeleteForever", "Error", "TrendingDown", "NotificationsOff")
    add(IconHue.Slate, "Settings", "Info", "Block", "Shield", "CloudOff", "LocationOff", "LockClock", "ReceiptLong", "SearchOff", "History", "Tune")
}

/** Every icon keeps one colour across the app. Red and grey tints still signal danger or inactivity. */
fun iconHue(icon: ImageVector, tint: Color?, colors: ChromiumPalette): IconHue = when (tint) {
    colors.danger -> IconHue.Red
    colors.textMuted, colors.textSecondary -> IconHue.Slate
    else -> hues[icon.name.substringAfterLast('.')] ?: when (tint) {
        colors.success -> IconHue.Green
        colors.warning -> IconHue.Orange
        colors.info -> IconHue.Blue
        else -> IconHue.Violet
    }
}

/** A soft rounded-square tile with a gentle gradient and a white glyph. */
@Composable
fun IconBadge(icon: ImageVector, tint: Color? = null, size: Dp = 40.dp) {
    val colors = LocalChromium.current
    val base = iconHue(icon, tint, colors).base
    val top = lerp(base, Color.White, if (colors.dark) 0.10f else 0.16f)
    val bottom = lerp(base, Color.Black, if (colors.dark) 0.14f else 0.06f)
    val shape = RoundedCornerShape(percent = 30)
    Box(
        Modifier.size(size)
            .then(if (colors.dark || size < 32.dp) Modifier else Modifier.shadow(3.dp, shape, ambientColor = base, spotColor = base.copy(alpha = 0.6f)))
            .clip(shape)
            .background(Brush.verticalGradient(listOf(top, bottom)))
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.35f), Color.White.copy(alpha = 0f))), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(size * 0.56f))
    }
}
