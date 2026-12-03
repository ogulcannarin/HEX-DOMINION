package com.hexdominion.game.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.hex.HexGrid
import com.hexdominion.game.core.hex.HexMath
import com.hexdominion.game.ui.theme.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val origin = HexCoordinate(0, 0)
private val emblemGrid = HexGrid.radius(3).coordinates.filter { it.distance(origin) > 1 }
    .map { it to HexMath.toPixel(it) }

@Composable
fun Emblem(motion: Boolean, modifier: Modifier = Modifier, accent: Color = Blue, victory: Boolean = false) {
    val phase: State<Float> = if (motion) {
        rememberInfiniteTransition(label = "emblem").animateFloat(
            0f, (2 * PI).toFloat(), infiniteRepeatable(tween(6200, easing = LinearEasing)), label = "pulse"
        )
    } else remember { mutableFloatStateOf(0f) }

    Box(modifier.drawWithCache {
        val radius = (minOf(size.height, size.width) / 12.3f).coerceAtLeast(0.01f)
        val center = Offset(size.width / 2, size.height / 2)
        val halo = Brush.radialGradient(listOf(accent.copy(alpha = 0.26f), Color.Transparent), center, radius * 7.2f)
        val metal = Brush.linearGradient(listOf(PanelRaised, Night, Panel),
            center - Offset(radius, radius), center + Offset(radius, radius))
        val gridPaths = emblemGrid.map { (hex, point) ->
            val position = center + Offset(point.x.toFloat() * radius, point.y.toFloat() * radius)
            hexPath(position, radius * 0.91f) to (hex.q * 0.44f - hex.distance(origin) * 0.95f)
        }
        val framePath = hexPath(center, radius * 2.08f)
        val perimeter = hexPath(center, radius * 2.49f)
        val inner = hexPath(center, radius * 1.83f)
        val mark = if (victory) polygon(center, radius,
            -1.03f, -.39f, -.55f, -.1f, 0f, -.76f, .55f, -.1f, 1.03f, -.39f, .77f, .65f, -.77f, .65f
        ) else polygon(center, radius,
            -.98f, -.64f, -.59f, -.9f, -.59f, -.24f, .59f, -.24f, .59f, -.9f, .98f, -.64f,
            .98f, .68f, .59f, .91f, .59f, .16f, -.59f, .16f, -.59f, .91f, -.98f, .68f
        )
        val sparks = List(18) { index ->
            val angle = (index * 2.399963).toFloat()
            Offset(cos(angle), sin(angle))
        }

        onDrawBehind {
            val time = phase.value
            drawCircle(halo, radius * 7.2f, center)
            for ((path, offset) in gridPaths) {
                val light = (sin(time + offset) + 1f) * 0.5f
                drawPath(path, accent.copy(alpha = 0.022f + light * 0.073f))
                drawPath(path, accent.copy(alpha = 0.12f + light * 0.27f), style = Stroke(radius * 0.035f))
            }
            drawPath(perimeter, accent.copy(alpha = 0.39f), style = Stroke(radius * 0.025f))
            drawPath(framePath, metal)
            drawPath(framePath, accent.copy(alpha = 0.28f), style = Stroke(radius * 0.26f))
            drawPath(framePath, accent, style = Stroke(radius * 0.062f))
            drawPath(inner, accent.copy(alpha = 0.36f), style = Stroke(radius * 0.032f))
            drawPath(mark, if (victory) Gold else Ink)
            if (victory) {
                drawCircle(Ink, radius * 0.085f, center + Offset(0f, radius * 0.32f))
                if (motion) for ((index, direction) in sparks.withIndex()) {
                    val glow = (sin(time + index * 0.73f) + 1f) * 0.5f
                    val point = center + direction * (radius * (2.62f + (index % 4) * 0.45f + glow * 0.42f))
                    drawCircle(Gold.copy(alpha = glow * 0.72f), radius * (0.025f + (index % 3) * 0.024f), point)
                }
            }
        }
    })
}

private fun polygon(center: Offset, scale: Float, vararg points: Float) = Path().apply {
    moveTo(center.x + points[0] * scale, center.y + points[1] * scale)
    for (i in 2 until points.size step 2) lineTo(center.x + points[i] * scale, center.y + points[i + 1] * scale)
    close()
}

