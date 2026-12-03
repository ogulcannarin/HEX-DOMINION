package com.hexdominion.game.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as BitmapCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.hex.HexLayout
import com.hexdominion.game.core.model.*
import com.hexdominion.game.ui.animation.Motion
import com.hexdominion.game.ui.animation.MoveAnimation
import com.hexdominion.game.ui.theme.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.delay

private data class TileShape(
    val coordinate: HexCoordinate, val center: Offset, val path: Path, val surface: Path,
    val shadow: Path, val sheen: Brush, val glyph: Path?, val detail: Path?,
    val edges: List<TileEdge>
)

/** One side of a tile, inset so neighbouring borders sit side by side instead of overlapping. */
private class TileEdge(val neighbor: HexCoordinate, val start: Offset, val end: Offset)

// Pointy-top edge i runs from corner i to i + 1; these are the neighbours across each edge.
private val edgeNeighbors = listOf(
    HexCoordinate(1, -1), HexCoordinate(1, 0), HexCoordinate(0, 1),
    HexCoordinate(-1, 1), HexCoordinate(-1, 0), HexCoordinate(0, -1)
)

private fun tileEdges(hex: HexCoordinate, center: Offset, radius: Float): List<TileEdge> {
    val corners = (0..5).map { index ->
        val angle = (index * 60 - 90) * PI / 180
        center + Offset(cos(angle).toFloat() * radius, sin(angle).toFloat() * radius)
    }
    return edgeNeighbors.mapIndexed { index, step ->
        TileEdge(HexCoordinate(hex.q + step.q, hex.r + step.r), corners[index], corners[(index + 1) % 6])
    }
}
private class TileLayer { var recorded = false }

