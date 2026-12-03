package com.hexdominion.game.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.hex.HexLayout
import com.hexdominion.game.core.model.Power
import com.hexdominion.game.ui.components.AnimatedEnergy
import com.hexdominion.game.ui.components.HexBoard
import com.hexdominion.game.ui.theme.*
import com.hexdominion.game.ui.tutorial.Callout
import com.hexdominion.game.ui.tutorial.Tone
import com.hexdominion.game.ui.tutorial.TutorialFrame
import com.hexdominion.game.ui.tutorial.TutorialLesson
import com.hexdominion.game.ui.tutorial.TutorialScript
import com.hexdominion.game.viewmodel.Screen
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
internal fun TutorialScreen(reducedMotion: Boolean, finish: (Screen) -> Unit) {
    val lessons = remember { TutorialScript.lessons() }
    var index by rememberSaveable { mutableIntStateOf(0) }
    val last = index == lessons.lastIndex
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("ÖĞRETİCİ  ${index + 1}/${lessons.size}", color = Muted, fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { finish(Screen.MENU) }) { Text("Atla", color = Muted) }
        }
        StepDots(index, lessons.size, reducedMotion)
        Spacer(Modifier.height(10.dp))
        AnimatedContent(index, label = "lesson text", transitionSpec = {
            val duration = if (reducedMotion) 0 else 260
            val direction = if (targetState > initialState) 1 else -1
            (fadeIn(tween(duration)) + slideInHorizontally(tween(duration)) { it / 6 * direction }) togetherWith
                (fadeOut(tween(duration)) + slideOutHorizontally(tween(duration)) { -it / 6 * direction })
        }) { shown ->
            val lesson = lessons[shown]
            Column(Modifier.fillMaxWidth().heightIn(min = 104.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(lesson.title, color = Ink, style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black)
                    lesson.tag?.let {
                        Spacer(Modifier.width(8.dp))
                        Text(it, color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Gold.copy(alpha = 0.14f))
                                .padding(horizontal = 7.dp, vertical = 3.dp))
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(lesson.body, color = Muted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        key(index) {
            LessonStage(lessons[index], index, reducedMotion, Modifier.weight(1f).fillMaxWidth())
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { index-- }, enabled = index > 0, shape = RoundedCornerShape(15.dp),
                border = BorderStroke(1.dp, Line), modifier = Modifier.weight(1f).height(50.dp)) {
                Text("Geri", color = if (index > 0) Ink else Muted)
            }
            Button(onClick = { if (last) finish(Screen.MODES) else index++ }, shape = RoundedCornerShape(15.dp),
                modifier = Modifier.weight(2f).height(50.dp)) {
                Text(if (last) "Oynamaya başla" else "İleri", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
        if (last) {
            TextButton(onClick = { finish(Screen.GUIDE) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Kural özetini oku", color = Blue)
            }
        }
    }
}

@Composable
private fun StepDots(index: Int, count: Int, reducedMotion: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(count) { step ->
            val width by animateDpAsState(if (step == index) 22.dp else 7.dp,
                tween(if (reducedMotion) 0 else 240), label = "step dot")
            Box(Modifier.height(7.dp).width(width).clip(CircleShape)
                .background(if (step <= index) Blue else Line))
        }
    }
}

/** Plays a lesson's frames in a loop over the real game board. */
@Composable
private fun LessonStage(lesson: TutorialLesson, lessonIndex: Int, reducedMotion: Boolean, modifier: Modifier) {
    var frameIndex by remember { mutableIntStateOf(0) }
    var cycle by remember { mutableIntStateOf(0) }
    LaunchedEffect(lesson) {
        while (true) {
            for (i in lesson.frames.indices) {
                frameIndex = i
                delay(lesson.frames[i].millis.toLong())
            }
            delay(400)
            cycle++
        }
    }
    val frame = lesson.frames[frameIndex]
    // A fresh id per loop makes the board replay the same capture animation.
    val step = (cycle.toLong() * 1000 + frameIndex + 1) + lessonIndex * 1_000_000L
    val animation = remember(step) { frame.animation?.copy(id = step) }

    Column(modifier) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp)) {
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val layout = remember(frame.game.grid, width, height) {
                HexLayout.fit(frame.game.grid, width.toDouble(), height.toDouble())
            }
            HexBoard(frame.game, frame.selected, frame.candidates, enabled = false, reducedMotion = reducedMotion,
                animation = animation, onSelect = {}, modifier = Modifier.fillMaxSize(),
                missionTargets = frame.highlight)
            TouchPointer(layout, frame, step, reducedMotion, Modifier.fillMaxSize())
            for ((hex, text) in frame.labels) {
                Anchored(center(layout, hex), layout.size.toFloat() * 0.48f, above = false) {
                    CostLabel(text, hex == frame.blocked)
                }
            }
            frame.callout?.let { callout ->
                key(step, callout) {
                    val point = callout.at?.let { center(layout, it) }
                    Anchored(point, layout.size.toFloat() * 0.95f, above = true) {
                        CalloutPill(callout, reducedMotion)
                    }
                }
            }
        }
        if (lesson.powers) {
            PowerRow(frame.power, reducedMotion)
            Spacer(Modifier.height(8.dp))
        }
        EnergyRow(frame.energy, reducedMotion)
    }
}

private fun center(layout: HexLayout, hex: HexCoordinate): Offset =
    layout.center(hex).let { Offset(it.x.toFloat(), it.y.toFloat()) }

/** Places [content] centred on [point] (above it when [above]), kept inside the board; top-centre when null. */
@Composable
private fun Anchored(point: Offset?, gap: Float, above: Boolean, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = (point?.x ?: (constraints.maxWidth / 2f)) - placeable.width / 2f
            val y = when {
                point == null -> 4f
                above -> point.y - gap - placeable.height
                else -> point.y + gap - placeable.height / 2f
            }
            placeable.place(
                x.roundToInt().coerceIn(0, max(0, constraints.maxWidth - placeable.width)),
                y.roundToInt().coerceIn(0, max(0, constraints.maxHeight - placeable.height))
            )
        }
    }) { content() }
}

