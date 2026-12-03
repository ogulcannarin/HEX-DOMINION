package com.hexdominion.game.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hexdominion.game.ui.theme.*
import kotlin.math.sqrt

/*
 * The game's control kit. Every button and panel shares one silhouette: a rectangle with the
 * top-left and bottom-right corners cut at 45°, echoing the hex board's edges.
 */

fun chamfer(cut: Dp) = CutCornerShape(topStart = cut, topEnd = 0.dp, bottomEnd = cut, bottomStart = 0.dp)

private val ButtonCut = 11.dp
private val PanelCut = 14.dp

enum class Tone {
    /** Filled with the accent: the one main action on a screen. */
    PRIMARY,
    /** Dark plate with an accent edge: secondary actions. */
    SECONDARY,
    /** Text only: quiet actions such as Skip. */
    GHOST
}

@Composable
fun CommandButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.PRIMARY,
    accent: Color = Blue,
    icon: MenuSymbol? = null,
    enabled: Boolean = true,
    height: Dp = 52.dp,
    fontSize: TextUnit = 16.sp,
    detail: String? = null,
    horizontalPadding: Dp = 14.dp
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed && enabled) 1f else 0f, tween(if (pressed) 60 else 180), label = "press")
    val ink = when (tone) {
        Tone.PRIMARY -> Night
        Tone.SECONDARY -> Ink
        Tone.GHOST -> accent
    }
    Box(
        modifier
            .heightIn(min = height)
            .graphicsLayer {
                val scale = 1f - 0.03f * press
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.38f
            }
            .drawWithCache {
                val cut = ButtonCut.toPx()
                val path = Path().apply { addOutline(chamfer(ButtonCut).createOutline(size, layoutDirection, this@drawWithCache)) }
                val stroke = 1.dp.toPx()
                onDrawBehind {
                    when (tone) {
                        Tone.PRIMARY -> {
                            // Soft outer glow, brighter while pressed.
                            for (ring in 1..3) drawPath(path, accent.copy(alpha = (0.07f + 0.05f * press) / ring),
                                style = Stroke(ring * 5.dp.toPx()))
                            drawPath(path, Brush.verticalGradient(listOf(
                                lerp(accent, Color.White, 0.20f + 0.12f * press), accent, lerp(accent, Night, 0.22f))))
                            drawLine(Color.White.copy(alpha = 0.5f), Offset(cut + stroke * 2, stroke * 1.4f),
                                Offset(size.width - stroke * 3, stroke * 1.4f), stroke * 1.2f, StrokeCap.Round)
                            drawPath(path, lerp(accent, Color.White, 0.45f).copy(alpha = 0.75f), style = Stroke(stroke))
                            cornerTicks(cut, accent.copy(alpha = 0.9f))
                        }
                        Tone.SECONDARY -> {
                            drawPath(path, Brush.verticalGradient(listOf(PanelRaised, Panel)))
                            if (press > 0f) drawPath(path, accent.copy(alpha = 0.16f * press))
                            drawPath(path, Brush.linearGradient(listOf(accent.copy(alpha = 0.8f), Line, Line.copy(alpha = 0.9f)),
                                Offset.Zero, Offset(size.width, size.height)), style = Stroke(stroke * 1.2f))
                            cornerTicks(cut, accent.copy(alpha = 0.55f))
                        }
                        Tone.GHOST -> if (press > 0f) drawPath(path, accent.copy(alpha = 0.12f * press))
                    }
                }
            }
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (icon != null) {
                MenuIcon(icon, if (tone == Tone.SECONDARY) accent else ink, Modifier.size((fontSize.value + 3).dp))
                Spacer(Modifier.width(9.dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text, color = ink, fontSize = fontSize, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontWeight = if (tone == Tone.PRIMARY) FontWeight.ExtraBold else FontWeight.SemiBold,
                    letterSpacing = 0.3.sp, textAlign = TextAlign.Center)
                if (detail != null) Text(detail, color = ink.copy(alpha = 0.72f), fontSize = 11.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Short strokes floating just outside the two cut corners, like a targeting reticle. */
private fun DrawScope.cornerTicks(cut: Float, color: Color) {
    val gap = 3.2.dp.toPx() / sqrt(2f)
    val inset = cut * 0.22f
    val width = 1.6.dp.toPx()
    // Top-left diagonal runs (0, cut) → (cut, 0); push it outwards along (−1, −1).
    drawLine(color, Offset(inset - gap, cut - inset - gap), Offset(cut - inset - gap, inset - gap), width, StrokeCap.Round)
    // Bottom-right diagonal runs (w − cut, h) → (w, h − cut); push it along (+1, +1).
    val w = size.width
    val h = size.height
    drawLine(color, Offset(w - cut + inset + gap, h - inset + gap), Offset(w - inset + gap, h - cut + inset + gap),
        width, StrokeCap.Round)
}

/** A content plate. With [accent] the cut corner is lit in that colour; with [onClick] it presses like a button. */
@Composable
fun HexPanel(
    modifier: Modifier = Modifier,
    accent: Color? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    selected: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(6.dp),
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed && enabled) 1f else 0f, tween(if (pressed) 60 else 200), label = "panel press")
    val edge = accent ?: EdgeLight
    val clickable = if (onClick == null) Modifier else Modifier.clickable(interaction, indication = null,
        enabled = enabled, role = Role.Button, onClick = onClick)
    Column(
        modifier
            .graphicsLayer {
                if (onClick != null) {
                    val scale = 1f - 0.015f * press
                    scaleX = scale
                    scaleY = scale
                }
            }
            .drawWithCache {
                val cut = PanelCut.toPx()
                val path = Path().apply { addOutline(chamfer(PanelCut).createOutline(size, layoutDirection, this@drawWithCache)) }
                val stroke = 1.dp.toPx()
                onDrawBehind {
                    drawPath(path, Brush.verticalGradient(listOf(
                        if (selected) lerp(PanelRaised, edge, 0.16f) else PanelRaised.copy(alpha = 0.94f),
                        Panel.copy(alpha = 0.94f))))
                    if (press > 0f) drawPath(path, edge.copy(alpha = 0.10f * press))
                    drawPath(path, Brush.linearGradient(
                        listOf(edge.copy(alpha = if (selected) 0.95f else 0.55f), Line, Line.copy(alpha = 0.7f)),
                        Offset.Zero, Offset(size.width * 0.8f, size.height)), style = Stroke(stroke))
                    drawLine(Color.White.copy(alpha = 0.06f), Offset(cut + stroke, stroke * 1.5f),
                        Offset(size.width - stroke * 2, stroke * 1.5f), stroke)
                    if (accent != null) {
                        // The lit corner: a bright bevel along the top-left cut.
                        drawLine(accent, Offset(0f, cut), Offset(cut, 0f), stroke * 2.4f, StrokeCap.Round)
                    }
                }
            }
            .then(clickable)
            .padding(contentPadding),
        verticalArrangement = verticalArrangement,
        horizontalAlignment = horizontalAlignment,
        content = content
    )
}

/** A heading strip used at the top of every secondary screen. */
@Composable
fun ScreenHeader(
    title: String,
    backLabel: String,
    onBack: () -> Unit,
    accent: Color = Blue,
    eyebrow: String? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp)) {
        BackChip(backLabel, onBack)
        Spacer(Modifier.height(14.dp))
        if (eyebrow != null) {
            Text(eyebrow.uppercase(), color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Ink, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black,
                modifier = Modifier.weight(1f), maxLines = 2)
            trailing()
        }
        Spacer(Modifier.height(8.dp))
        AccentRule(accent)
    }
}