@Composable
fun HexBoard(
    game: GameState,
    selected: HexCoordinate?,
    candidates: Map<HexCoordinate, Int>,
    enabled: Boolean,
    reducedMotion: Boolean,
    animation: MoveAnimation?,
    onSelect: (HexCoordinate) -> Unit,
    modifier: Modifier = Modifier,
    powerTargets: Set<HexCoordinate> = emptySet(),
    motionActive: Boolean = true,
    missionTargets: Set<HexCoordinate> = emptySet(),
    siegePreview: Set<HexCoordinate> = emptySet(),
    cutPreview: Set<HexCoordinate> = emptySet(),
    threats: Set<HexCoordinate> = emptySet()
) {
    var dimensions by remember { mutableStateOf(IntSize.Zero) }
    val layout = remember(dimensions, game.grid) {
        HexLayout.fit(game.grid, dimensions.width.toDouble(), dimensions.height.toDouble())
    }
    val radius = layout.size.toFloat()
    val shapes = remember(layout, game.grid) {
        game.grid.coordinates.map {
            val pixel = layout.center(it)
            val center = Offset(pixel.x.toFloat(), pixel.y.toFloat())
            val terrain = game.cells.getValue(it).terrain
            TileShape(it, center, hexPath(center, radius * 0.942f), hexPath(center, radius * 0.82f),
                hexPath(center + Offset(0f, radius * 0.082f), radius * 0.947f),
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.19f), Color.Transparent, Color.Black.copy(alpha = 0.27f)),
                    center - Offset(radius * 0.4f, radius), center + Offset(radius * 0.65f, radius)
                ),
                terrainPath(terrain, center, if (terrain == Terrain.CAPITAL) radius * 1.2f else radius),
                terrainDetail(terrain, center, radius), tileEdges(it, center, radius * 0.885f))
        }
    }
    val activeAnimation = animation
    val events = remember(activeAnimation) { activeAnimation?.captures.orEmpty().associateBy { it.before.coordinate } }
    val particles = remember(activeAnimation) {
        activeAnimation?.captures.orEmpty().takeIf { it.isNotEmpty() }?.let { captures ->
            val partition = (captures.size + 5) / 6
            captures.filterIndexed { index, _ -> index % partition == 0 }.take(6).map { it.before.coordinate }.toSet()
        }.orEmpty()
    }
    val time = remember(activeAnimation?.id) { Animatable(0f) }
    LaunchedEffect(activeAnimation, motionActive, reducedMotion) {
        if (activeAnimation != null && motionActive && time.value < activeAnimation.duration) {
            val target = activeAnimation.duration.toFloat()
            val remaining = ((1f - time.value / target) * activeAnimation.visualDuration(reducedMotion))
                .toInt().coerceAtLeast(1)
            time.animateTo(target, tween(remaining, easing = LinearEasing))
        }
    }
    val crystal = remember { mutableFloatStateOf(0.55f) }
    LaunchedEffect(motionActive, reducedMotion, game.grid) {
        if (motionActive && !reducedMotion) {
            val start = kotlin.time.TimeSource.Monotonic.markNow()
            while (true) {
                crystal.floatValue = 0.55f + 0.15f * sin(start.elapsedNow().inWholeNanoseconds / 670_000_000.0).toFloat()
                delay(108)
            }
        }
    }
    val selection = key(selected) {
        val selectedOpacity = remember { Animatable(if (reducedMotion) 1f else 0f) }
        LaunchedEffect(selected, reducedMotion) {
            if (reducedMotion) selectedOpacity.snapTo(1f)
            else selectedOpacity.animateTo(1f, tween(Motion.selection))
        }
        selectedOpacity
    }
    val currentSelect by rememberUpdatedState(onSelect)
    val available = game.energyOf(Owner.PLAYER)
    val isolated = remember(game) {
        if (game.options == null) emptySet() else game.cells.values.filter {
            it.owner != Owner.NEUTRAL && it.coordinate !in game.supplied(it.owner)
        }.mapTo(mutableSetOf(), HexCell::coordinate)
    }
    val effects = remember(game.tactics) { game.tactics.effects.groupBy { it.target } }
    val dash = remember(radius) {
        PathEffect.dashPathEffect(floatArrayOf(radius * 0.22f, radius * 0.13f))
    }
    val dynamicTiles = remember(shapes, activeAnimation, selected) {
        val moving = activeAnimation?.let {
            events.keys + it.neutralized.keys + it.encirclingTiles + it.shieldedHits
        }.orEmpty() + listOfNotNull(selected)
        shapes.filter { it.coordinate in moving }
    }
    val fixedTiles = remember(shapes, dynamicTiles) { shapes - dynamicTiles.toSet() }
    val shapeAt = remember(shapes) { shapes.associateBy { it.coordinate } }
    val capital = game.capitals[Owner.PLAYER]
    val energyTiles = remember(shapes, game.grid) {
        shapes.filter { game.cells.getValue(it.coordinate).terrain == Terrain.ENERGY }
    }
    val tileBitmap = remember(dimensions) {
        dimensions.takeIf { it.width > 0 && it.height > 0 }?.let { ImageBitmap(it.width, it.height) }
    }
    val bitmapScope = remember { CanvasDrawScope() }
    val cached = remember(fixedTiles, dimensions, game.cells, candidates, effects, isolated, powerTargets, available, missionTargets) {
        TileLayer()
    }
    val accessible = remember(candidates, powerTargets, game.cells, game.options, enabled, selected) {
        val targets = if (powerTargets.isNotEmpty()) powerTargets.toList() else candidates.keys.toList() +
            if (game.options != null) game.cells.values.filter { it.owner == Owner.PLAYER }.map(HexCell::coordinate)
            else emptyList()
        if (!enabled || targets.isEmpty()) emptyList() else {
            val current = selected?.let(targets::indexOf) ?: -1
            listOf(
                CustomAccessibilityAction(if (game.options == null) "Sonraki fetih hedefi" else "Sonraki bölge") {
                    currentSelect(targets[(current + 1) % targets.size])
                    true
                },
                CustomAccessibilityAction(if (game.options == null) "Önceki fetih hedefi" else "Önceki bölge") {
                    currentSelect(targets[if (current < 1) targets.lastIndex else current - 1])
                    true
                }
            )
        }
    }

    Canvas(modifier
        .onSizeChanged { dimensions = it }
        .pointerInput(layout, game.grid, enabled) {
            if (enabled) detectTapGestures { position ->
                layout.hit(position.x.toDouble(), position.y.toDouble(), game.grid)?.let(currentSelect)
            }
        }
        .semantics {
            contentDescription = "Altıgen harita"
            customActions = accessible
        }) {
        val elapsed = time.value
        val running = activeAnimation != null && elapsed < activeAnimation.duration
        val shake = if (!reducedMotion && running && activeAnimation.hasCapital && elapsed < 380f)
            sin(elapsed * 0.071f) * (1 - elapsed / 380f) * radius * 0.16f else 0f
        val crystalGlow = if (reducedMotion) 0.55f else crystal.floatValue
        fun DrawScope.paintTile(shape: TileShape, moving: Boolean) {
                val cell = game.cells.getValue(shape.coordinate)
                val active = moving && running
                val event = if (active) events[shape.coordinate] else null
                val previous = if (active) event?.before ?: activeAnimation?.neutralized?.get(shape.coordinate) else null
                val local = elapsed - (activeAnimation?.waveStart(event?.wave ?: 0) ?: 0f)
                val colorTime = (local / Motion.color).coerceIn(0f, 1f)
                val bounceTime = (local / Motion.bounce).coerceIn(0f, 1f)
                val bounce = if (event == null || reducedMotion) 1f else 1f + sin(PI.toFloat() * bounceTime) * 0.14f
                val neutralFade = ((elapsed - 155f) / 360f).coerceIn(0f, 1f)
                val mix = if (event == null) neutralFade else colorTime
                val color = if (previous == null) fill(cell) else lerp(fill(previous), fill(cell), mix)
                val outline = if (previous == null) edge(cell) else lerp(edge(previous), edge(cell), mix)
                val pulseLength = when {
                    cell.terrain == Terrain.CAPITAL -> Motion.capital
                    event != null && event.wave > 0 -> 315
                    else -> 320
                }
                val pulse = (local / pulseLength).coerceIn(0f, 1f)
                val cost = candidates[cell.coordinate]
                drawPath(shape.shadow, Color.Black.copy(alpha = 0.38f))
                scale(bounce, shape.center) {
                    if (cell.terrain == Terrain.ENERGY) {
                        drawPath(shape.path, Mint.copy(alpha = 0.10f), style = Stroke(radius * 0.13f))
                    }
                    drawPath(shape.path, lerp(color, Night, 0.23f))
                    drawPath(shape.surface, color)
                    drawPath(shape.surface, shape.sheen)
                    if (event != null && colorTime in 0.001f..0.999f && !reducedMotion) {
                        clipPath(shape.surface) {
                            drawCircle(fill(cell).copy(alpha = 0.74f * (1f - colorTime)),
                                radius * colorTime * 1.38f, shape.center)
                        }
                    }
                    if (cell.coordinate in isolated) {
                        drawPath(shape.path, outline, style = Stroke(radius * 0.1f, pathEffect = dash))
                        drawCircle(Night.copy(alpha = 0.64f), radius * 0.13f, shape.center + Offset(0f, -radius * 0.61f))
                        drawLine(Ink.copy(alpha = 0.78f), shape.center + Offset(-radius * 0.07f, -radius * 0.54f),
                            shape.center + Offset(radius * 0.07f, -radius * 0.68f), radius * 0.035f)
                    } else if (cell.owner == Owner.NEUTRAL) {
                        drawPath(shape.path, outline, style = Stroke(max(1f, radius * 0.045f)))
                    } else {
                        // Territory reads as one nation: faint seams inside, a bold line where it meets anyone else.
                        drawPath(shape.path, outline.copy(alpha = 0.2f), style = Stroke(max(1f, radius * 0.03f)))
                        for (edge in shape.edges) {
                            if (game.cells[edge.neighbor]?.owner == cell.owner) continue
                            drawLine(outline, edge.start, edge.end, radius * 0.085f, cap = StrokeCap.Round)
                        }
                    }
                    if (cost != null) {
                        val accent = if (cost <= available) Blue else Red
                        drawPath(shape.path, accent.copy(alpha = 0.73f), style = Stroke(radius * 0.061f))
                        drawCircle(accent, radius * 0.048f, shape.center + Offset(0f, radius * 0.63f))
                    }
                    if (event?.before?.terrain == Terrain.CAPITAL && !reducedMotion && local in 0f..420f) {
                        val crest = (local / 420f).coerceIn(0f, 1f)
                        scale(1f + 0.40f * sin(PI.toFloat() * crest), shape.center) {
                            drawTerrain(cell, shape, radius)
                        }
                        drawPath(shape.surface, Gold.copy(alpha = (1f - crest) * 0.33f))
                    } else drawTerrain(cell, shape, radius)
                    drawSigil(if (mix < 0.45f && previous != null) previous.owner else cell.owner,
                        shape.center + Offset(0f, -radius * 0.61f), radius * 0.105f)
                    if (cell.level > 1) {
                        for (pip in 0 until cell.level - 1) {
                            drawCircle(Gold, radius * 0.06f, shape.center +
                                Offset((pip - (cell.level - 2) * 0.5f) * radius * 0.23f, radius * 0.51f))
                        }
                    }
                    effects[cell.coordinate]?.forEach { modifier ->
                        val direction = if (modifier.power == Power.SHIELD) -1f else 1f
                        drawCircle(modifier.power.accent, radius * 0.09f,
                            shape.center + Offset(direction * radius * 0.41f, -radius * 0.38f))
                    }
                    if (cell.coordinate in powerTargets) {
                        drawPath(shape.path, Gold.copy(alpha = 0.82f), style = Stroke(radius * 0.09f))
                    }
                    if (cell.coordinate in missionTargets && cell.owner != Owner.PLAYER) {
                        drawPath(shape.surface, Gold.copy(alpha = 0.72f), style = Stroke(radius * 0.052f))
                    }
                    if (active && shape.coordinate in activeAnimation.encirclingTiles && elapsed < 390f) {
                        drawPath(shape.path, Gold.copy(alpha = (1 - elapsed / 390f) * 0.88f),
                            style = Stroke(radius * 0.095f))
                    }
                    if (event != null && event.wave > 0 && local < 0f) {
                        drawPath(shape.surface, Gold.copy(alpha = 0.13f))
                    }
                    if (active && shape.coordinate in activeAnimation.shieldedHits && local in 0f..235f) {
                        drawPath(shape.path, Blue.copy(alpha = (1f - local / 235f) * 0.8f), style = Stroke(radius * 0.13f))
                    }
                    if (cell.coordinate == selected) {
                        val accent = if (cost != null && cost > available) Red else Ink
                        drawPath(shape.path, accent.copy(alpha = selection.value), style = Stroke(radius * 0.09f))
                    }
                }
                if (event != null && pulse > 0f && pulse < 1f) {
                    val colorAccent = if (cell.terrain == Terrain.CAPITAL) Gold
                        else if (event.wave > 0) Mint else event.owner.accent()
                    scale(1f + pulse * 0.48f, shape.center) {
                        drawPath(shape.path, colorAccent.copy(alpha = (1f - pulse) * 0.86f),
                            style = Stroke(radius * 0.12f))
                    }
                    if (!reducedMotion && shape.coordinate in particles) {
                        drawBurst(shape.center, radius, pulse, colorAccent, event.before.terrain == Terrain.CAPITAL)
                    }
                }
        }
        if (tileBitmap != null && !cached.recorded) {
            bitmapScope.draw(this, layoutDirection, BitmapCanvas(tileBitmap), size) {
                drawRect(Color.Transparent, blendMode = BlendMode.Clear)
                for (shape in fixedTiles) paintTile(shape, moving = false)
            }
            cached.recorded = true
        }
        translate(left = shake) {
            if (tileBitmap != null) drawImage(tileBitmap)
            for (shape in dynamicTiles) paintTile(shape, moving = true)
            for (shape in energyTiles) {
                drawCircle(Mint.copy(alpha = crystalGlow * 0.21f), radius * 0.21f, shape.center)
                drawCircle(Ink.copy(alpha = crystalGlow * 0.7f), radius * 0.046f, shape.center)
            }
            // Forecast layers: drawn live so they can pulse without invalidating the cached tiles.
            val beat = (crystalGlow - 0.4f) / 0.3f
            if (!running) {
                for (hex in threats) {
                    val shape = shapeAt[hex] ?: continue
                    val home = hex == capital
                    drawPath(shape.surface, Red.copy(alpha = (if (home) 0.16f else 0.08f) + 0.10f * beat))
                    drawPath(shape.surface, Red.copy(alpha = 0.55f + 0.3f * beat), style = Stroke(radius * if (home) 0.11f else 0.06f))
                    if (home) scale(1.08f + 0.06f * beat, shape.center) {
                        drawPath(shape.path, Red.copy(alpha = 0.35f + 0.35f * beat), style = Stroke(radius * 0.07f))
                    }
                }
                for (hex in siegePreview) {
                    val shape = shapeAt[hex] ?: continue
                    drawPath(shape.surface, Gold.copy(alpha = 0.20f + 0.12f * beat))
                    drawPath(shape.surface, Gold.copy(alpha = 0.85f), style = Stroke(radius * 0.06f, pathEffect = dash))
                    drawCircle(Gold.copy(alpha = 0.9f), radius * 0.07f, shape.center + Offset(0f, radius * 0.5f))
                }
                for (hex in cutPreview) {
                    val shape = shapeAt[hex] ?: continue
                    drawPath(shape.path, Mint.copy(alpha = 0.6f + 0.3f * beat), style = Stroke(radius * 0.08f, pathEffect = dash))
                    val mark = shape.center + Offset(radius * 0.42f, -radius * 0.42f)
                    drawLine(Mint, mark - Offset(radius * 0.11f, -radius * 0.11f), mark + Offset(radius * 0.11f, -radius * 0.11f), radius * 0.05f)
                    drawLine(Mint, mark - Offset(radius * 0.11f, radius * 0.11f), mark + Offset(radius * 0.11f, radius * 0.11f), radius * 0.05f)
                }
            }
            if (running) {
                val hex = activeAnimation.power?.let { it.target ?: game.capitals[it.owner] } ?: activeAnimation.upgrade
                if (hex != null) {
                    val pixel = layout.center(hex)
                    drawStrategyEffect(activeAnimation.power?.power, Offset(pixel.x.toFloat(), pixel.y.toFloat()),
                        radius, elapsed / activeAnimation.duration, reducedMotion)
                }
            }
        }
    }
}

