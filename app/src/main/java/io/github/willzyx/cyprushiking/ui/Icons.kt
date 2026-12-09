package io.github.willzyx.cyprushiking.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Stroke icons drawn on a 24-unit grid, matching the mockups. */
enum class AppIcon { Plus, Minus, Layers, Locate, Drone, Warning, Navigate, External, Refresh, CloudOff }

@Composable
fun Icon(icon: AppIcon, color: Color, size: Dp = 24.dp, strokeWidth: Float = 2f, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val u = this.size.minDimension / 24f
        val stroke = Stroke(width = strokeWidth * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun path(block: Path.() -> Unit) = drawPath(Path().apply(block), color, style = stroke)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(color, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), stroke.width, StrokeCap.Round)
        fun circle(cx: Float, cy: Float, r: Float, fill: Boolean = false) =
            drawCircle(color, r * u, Offset(cx * u, cy * u), style = if (fill) androidx.compose.ui.graphics.drawscope.Fill else stroke)
        when (icon) {
            AppIcon.Plus -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
            AppIcon.Minus -> line(5f, 12f, 19f, 12f)
            AppIcon.Layers -> {
                path { moveTo(12 * u, 3 * u); lineTo(2 * u, 8 * u); lineTo(12 * u, 13 * u); lineTo(22 * u, 8 * u); close() }
                path { moveTo(2 * u, 13 * u); lineTo(12 * u, 18 * u); lineTo(22 * u, 13 * u) }
                path { moveTo(2 * u, 17.5f * u); lineTo(12 * u, 22.5f * u); lineTo(22 * u, 17.5f * u) }
            }
            AppIcon.Locate -> {
                circle(12f, 12f, 7f); circle(12f, 12f, 2.5f, fill = true)
                line(12f, 1.5f, 12f, 5f); line(12f, 19f, 12f, 22.5f); line(1.5f, 12f, 5f, 12f); line(19f, 12f, 22.5f, 12f)
            }
            AppIcon.Drone -> {
                drawRoundRect(color, Offset(7.5f * u, 11 * u), Size(9 * u, 4.5f * u), CornerRadius(1.5f * u, 1.5f * u), style = stroke)
                line(7.5f, 12.5f, 4f, 12.5f); line(16.5f, 12.5f, 20f, 12.5f)
                line(4f, 12.5f, 4f, 9f); line(20f, 12.5f, 20f, 9f)
                line(1f, 8.5f, 7f, 8.5f); line(17f, 8.5f, 23f, 8.5f)
                line(9.5f, 15.5f, 8f, 19f); line(14.5f, 15.5f, 16f, 19f)
            }
            AppIcon.Warning -> {
                path { moveTo(12 * u, 3 * u); lineTo(2 * u, 20 * u); lineTo(22 * u, 20 * u); close() }
                line(12f, 10f, 12f, 14f); circle(12f, 17f, 0.6f, fill = true)
            }
            AppIcon.Navigate -> path { moveTo(3 * u, 11 * u); lineTo(21 * u, 3 * u); lineTo(13 * u, 21 * u); lineTo(11 * u, 13 * u); close() }
            AppIcon.External -> {
                path { moveTo(14 * u, 4 * u); lineTo(20 * u, 4 * u); lineTo(20 * u, 10 * u) }
                line(20f, 4f, 11f, 13f)
                path { moveTo(18 * u, 14 * u); lineTo(18 * u, 20 * u); lineTo(4 * u, 20 * u); lineTo(4 * u, 6 * u); lineTo(10 * u, 6 * u) }
            }
            AppIcon.Refresh -> {
                drawArc(color, 20f, 300f, false, Offset(4 * u, 4 * u), Size(16 * u, 16 * u), style = stroke)
                path { moveTo(20 * u, 4 * u); lineTo(20 * u, 10 * u); lineTo(14 * u, 10 * u) }
            }
            AppIcon.CloudOff -> {
                line(3f, 3f, 21f, 21f)
                path { moveTo(9.5f * u, 6.2f * u); cubicTo(12 * u, 5 * u, 16.5f * u, 6 * u, 17.7f * u, 10 * u); lineTo(18 * u, 10 * u); cubicTo(21 * u, 10 * u, 22 * u, 15 * u, 20.6f * u, 17 * u) }
                path { moveTo(17 * u, 18 * u); lineTo(7 * u, 18 * u); cubicTo(2 * u, 18 * u, 1.5f * u, 10 * u, 5.4f * u, 8.3f * u) }
            }
        }
    }
}