@Composable
fun AccentRule(accent: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.width(64.dp).height(3.dp)) {
        val solid = size.width * 0.55f
        drawRect(accent, size = size.copy(width = solid))
        drawRect(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.5f), Color.Transparent), solid + 3.dp.toPx(), size.width),
            topLeft = Offset(solid + 3.dp.toPx(), 0f), size = size.copy(width = size.width - solid - 3.dp.toPx()))
    }
}

@Composable
fun BackChip(label: String, onBack: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Row(
        Modifier
            .heightIn(min = 40.dp)
            .drawWithCache {
                val path = Path().apply { addOutline(chamfer(8.dp).createOutline(size, layoutDirection, this@drawWithCache)) }
                onDrawBehind {
                    drawPath(path, if (pressed) PanelRaised else Panel.copy(alpha = 0.75f))
                    drawPath(path, Line, style = Stroke(1.dp.toPx()))
                }
            }
            .clickable(interaction, indication = null, role = Role.Button, onClick = onBack)
            .semantics { contentDescription = "Geri: $label" }
            .padding(start = 10.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(Modifier.size(14.dp)) {
            val w = size.width
            drawLine(Blue, Offset(w * 0.68f, w * 0.18f), Offset(w * 0.30f, w * 0.5f), 2.dp.toPx(), StrokeCap.Round)
            drawLine(Blue, Offset(w * 0.30f, w * 0.5f), Offset(w * 0.68f, w * 0.82f), 2.dp.toPx(), StrokeCap.Round)
        }
        Spacer(Modifier.width(6.dp))
        Text(label, color = Ink.copy(alpha = 0.85f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** One choice out of a few, drawn as a recessed track with a lit tab. */
@Composable
fun Segmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = Blue,
    details: List<String>? = null
) {
    val shape = chamfer(9.dp)
    Row(
        modifier.fillMaxWidth().height(if (details == null) 46.dp else 56.dp)
            .drawWithCache {
                val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
                onDrawBehind {
                    drawPath(path, Night.copy(alpha = 0.7f))
                    drawPath(path, Line, style = Stroke(1.dp.toPx()))
                }
            }
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { index, label ->
            val on = index == selected
            val lit by animateFloatAsState(if (on) 1f else 0f, tween(180), label = "segment")
            Box(
                Modifier.weight(1f).fillMaxHeight()
                    .drawWithCache {
                        val path = Path().apply { addOutline(chamfer(7.dp).createOutline(size, layoutDirection, this@drawWithCache)) }
                        onDrawBehind {
                            if (lit > 0f) {
                                drawPath(path, Brush.verticalGradient(listOf(
                                    lerp(accent, Color.White, 0.18f).copy(alpha = lit), lerp(accent, Night, 0.15f).copy(alpha = lit))))
                            }
                        }
                    }
                    .clickable(role = Role.Tab) { onSelect(index) }
                    .semantics { this.selected = on },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(label, color = if (on) Night else Ink.copy(alpha = 0.78f), fontSize = 14.sp, maxLines = 1,
                        fontWeight = if (on) FontWeight.ExtraBold else FontWeight.Medium)
                    details?.getOrNull(index)?.let {
                        Text(it, color = if (on) Night.copy(alpha = 0.75f) else Muted, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Night background with a faint hex lattice and a cool glow from the top. */
fun Modifier.dominionBackdrop(): Modifier = drawWithCache {
    val radius = 24.dp.toPx()
    val lattice = Path()
    val width = sqrt(3f) * radius
    val rowStep = radius * 1.5f
    var row = 0
    var y = -radius
    while (y < size.height + radius) {
        var x = if (row % 2 == 0) 0f else width / 2
        x -= width
        while (x < size.width + width) {
            for (corner in 0..5) {
                val angle = (60.0 * corner - 30.0) * kotlin.math.PI / 180.0
                val px = x + radius * kotlin.math.cos(angle).toFloat()
                val py = y + radius * kotlin.math.sin(angle).toFloat()
                if (corner == 0) lattice.moveTo(px, py) else lattice.lineTo(px, py)
            }
            lattice.close()
            x += width
        }
        y += rowStep
        row++
    }
    val fade = Brush.verticalGradient(
        0f to EdgeLight.copy(alpha = 0.22f), 0.35f to Color.Transparent, 0.75f to Color.Transparent,
        1f to EdgeLight.copy(alpha = 0.10f))
    val glow = Brush.radialGradient(listOf(Blue.copy(alpha = 0.13f), Color.Transparent),
        center = Offset(size.width / 2, -size.height * 0.05f), radius = size.width * 1.1f)
    val stroke = Stroke(0.8.dp.toPx())
    onDrawBehind {
        drawRect(Night)
        drawRect(glow)
        drawPath(lattice, fade, style = stroke)
    }
}

@Composable
fun dominionSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = Ink, checkedTrackColor = Blue, checkedBorderColor = Blue,
    uncheckedThumbColor = Muted, uncheckedTrackColor = Night, uncheckedBorderColor = Line
)

@Composable
fun dominionSliderColors() = SliderDefaults.colors(
    thumbColor = Ink, activeTrackColor = Blue, inactiveTrackColor = Line,
    activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
    disabledThumbColor = Muted, disabledActiveTrackColor = Line, disabledInactiveTrackColor = Panel
)