private fun DrawScope.drawStrategyEffect(power: Power?, anchor: Offset, radius: Float, progress: Float, reduced: Boolean) {
    val accent = power?.accent ?: Gold
    val fade = 1 - progress
    if (reduced) {
        drawPath(hexPath(anchor, radius * 1.01f), accent.copy(alpha = fade * 0.7f), style = Stroke(radius * 0.075f))
        return
    }
    when (power) {
        Power.BLITZ -> repeat(2) { index ->
            val x = anchor.x + (progress * 2.2f - 1.1f - index * 0.47f) * radius
            val bolt = Path().apply {
                moveTo(x - radius * 0.7f, anchor.y + radius * 0.6f)
                lineTo(x - radius * 0.2f, anchor.y + radius * 0.08f)
                lineTo(x + radius * 0.11f, anchor.y + radius * 0.15f)
                lineTo(x + radius * 0.63f, anchor.y - radius * 0.63f)
            }
            drawPath(bolt, Blue.copy(alpha = fade * 0.44f), style = Stroke(radius * 0.22f))
            drawPath(bolt, Ink.copy(alpha = fade), style = Stroke(radius * 0.075f))
        }
        Power.SHIELD -> {
            val ring = hexPath(anchor, radius * (0.8f + progress * 0.65f))
            drawPath(ring, accent.copy(alpha = fade * 0.24f))
            drawPath(ring, accent.copy(alpha = fade), style = Stroke(radius * 0.10f))
        }
        Power.SABOTAGE -> repeat(6) { index ->
            val angle = (index * PI / 3).toFloat()
            val direction = Offset(cos(angle), sin(angle))
            val offset = anchor + direction * (radius * (0.17f + progress * 0.9f))
            drawLine(accent.copy(alpha = fade), offset, offset + direction * (radius * 0.24f), radius * 0.07f)
            if (index < 3 && progress < 0.51f) {
                val stripe = anchor + Offset((index - 1) * radius * 0.18f, (index - 1) * radius * 0.27f)
                drawLine(accent.copy(alpha = fade * 0.7f), stripe - Offset(radius * 0.56f, 0f),
                    stripe + Offset(radius * 0.55f, 0f), radius * 0.042f)
            }
        }
        Power.OVERCHARGE -> repeat(10) { index ->
            val p = (progress * 1.4f - index * 0.04f).coerceIn(0f, 1f)
            if (p > 0f && p < 1f) {
                val landing = Offset(size.width * (0.44f + index * 0.023f), 0f)
                val location = anchor + (landing - anchor) * p +
                    Offset(sin(p * PI.toFloat()) * radius * (index - 4.5f) * 0.21f, 0f)
                drawCircle(Gold.copy(alpha = (1 - p) * 0.88f), radius * (0.09f + (index % 3) * 0.02f), location)
            }
        }
        null -> drawPath(hexPath(anchor, radius * (0.6f + progress * 0.53f)), accent.copy(alpha = fade),
            style = Stroke(radius * 0.08f))
    }
}

