package com.example.deskfan

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate

internal val Amber = Color(0xFFF2B04A)

@Composable
fun MillSilhouette(colors: AppColors, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val scale = size.minDimension / 160f
        val left = (size.width - 160f * scale) / 2f
        val top = (size.height - 160f * scale) / 2f + 10f * scale
        fun p(x: Float, y: Float) = Offset(left + x * scale, top + y * scale)

        fun polygon(vararg pts: Pair<Float, Float>): Path = Path().apply {
            val start = p(pts[0].first, pts[0].second)
            moveTo(start.x, start.y)
            for (i in 1 until pts.size) {
                val point = p(pts[i].first, pts[i].second)
                lineTo(point.x, point.y)
            }
            close()
        }

        drawPath(polygon(42f to 142f, 118f to 142f, 106f to 62f, 54f to 62f), colors.mill)
        drawRoundRect(
            color = colors.mill, topLeft = p(47f, 54f),
            size = Size(66f * scale, 10f * scale), cornerRadius = CornerRadius(5f * scale)
        )
        drawPath(polygon(47f to 55f, 113f to 55f, 80f to 14f), colors.mill)

        val hub = p(80f, 48f)
        for (k in 0 until 4) {
            rotate(degrees = 20f + 90f * k, pivot = hub) {
                drawRect(colors.mill, p(78f, -6f), Size(4f * scale, 54f * scale))
                drawRect(colors.mill, p(82f, -6f), Size(12f * scale, 30f * scale))
            }
        }

        if (colors.glow > 0.01f) {
            val radius = 30f * scale
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Amber.copy(alpha = 0.55f * colors.glow), Color.Transparent),
                    center = p(80f, 98f), radius = radius
                ),
                radius = radius, center = p(80f, 98f)
            )
        }
        drawPath(arch(left = 72f, topY = 84f, right = 88f, bottom = 106f, scale = scale, ox = left, oy = top), colors.millWindow)

        drawPath(arch(left = 67f, topY = 111f, right = 93f, bottom = 142f, scale = scale, ox = left, oy = top), colors.millDoor)
    }
}

private fun arch(left: Float, topY: Float, right: Float, bottom: Float, scale: Float, ox: Float, oy: Float): Path {
    val width = right - left
    val centerY = topY + width / 2f
    return Path().apply {
        moveTo(ox + left * scale, oy + bottom * scale)
        lineTo(ox + left * scale, oy + centerY * scale)
        arcTo(
            Rect(ox + left * scale, oy + topY * scale, ox + right * scale, oy + (topY + width) * scale),
            startAngleDegrees = 180f, sweepAngleDegrees = 180f, forceMoveTo = false
        )
        lineTo(ox + right * scale, oy + bottom * scale)
        close()
    }
}

@Composable
fun WindowIcon(glass: Color, stroke: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val sx = size.width / 38f
        val sy = size.height / 52f
        val path = Path().apply {
            moveTo(4f * sx, 50f * sy)
            lineTo(4f * sx, 20f * sy)
            arcTo(
                Rect(4f * sx, 5f * sy, 34f * sx, 35f * sy),
                startAngleDegrees = 180f, sweepAngleDegrees = 180f, forceMoveTo = false
            )
            lineTo(34f * sx, 50f * sy)
            close()
        }
        drawPath(path, glass)
        drawPath(path, stroke, style = Stroke(width = 3f * sx, join = StrokeJoin.Round))
        val lw = 2.4f * sx
        drawLine(stroke, Offset(19f * sx, 5f * sy), Offset(19f * sx, 50f * sy), strokeWidth = lw, cap = StrokeCap.Butt)
        drawLine(stroke, Offset(4f * sx, 22f * sy), Offset(34f * sx, 22f * sy), strokeWidth = lw, cap = StrokeCap.Butt)
        drawLine(stroke, Offset(4f * sx, 36f * sy), Offset(34f * sx, 36f * sy), strokeWidth = lw, cap = StrokeCap.Butt)
    }
}