enum class MenuSymbol { PLAY, MATCH, GUIDE, SETTINGS, REPLAY, CAMPAIGN, ENDLESS, DAILY, SURVIVAL }

@Composable
fun MenuIcon(symbol: MenuSymbol, color: Color, modifier: Modifier) {
    Box(modifier.drawWithCache {
        val center = Offset(size.width / 2, size.height / 2)
        val unit = size.minDimension / 2f
        val path = when (symbol) {
            MenuSymbol.PLAY -> polygon(center, unit, -.43f, -.65f, .62f, 0f, -.43f, .65f)
            MenuSymbol.MATCH -> hexPath(center, unit * .74f)
            MenuSymbol.CAMPAIGN -> polygon(center, unit, -.72f, -.43f, -.35f, -.16f, 0f, -.68f,
                .35f, -.16f, .72f, -.43f, .51f, .55f, -.51f, .55f)
            MenuSymbol.SURVIVAL -> polygon(center, unit, 0f, -.77f, .65f, -.49f, .55f, .24f,
                0f, .72f, -.55f, .24f, -.65f, -.49f)
            else -> null
        }
        onDrawBehind {
            val stroke = unit * .17f
            when (symbol) {
                MenuSymbol.PLAY -> drawPath(checkNotNull(path), color)
                MenuSymbol.MATCH -> {
                    drawPath(checkNotNull(path), color, style = Stroke(stroke))
                    drawLine(color, center - Offset(unit * .29f, 0f), center + Offset(unit * .29f, 0f), stroke)
                    drawLine(color, center - Offset(0f, unit * .29f), center + Offset(0f, unit * .29f), stroke)
                }
                MenuSymbol.CAMPAIGN -> drawPath(checkNotNull(path), color)
                MenuSymbol.SURVIVAL -> {
                    drawPath(checkNotNull(path), color, style = Stroke(stroke))
                    drawLine(color, center - Offset(unit * .24f, 0f), center + Offset(unit * .24f, 0f), stroke)
                }
                MenuSymbol.ENDLESS -> {
                    val left = Offset(unit * .36f, 0f)
                    drawCircle(color, unit * .37f, center - left, style = Stroke(stroke))
                    drawCircle(color, unit * .37f, center + left, style = Stroke(stroke))
                }
                MenuSymbol.DAILY -> {
                    val corner = androidx.compose.ui.geometry.CornerRadius(unit * .16f)
                    val top = center - Offset(unit * .65f, unit * .58f)
                    drawRoundRect(color, top, androidx.compose.ui.geometry.Size(unit * 1.3f, unit * 1.16f),
                        corner, style = Stroke(stroke))
                    drawLine(color, top + Offset(0f, unit * .4f), top + Offset(unit * 1.3f, unit * .4f), stroke)
                    drawCircle(color, unit * .13f, center + Offset(0f, unit * .18f))
                }
                MenuSymbol.GUIDE -> {
                    drawCircle(color, unit * .73f, style = Stroke(stroke))
                    drawLine(color, center - Offset(0f, unit * .06f), center + Offset(0f, unit * .38f), stroke, StrokeCap.Round)
                    drawCircle(color, stroke * .58f, center - Offset(0f, unit * .32f))
                }
                MenuSymbol.SETTINGS -> {
                    for (index in -1..1) {
                        val y = center.y + index * unit * .43f
                        drawLine(color, Offset(center.x - unit * .67f, y), Offset(center.x + unit * .67f, y), stroke, StrokeCap.Round)
                        drawCircle(color, unit * .14f, Offset(center.x + (index % 2) * unit * .31f, y))
                    }
                }
                MenuSymbol.REPLAY -> {
                    val diameter = unit * 1.35f
                    drawArc(color, -88f, 285f, false, center - Offset(diameter / 2, diameter / 2),
                        androidx.compose.ui.geometry.Size(diameter, diameter), style = Stroke(stroke, cap = StrokeCap.Round))
                    drawLine(color, center + Offset(-unit * .65f, -unit * .12f), center + Offset(-unit * .88f, unit * .17f), stroke)
                }
            }
        }
    })
}