private fun DrawScope.drawBurst(center: Offset, radius: Float, progress: Float, accent: Color, capital: Boolean) {
    val fade = (1f - progress) * 0.78f
    repeat(Motion.particles / 6) { index ->
        val angle = (PI * (index * 0.5 + 0.16)).toFloat()
        val length = radius * (0.28f + progress * if (capital) 1.54f else 0.98f)
        val offset = center + Offset(cos(angle) * length, sin(angle) * length)
        val particle = radius * (0.1f + if (capital) 0.045f else 0f) * (1 - progress * 0.6f)
        drawRect(accent.copy(alpha = fade), offset - Offset(particle / 2, particle / 2), Size(particle, particle))
    }
}

private fun DrawScope.drawSigil(owner: Owner, center: Offset, size: Float) {
    val color = Ink.copy(alpha = 0.86f)
    val stroke = size * 0.32f
    when (owner) {
        Owner.PLAYER -> {
            drawLine(color, center + Offset(-size, 0f), center + Offset(size, 0f), stroke)
            drawLine(color, center + Offset(-size, size * 0.6f), center + Offset(size, size * 0.6f), stroke)
        }
        Owner.ENEMY_RED -> {
            val a = center + Offset(0f, -size)
            val b = center + Offset(-size, size * 0.6f)
            val c = center + Offset(size, size * 0.6f)
            drawLine(color, a, b, stroke)
            drawLine(color, b, c, stroke)
            drawLine(color, c, a, stroke)
        }
        Owner.ENEMY_YELLOW -> drawCircle(color, size * 0.75f, center, style = Stroke(stroke))
        Owner.ENEMY_PURPLE -> {
            drawLine(color, center - Offset(size, 0f), center + Offset(size, 0f), stroke)
            drawLine(color, center - Offset(0f, size), center + Offset(0f, size), stroke)
        }
        Owner.NEUTRAL -> Unit
    }
}