@Composable
private fun CalloutPill(callout: Callout, reducedMotion: Boolean) {
    val appear = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))
    }
    val accent = when (callout.tone) {
        Tone.INFO -> Ink
        Tone.GOOD -> Mint
        Tone.BAD -> Red
        Tone.GOLD -> Gold
    }
    Surface(shape = RoundedCornerShape(if (callout.big) 18.dp else 13.dp), color = PanelRaised.copy(alpha = 0.95f),
        border = BorderStroke(if (callout.big) 2.dp else 1.dp, accent.copy(alpha = 0.75f)),
        shadowElevation = 6.dp,
        modifier = Modifier.padding(horizontal = 6.dp).graphicsLayer {
            alpha = appear.value.coerceIn(0f, 1f)
            val scale = 0.7f + 0.3f * appear.value
            scaleX = scale
            scaleY = scale
            translationY = (1f - appear.value) * 18f
        }.semantics { liveRegion = LiveRegionMode.Polite }) {
        Text(callout.text, color = accent, textAlign = TextAlign.Center,
            fontWeight = if (callout.big) FontWeight.Black else FontWeight.Bold,
            fontSize = if (callout.big) 24.sp else 14.sp, letterSpacing = if (callout.big) 2.sp else 0.sp,
            modifier = Modifier.padding(horizontal = if (callout.big) 18.dp else 11.dp,
                vertical = if (callout.big) 10.dp else 6.dp))
    }
}

@Composable
private fun CostLabel(text: String, blocked: Boolean) {
    val accent = if (blocked || text == "✕") Red else Gold
    Text(text, color = Night, fontWeight = FontWeight.Black, fontSize = 13.sp, textAlign = TextAlign.Center,
        modifier = Modifier.clip(CircleShape).background(accent).defaultMinSize(minWidth = 24.dp)
            .padding(horizontal = 6.dp, vertical = 2.dp))
}

