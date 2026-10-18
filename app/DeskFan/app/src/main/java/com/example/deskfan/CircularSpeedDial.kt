package com.example.deskfan

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun CircularSpeedDial(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    magnet: Float = 0.8f,
    centerDeadZone: Float = 0.25f,
    strokeWidth: Dp = 22.dp,
    tickInset: Dp = 30.dp,
    trackColor: () -> Color = { Color(0xFFDCE4E8) },
    tickColor: () -> Color = { Color(0xFFB4C1C8) },
    progressColor: () -> Color = { Color(0xFF0B7A76) },
    content: @Composable BoxScope.() -> Unit = {}
) {
    val currentValue by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val haptic = LocalHapticFeedback.current
    var dragging by remember { mutableStateOf(false) }

    val animated by animateFloatAsState(
        targetValue = value.toFloat(),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = if (dragging) Spring.StiffnessMedium else Spring.StiffnessMediumLow
        ),
        label = "dialValue"
    )

    fun emit(newValue: Int) {
        if (newValue != currentValue) {
            currentOnChange(newValue)
            if (newValue % 10 == 0) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }

    Box(
        modifier = modifier
            .semantics {
                contentDescription = "Скорость вентилятора, $value%"
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), 0f..100f)
                setProgress { target ->
                    if (enabled) onValueChange(target.roundToInt().coerceIn(0, 100))
                    enabled
                }
            }
            .pointerInput(enabled, magnet, centerDeadZone) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val minRadius = minOf(size.width, size.height) * centerDeadZone
                    if ((down.position - center).getDistance() < minRadius) return@awaitEachGesture

                    dragging = true
                    try {
                        down.consume()
                        var finger = fingerPercent(down.position, size)
                        val gap = abs(snap(finger, magnet) - currentValue).let { minOf(it, 100 - it) }
                        var acc = if (gap <= 5) currentValue.toFloat() else finger
                        emit(snap(acc, magnet))
                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change != null && change.pressed) {
                                change.consume()
                                if ((change.position - center).getDistance() >= minRadius) {
                                    val f = fingerPercent(change.position, size)
                                    val d = circularDelta(finger, f)
                                    if (abs(d) <= MAX_STEP_PERCENT) acc = (acc + d).coerceIn(0f, 100f)
                                    finger = f
                                    emit(snap(acc, magnet))
                                }
                            }
                        } while (change != null && change.pressed)
                    } finally {
                        dragging = false
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.matchParentSize()) {
            val track = trackColor()
            val tickInactive = tickColor()
            val activeColor = if (enabled) progressColor() else Color(0xFF9FB0BA)
            val stroke = strokeWidth.toPx()
            val diameter = this.size.minDimension - stroke - 2 * tickInset.toPx()
            val radius = diameter / 2f
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val topLeft = Offset(center.x - radius, center.y - radius)
            val arcSize = Size(diameter, diameter)

            val tickStart = radius + stroke / 2f + 9.dp.toPx()
            val tickEnd = radius + stroke / 2f + 17.dp.toPx()
            for (i in 0 until 10) {
                val a = Math.toRadians((i * 36 - 90).toDouble())
                val dx = cos(a).toFloat()
                val dy = sin(a).toFloat()
                val reached = animated > 0.5f && i * 10 <= animated + 0.5f
                drawLine(
                    color = if (reached) activeColor else tickInactive,
                    start = Offset(center.x + dx * tickStart, center.y + dy * tickStart),
                    end = Offset(center.x + dx * tickEnd, center.y + dy * tickEnd),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            drawArc(
                color = track,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke)
            )

            val sweep = 360f * animated / 100f
            if (animated > 0.5f) {
                drawArc(
                    color = activeColor,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }

            val angle = Math.toRadians((-90f + sweep).toDouble())
            val thumb = Offset(
                center.x + radius * cos(angle).toFloat(),
                center.y + radius * sin(angle).toFloat()
            )
            drawCircle(Color.White, radius = stroke * 0.8f, center = thumb)
            drawCircle(
                color = activeColor,
                radius = stroke * 0.8f,
                center = thumb,
                style = Stroke(width = stroke * 0.22f)
            )
        }
        content()
    }
}

private const val MAX_STEP_PERCENT = 30f

private fun fingerPercent(position: Offset, size: IntSize): Float {
    val dx = position.x - size.width / 2f
    val dy = position.y - size.height / 2f
    var degrees = Math.toDegrees(atan2(dx.toDouble(), -dy.toDouble()))
    if (degrees < 0) degrees += 360.0
    return (degrees / 360.0 * 100.0).toFloat()
}

private fun circularDelta(from: Float, to: Float): Float {
    var d = to - from
    if (d > 50f) d -= 100f
    if (d < -50f) d += 100f
    return d
}

private fun snap(percent: Float, magnet: Float): Int {
    val nearestTen = (percent / 10f).roundToInt() * 10
    val result = if (abs(percent - nearestTen) <= magnet) nearestTen else percent.roundToInt()
    return result.coerceIn(0, 100)
}