internal fun hexPath(center: Offset, radius: Float): Path = Path().apply {
    for (index in 0..5) {
        val angle = (index * 60 - 90) * PI / 180
        val x = center.x + cos(angle).toFloat() * radius
        val y = center.y + sin(angle).toFloat() * radius
        if (index == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun fill(cell: HexCell) = when (cell.owner) {
    Owner.PLAYER -> Color(0xFF235DB7)
    Owner.ENEMY_RED -> Color(0xFFA33551)
    Owner.ENEMY_YELLOW -> Color(0xFF80612B)
    Owner.ENEMY_PURPLE -> Color(0xFF684293)
    Owner.NEUTRAL -> when (cell.terrain) {
        Terrain.MOUNTAIN -> Color(0xFF17243A)
        Terrain.ENERGY -> Color(0xFF1D474C)
        Terrain.CASTLE -> Color(0xFF524536)
        Terrain.FOREST -> Color(0xFF304B50)
        else -> Color(0xFF3D4A60)
    }
}

private fun edge(cell: HexCell): Color {
    return when {
        cell.owner != Owner.NEUTRAL -> cell.owner.accent().copy(alpha = 0.84f)
        cell.terrain == Terrain.ENERGY -> Mint.copy(alpha = 0.76f)
        cell.terrain == Terrain.CASTLE -> Gold.copy(alpha = 0.74f)
        else -> Color(0xFF536580)
    }
}

private fun DrawScope.drawTerrain(cell: HexCell, tile: TileShape, radius: Float) {
    val symbol = when (cell.terrain) {
        Terrain.CAPITAL -> Ink
        Terrain.CASTLE -> Gold
        Terrain.ENERGY -> Mint
        Terrain.MOUNTAIN -> Muted.copy(alpha = 0.55f)
        Terrain.FOREST -> if (cell.owner == Owner.NEUTRAL) Color(0xFF9DCCC0) else Ink.copy(alpha = 0.8f)
        Terrain.PLAIN -> Ink.copy(alpha = if (cell.owner == Owner.NEUTRAL) 0.29f else 0.6f)
    }
    val glyph = tile.glyph
    if (glyph == null) drawCircle(symbol, radius * 0.115f, tile.center)
    else drawPath(glyph, symbol)
    tile.detail?.let { drawPath(it, Ink.copy(alpha = if (cell.terrain == Terrain.MOUNTAIN) 0.34f else 0.62f)) }
    if (cell.terrain == Terrain.CASTLE) {
        drawCircle(fill(cell), radius * 0.10f, tile.center + Offset(0f, radius * 0.22f))
    }
}

private fun terrainDetail(terrain: Terrain, center: Offset, radius: Float): Path? {
    val points = when (terrain) {
        Terrain.MOUNTAIN -> floatArrayOf(-.25f, -.04f, -.13f, -.28f, -.014f, -.08f, -.115f, -.125f,
            .12f, -.19f, .22f, -.35f, .34f, -.115f, .24f, -.172f)
        Terrain.CAPITAL -> floatArrayOf(-.10f, .02f, 0f, -.18f, .10f, .02f, 0f, .19f)
        Terrain.ENERGY -> floatArrayOf(-.08f, -.03f, .03f, -.23f, .03f, -.01f, -.03f, .14f)
        else -> return null
    }
    return Path().apply {
        moveTo(center.x + points[0] * radius, center.y + points[1] * radius)
        for (index in 2 until points.size step 2) lineTo(center.x + points[index] * radius, center.y + points[index + 1] * radius)
        close()
    }
}

private fun terrainPath(terrain: Terrain, center: Offset, radius: Float): Path? {
    val points = when (terrain) {
        Terrain.CAPITAL -> floatArrayOf(-.46f,-.22f, -.21f,-.03f, 0f,-.39f, .21f,-.03f, .46f,-.22f, .36f,.27f, -.36f,.27f)
        Terrain.CASTLE -> floatArrayOf(-.38f,-.31f, -.22f,-.31f, -.22f,-.13f, -.08f,-.13f,
            -.08f,-.31f, .08f,-.31f, .08f,-.13f, .22f,-.13f, .22f,-.31f, .38f,-.31f, .38f,.29f, -.38f,.29f)
        Terrain.ENERGY -> floatArrayOf(.03f,-.45f, -.29f,.06f, -.05f,.06f, -.13f,.43f, .31f,-.12f, .05f,-.12f, .16f,-.45f)
        Terrain.MOUNTAIN -> floatArrayOf(-.47f,.28f, -.13f,-.28f, .03f,-.03f, .22f,-.35f, .54f,.28f)
        Terrain.FOREST -> floatArrayOf(0f,-.41f, .31f,.04f, .18f,.04f, .38f,.27f,
            .07f,.27f, .07f,.4f, -.07f,.4f, -.07f,.27f, -.38f,.27f, -.18f,.04f, -.31f,.04f)
        Terrain.PLAIN -> return null
    }
    return Path().apply {
        moveTo(center.x + points[0] * radius, center.y + points[1] * radius)
        for (index in 2 until points.size step 2) {
            lineTo(center.x + points[index] * radius, center.y + points[index + 1] * radius)
        }
        close()
    }
}

@Composable
internal fun AnimatedEnergy(energy: Int, maxEnergy: Int, reducedMotion: Boolean, modifier: Modifier = Modifier) {
    val level by animateFloatAsState(energy.toFloat(), tween(if (reducedMotion) 0 else Motion.energy), label = "energy")
    Canvas(modifier) {
        val gap = size.width * 0.015f
        val width = (size.width - (maxEnergy - 1) * gap) / maxEnergy
        for (index in 0 until maxEnergy) {
            val x = index * (width + gap)
            val fraction = (level - index).coerceIn(0f, 1f)
            drawRoundRect(Line, Offset(x, 0f), androidx.compose.ui.geometry.Size(width, size.height),
                androidx.compose.ui.geometry.CornerRadius(3f))
            if (fraction > 0f) drawRoundRect(Mint, Offset(x, 0f),
                androidx.compose.ui.geometry.Size(width * fraction, size.height), androidx.compose.ui.geometry.CornerRadius(3f))
        }
    }
}