/** A pointing finger that glides between tiles and ripples when it taps. */
@Composable
private fun TouchPointer(layout: HexLayout, frame: TutorialFrame, step: Long, reducedMotion: Boolean, modifier: Modifier) {
    val target = frame.pointer?.let { center(layout, it) }
    val position = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var placed by remember { mutableStateOf(false) }
    val visible by animateFloatAsState(if (target != null) 1f else 0f, tween(if (reducedMotion) 0 else 240),
        label = "pointer")
    val press = remember { Animatable(1f) }
    val blockedShake = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (target == null) return@LaunchedEffect
        if (!placed || reducedMotion) {
            // Enter from below the target so the first move reads as a hand reaching in.
            position.snapTo(if (reducedMotion) target else target + Offset(layout.size.toFloat() * 0.9f, layout.size.toFloat() * 1.6f))
            placed = true
        }
        position.animateTo(target, tween(if (reducedMotion) 0 else 560, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(step) {
        if (frame.press) {
            press.snapTo(0f)
            press.animateTo(1f, tween(if (reducedMotion) 0 else 700))
        } else press.snapTo(1f)
        if (frame.blocked != null) {
            blockedShake.snapTo(0f)
            blockedShake.animateTo(1f, tween(if (reducedMotion) 0 else 520))
        }
    }
    Canvas(modifier) {
        val radius = layout.size.toFloat()
        frame.blocked?.let { hex ->
            val wobble = if (reducedMotion) 0f else sin(blockedShake.value * PI.toFloat() * 6f) * (1f - blockedShake.value) * radius * 0.12f
            val c = center(layout, hex) + Offset(wobble, 0f)
            val arm = radius * 0.42f
            drawLine(Red, c - Offset(arm, arm), c + Offset(arm, arm), radius * 0.13f)
            drawLine(Red, c + Offset(-arm, arm), c + Offset(arm, -arm), radius * 0.13f)
        }
        if (visible <= 0f) return@Canvas
        val tip = position.value
        val p = press.value
        if (frame.press && p < 1f) {
            drawCircle(Ink.copy(alpha = (1f - p) * 0.75f), radius * (0.3f + p * 0.85f), tip, style = Stroke(radius * 0.07f))
            drawCircle(Blue.copy(alpha = (1f - p) * 0.25f), radius * (0.3f + p * 0.6f), tip)
        }
        val squeeze = if (frame.press && p < 1f) 1f - 0.16f * sin(PI.toFloat() * (p * 2f).coerceAtMost(1f)) else 1f
        val finger = radius * 0.38f * squeeze
        val length = radius * 1.25f
        rotate(-28f, pivot = tip) {
            // Shadow, then the finger capsule whose rounded end is the touch point.
            drawRoundRect(Color.Black.copy(alpha = 0.3f * visible), tip + Offset(-finger / 2 + radius * 0.06f, -finger / 2 + radius * 0.1f),
                Size(finger, length), CornerRadius(finger / 2))
            drawRoundRect(Ink.copy(alpha = 0.96f * visible), tip - Offset(finger / 2, finger / 2),
                Size(finger, length), CornerRadius(finger / 2))
            drawRoundRect(Blue.copy(alpha = visible), tip - Offset(finger / 2, finger / 2),
                Size(finger, length), CornerRadius(finger / 2), style = Stroke(radius * 0.05f))
            drawRoundRect(Line.copy(alpha = 0.8f * visible), tip + Offset(-finger * 0.28f, -finger * 0.3f),
                Size(finger * 0.56f, finger * 0.5f), CornerRadius(finger * 0.2f))
        }
    }
}

@Composable
private fun PowerRow(active: Power?, reducedMotion: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (power in Power.entries) {
            val on = power == active
            val scale by animateFloatAsState(if (on) 1.08f else 1f,
                if (reducedMotion) tween(0) else spring(Spring.DampingRatioMediumBouncy), label = "power chip")
            Surface(shape = RoundedCornerShape(12.dp), color = if (on) power.accent.copy(alpha = 0.22f) else Panel,
                border = BorderStroke(if (on) 2.dp else 1.dp, if (on) power.accent else Line),
                modifier = Modifier.weight(1f).height(38.dp).graphicsLayer { scaleX = scale; scaleY = scale }) {
                Box(contentAlignment = Alignment.Center) {
                    Text(power.title, color = if (on) power.accent else Muted, fontSize = 12.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun EnergyRow(energy: Int, reducedMotion: Boolean) {
    Surface(shape = RoundedCornerShape(14.dp), color = Panel, border = BorderStroke(1.dp, Line),
        modifier = Modifier.semantics { contentDescription = "Enerji $energy / 10" }) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Enerji", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.width(10.dp))
            AnimatedEnergy(energy, 10, reducedMotion, Modifier.weight(1f).height(10.dp))
            Spacer(Modifier.width(10.dp))
            AnimatedContent(energy, label = "energy value", transitionSpec = {
                val d = if (reducedMotion) 0 else 220
                fadeIn(tween(d)) togetherWith fadeOut(tween(d))
            }) { value ->
                Text("$value/10", color = Mint, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}
