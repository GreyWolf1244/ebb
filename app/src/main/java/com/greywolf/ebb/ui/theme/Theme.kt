package com.greywolf.ebb.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.greywolf.ebb.R
import com.greywolf.ebb.core.Category

object Ebb {
    val Bg = Color(0xFF0B0D13)
    val Card = Color(0xFF141822)
    val Border = Color(0xFF1E2330)
    val Teal = Color(0xFF5FE3C0)
    val TealInk = Color(0xFF06231B)
    val Indigo = Color(0xFF7C8CFF)
    val IndigoLight = Color(0xFFA3AFFF)
    val Coral = Color(0xFFFF8C6B)
    val CoralLight = Color(0xFFFF9E80)
    val Amber = Color(0xFFF5C26B)
    val Pink = Color(0xFFE0578F)
    val Text = Color(0xFFE9ECF5)
    val Muted = Color(0xFF7F879B)
    val Sub = Color(0xFF9AA3B8)
    val Ghost = Color(0xFF1D2230)
    val GhostText = Color(0xFFCFD4E2)
    val Track = Color(0xFF202533)
    val NavBg = Color(0xFF0F121A)
    val NavBorder = Color(0xFF1B1F2B)
    val NavOff = Color(0xFF6B7387)
    val ToggleOff = Color(0xFF2A3040)
}

fun Category.color() = Color(argb)

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun inter(w: Int) = Font(R.font.inter, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

val Inter = FontFamily(inter(400), inter(500), inter(600), inter(650), inter(700), inter(750), inter(800))

object T {
    private fun s(size: Int, w: Int, ls: Double = 0.0, lh: TextUnit = TextUnit.Unspecified) =
        TextStyle(fontFamily = Inter, fontSize = size.sp, fontWeight = FontWeight(w), letterSpacing = ls.sp, lineHeight = lh, color = Ebb.Text)
    val h1 = s(27, 700, -0.6)
    val big = s(40, 750, -1.5)
    val huge = s(44, 750, -1.6)
    val title = s(17, 650, -0.2)
    val body = s(14, 400, 0.0, 20.sp)
    val bodyStrong = s(14, 600)
    val small = s(12, 500, 0.2)
    val tiny = s(11, 500, 0.3)
    val label = s(13, 650)
    val button = s(13, 650, 0.1)
    val stat = s(20, 700, -0.4)
}

/** True when the system animator duration scale is 0 (Remove animations) or reduce motion is on. */
val LocalReduceMotion = staticCompositionLocalOf { false }

@Composable
fun rememberReduceMotion(): Boolean {
    val ctx = LocalContext.current
    return remember {
        runCatching { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
}

object Motion {
    @Composable fun <T> spring(stiff: Float = Spring.StiffnessMediumLow, damping: Float = 0.78f): AnimationSpec<T> =
        if (LocalReduceMotion.current) snap() else spring(dampingRatio = damping, stiffness = stiff)
    @Composable fun <T> bouncy(): AnimationSpec<T> =
        if (LocalReduceMotion.current) snap() else spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium)
    @Composable fun <T> tween(ms: Int, easing: Easing = FastOutSlowInEasing): AnimationSpec<T> =
        if (LocalReduceMotion.current) snap() else androidx.compose.animation.core.tween(ms, easing = easing)
}

@Composable
fun EbbTheme(reduceMotion: Boolean = rememberReduceMotion(), content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Ebb.Teal, onPrimary = Ebb.TealInk, secondary = Ebb.Indigo, background = Ebb.Bg, surface = Ebb.Card,
        onBackground = Ebb.Text, onSurface = Ebb.Text, surfaceVariant = Ebb.Ghost, onSurfaceVariant = Ebb.Sub, outline = Ebb.Border,
        surfaceContainerHigh = Ebb.Card, surfaceContainer = Ebb.Card, surfaceContainerHighest = Ebb.Ghost,
    )
    CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
