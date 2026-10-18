package com.example.deskfan

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

@Immutable
class Palette(
    val bg: Color, val bg2: Color, val card: Color, val line: Color, val track: Color, val tick: Color,
    val accent: Color, val sel: Color, val ok: Color, val warn: Color, val mill: Color, val millDoor: Color,
    val ink: Color, val muted: Color, val onSel: Color,
    val glass: Color, val windowStroke: Color, val lampBg: Color, val lampBorder: Color, val millWindow: Color
)

val DayPalette = Palette(
    bg = Color(0xFFF4EBDD), bg2 = Color(0xFFF4EBDD), card = Color(0xFFFBF6EC), line = Color(0xFFD3C5AE),
    track = Color(0xFFE6D9C4), tick = Color(0xFFCBBBA2), accent = Color(0xFFA8622B), sel = Color(0xFF5B3E28),
    ok = Color(0xFF5E7A52), warn = Color(0xFFB3261E), mill = Color(0xFFCDBA9C), millDoor = Color(0xFFF4EBDD),
    ink = Color(0xFF3B2A1E), muted = Color(0xFF7A6652), onSel = Color(0xFFFBF6EC),
    glass = Color(0xFFE4D6BD), windowStroke = Color(0xFF6B5340), lampBg = Color(0xFFFBF6EC),
    lampBorder = Color(0xFFD3C5AE), millWindow = Color(0xFFF4EBDD)
)

val NightPalette = Palette(
    bg = Color(0xFF0F1420), bg2 = Color(0xFF1A2234), card = Color(0xFF1B2332), line = Color(0xFF34405A),
    track = Color(0xFF232C3E), tick = Color(0xFF46536B), accent = Color(0xFFF2B04A), sel = Color(0xFFF2B04A),
    ok = Color(0xFF9BC48F), warn = Color(0xFFFF9E80), mill = Color(0xFF222B3C), millDoor = Color(0xFF3A2A14),
    ink = Color(0xFFF3E9D8), muted = Color(0xFFA8977E), onSel = Color(0xFF2A1B0B),
    glass = Color(0xFFF6B94F), windowStroke = Color(0xFF5B3E28), lampBg = Color(0xFF3A2A14),
    lampBorder = Color(0xFFF2B04A), millWindow = Color(0xFFF6B94F)
)

private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

@Stable
class AppColors(private val lampState: State<Float>, private val surfState: State<Float>) {
    private val d = DayPalette
    private val n = NightPalette
    private val surf: Float get() = surfState.value
    private val text: Float get() = smoothStep(0.42f, 0.58f, surfState.value)
    private val lamp: Float get() = lampState.value

    val bg: Color get() = lerp(d.bg, n.bg, surf)
    val bg2: Color get() = lerp(d.bg2, n.bg2, surf)
    val card: Color get() = lerp(d.card, n.card, surf)
    val line: Color get() = lerp(d.line, n.line, surf)
    val track: Color get() = lerp(d.track, n.track, surf)
    val tick: Color get() = lerp(d.tick, n.tick, surf)
    val accent: Color get() = lerp(d.accent, n.accent, surf)
    val sel: Color get() = lerp(d.sel, n.sel, surf)
    val ok: Color get() = lerp(d.ok, n.ok, surf)
    val warn: Color get() = lerp(d.warn, n.warn, surf)
    val mill: Color get() = lerp(d.mill, n.mill, surf)
    val millDoor: Color get() = lerp(d.millDoor, n.millDoor, surf)

    val ink: Color get() = lerp(d.ink, n.ink, text)
    val muted: Color get() = lerp(d.muted, n.muted, text)
    val onSel: Color get() = lerp(d.onSel, n.onSel, text)

    val glass: Color get() = lerp(d.glass, n.glass, lamp)
    val windowStroke: Color get() = lerp(d.windowStroke, n.windowStroke, lamp)
    val lampBg: Color get() = lerp(d.lampBg, n.lampBg, lamp)
    val lampBorder: Color get() = lerp(d.lampBorder, n.lampBorder, lamp)
    val millWindow: Color get() = lerp(d.millWindow, n.millWindow, lamp)
    val glow: Float get() = lamp

    val isNight: Boolean get() = surf >= 0.5f
}

private class ConstState(override val value: Float) : State<Float>

val LocalColors = staticCompositionLocalOf { AppColors(ConstState(0f), ConstState(0f)) }

object AppTheme {
    val colors: AppColors
        @Composable
        get() = LocalColors.current
}

@Composable
fun rememberAppColors(night: Boolean): AppColors {
    val target = if (night) 1f else 0f
    val lamp = animateFloatAsState(target, tween(300, easing = FastOutSlowInEasing), label = "lamp")
    val surf = animateFloatAsState(
        target, tween(700, delayMillis = 150, easing = FastOutSlowInEasing), label = "surf"
    )
    return remember { AppColors(lamp, surf) }
}
