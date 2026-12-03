package com.hexdominion.game.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hexdominion.game.core.campaign.*
import com.hexdominion.game.core.model.Difficulty
import com.hexdominion.game.core.model.GameState
import com.hexdominion.game.core.model.Outcome
import com.hexdominion.game.ui.components.*
import com.hexdominion.game.ui.theme.*
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private fun World.tint(): Color = when (this) {
    World.FIRST -> Blue
    World.CASTLES -> Gold
    World.EMPIRES -> Mint
    World.SIEGE -> Color(0xFFC9A9FF)
    World.DOMINION -> Red
}

@Composable
internal fun CampaignScreen(
    catalog: CampaignCatalog,
    progress: CampaignProgress,
    world: World,
    reduced: Boolean,
    selectWorld: (World) -> Unit,
    selectLevel: (Int) -> Unit,
    back: () -> Unit
) {
    val accent = world.tint()
    val completed = progress.completed(world)
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
        ScreenHeader("Kampanya", "Oyun modları", back, accent = accent) {
            Row(Modifier.background(Gold.copy(alpha = 0.12f), chamfer(7.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                CampaignStar(Gold, Modifier.size(15.dp))
                Text(" ${progress.totalStars}", color = Gold, fontWeight = FontWeight.ExtraBold)
                Text(" / 600", color = Gold.copy(alpha = 0.6f), fontSize = 12.sp)
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (item in World.entries) WorldTab(item, item == world, Modifier.weight(1f)) { selectWorld(item) }
        }
        key(world) {
            LazyVerticalGrid(columns = GridCells.Fixed(5), modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(bottom = 16.dp)) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    HexPanel(Modifier.fillMaxWidth().padding(bottom = 10.dp).height(128.dp), accent = accent, selected = true,
                        contentPadding = PaddingValues(0.dp)) {
                        Box(Modifier.fillMaxSize()) {
                            Emblem(!reduced, Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(128.dp), accent)
                            Column(Modifier.align(Alignment.CenterStart).fillMaxWidth(0.66f).padding(16.dp)) {
                                Text("DÜNYA ${world.id}", color = accent.copy(alpha = 0.8f), fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                                Text(world.title, fontWeight = FontWeight.Black, fontSize = 22.sp, lineHeight = 24.sp, color = Ink)
                                Spacer(Modifier.height(10.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("$completed", color = accent, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                    Text(" / ${world.levels.count()} bölüm", color = Muted, fontSize = 13.sp)
                                }
                                Spacer(Modifier.height(6.dp))
                                SegmentedProgress(completed, world.levels.count(), accent)
                            }
                        }
                    }
                }
                items(world.levels.toList(), key = { it }) { id ->
                    val level = checkNotNull(catalog[id])
                    LevelTile(id, progress.record(id).stars, progress.unlocked(id), id == progress.currentLevel,
                        level.special, accent) { selectLevel(id) }
                }
            }
        }
    }
}

@Composable
private fun WorldTab(world: World, active: Boolean, modifier: Modifier, select: () -> Unit) {
    val tint = world.tint()
    Column(
        modifier.height(48.dp)
            .drawWithCache {
                val path = Path().apply { addOutline(chamfer(8.dp).createOutline(size, layoutDirection, this@drawWithCache)) }
                onDrawBehind {
                    if (active) drawPath(path, Brush.verticalGradient(listOf(lerp(tint, Color.White, 0.15f), lerp(tint, Night, 0.2f))))
                    else drawPath(path, Panel)
                    drawPath(path, if (active) tint else Line, style = Stroke(1.dp.toPx()))
                }
            }
            .clickable(role = Role.Tab, onClick = select)
            .semantics { selected = active; contentDescription = "Dünya ${world.id}, ${world.title}" },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Text("DÜNYA", color = if (active) Night.copy(alpha = 0.7f) else Muted, fontSize = 9.sp,
            fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(world.id.toString(), color = if (active) Night else tint, fontSize = 17.sp, fontWeight = FontWeight.Black,
            lineHeight = 18.sp)
    }
}

@Composable
private fun SegmentedProgress(done: Int, total: Int, accent: Color) {
    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
        val gap = 2.dp.toPx()
        val width = (size.width - gap * (total - 1)) / total
        repeat(total) { index ->
            drawRect(if (index < done) accent else Line, Offset(index * (width + gap), 0f), Size(width, size.height))
        }
    }
}

/** A pointy-top hexagon tile for one level, styled by its state. */
@Composable
private fun LevelTile(id: Int, stars: Int, open: Boolean, active: Boolean, special: Boolean, accent: Color, select: () -> Unit) {
    val done = stars > 0
    Box(
        Modifier.fillMaxWidth().aspectRatio(0.88f)
            .drawWithCache {
                val radius = minOf(size.width / sqrt3, size.height / 2f) * 0.98f
                val mid = Offset(size.width / 2, size.height / 2)
                val hexagon = Path().apply {
                    repeat(6) { corner ->
                        val angle = (60.0 * corner - 90.0) * PI / 180.0
                        val x = mid.x + radius * cos(angle).toFloat()
                        val y = mid.y + radius * sin(angle).toFloat()
                        if (corner == 0) moveTo(x, y) else lineTo(x, y)
                    }
                    close()
                }
                val edge = when {
                    active -> accent
                    special -> Gold.copy(alpha = 0.8f)
                    done -> accent.copy(alpha = 0.55f)
                    else -> Line
                }
                val fill = when {
                    active -> Brush.verticalGradient(listOf(lerp(accent, Night, 0.35f), lerp(accent, Night, 0.65f)))
                    done -> Brush.verticalGradient(listOf(lerp(accent, Panel, 0.72f), lerp(accent, Night, 0.85f)))
                    open -> Brush.verticalGradient(listOf(PanelRaised, Panel))
                    else -> Brush.verticalGradient(listOf(Panel, Night))
                }
                onDrawBehind {
                    if (active) for (ring in 1..3) drawPath(hexagon, accent.copy(alpha = 0.10f / ring),
                        style = Stroke(ring * 4.dp.toPx()))
                    drawPath(hexagon, fill)
                    drawPath(hexagon, edge, style = Stroke((if (active || special) 1.8f else 1.1f) * density))
                }
            }
            .clickable(role = Role.Button, onClick = select)
            .semantics {
                contentDescription = "Bölüm $id, " + when {
                    !open -> "kilitli"
                    active -> "sıradaki bölüm"
                    else -> "$stars yıldız"
                } + if (special) ", özel mücadele" else ""
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(id.toString(), color = when {
                active -> Ink
                open -> Ink.copy(alpha = 0.92f)
                else -> Muted.copy(alpha = 0.6f)
            }, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
            if (!open) LockGlyph(Modifier.size(11.dp)) else Stars(stars, 8, false)
        }
    }
}

private const val sqrt3 = 1.7320508f

@Composable
internal fun LevelDetailScreen(level: LevelDefinition, progress: CampaignProgress, start: () -> Unit, back: () -> Unit) {
    val accent = level.world.tint()
    val record = progress.record(level.id)
    val open = progress.unlocked(level.id)
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 10.dp)) {
        ScreenHeader(level.name, "Kampanya", back, accent = accent,
            eyebrow = "Bölüm ${level.id} · ${level.world.title}") { Stars(record.stars, 18, false) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (level.special) {
                Text("ÖZEL MÜCADELE", color = Gold, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 2.sp,
                    modifier = Modifier.background(Gold.copy(alpha = 0.12f), chamfer(5.dp)).padding(horizontal = 9.dp, vertical = 4.dp))
            }
            CampaignCard("Ana hedef", accent) { level.mainGoals.forEach { Text(it.description, color = Ink, fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold) } }
            CampaignCard("Yıldız kriterleri", Gold) {
                StarRule(1, "Ana hedefi tamamla", record.stars >= 1)
                StarRule(2, level.stars.second.joinToString(" + ") { it.description }, record.stars >= 2)
                StarRule(3, "İlk iki yıldızı kazan ve " + level.stars.third.description.lowercase() + ".", record.stars >= 3)
            }
            CampaignCard("Maç koşulları", accent) {
                val difficulty = when (level.difficulty) { Difficulty.EASY -> "Kolay"; Difficulty.NORMAL -> "Normal"; Difficulty.HARD -> "Zor" }
                val cells = 1 + 3 * level.size.radius * (level.size.radius + 1)
                Text("${level.layout.title} · $cells hücre", color = Ink)
                Text("${level.opponents} rakip · $difficulty · En çok ${level.maxTurns} tur", color = Ink)
                Text("Başkentini kaybedersen veya süre dolarsa bölüm sona erer.", color = Muted)
                Text("Başlangıç enerjisi ${level.startingEnergy} · Rakip ${level.enemyEnergy}", color = Ink)
                Text(if (level.powers.isEmpty()) "Özel güçler kapalı" else level.powers.joinToString(" · ") { it.title }, color = Muted)
                Text(if (level.upgrades) "Bölge geliştirme açık" else "Bölge geliştirme kapalı", color = Muted)
                if (record.attempts > 0) {
                    Text("${record.attempts} deneme" + if (record.bestTurns > 0) " · En iyi ${record.bestTurns} tur" else "", color = Muted)
                }
            }
            if (level.tutorial != null) Text(level.tutorial, color = Muted, modifier = Modifier.padding(bottom = 10.dp))
        }
        Spacer(Modifier.height(10.dp))
        CommandButton(if (open) "Bölümü başlat" else "Önce ${level.id - 1}. bölümü tamamla", start, Modifier.fillMaxWidth(),
            accent = accent, enabled = open, icon = if (open) MenuSymbol.PLAY else null, height = 56.dp)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
internal fun CampaignResult(
    game: GameState,
    progress: CampaignProgress,
    newRecord: Boolean,
    reduced: Boolean,
    next: (Int) -> Unit,
    replay: () -> Unit,
    campaign: () -> Unit
) {
    val run = checkNotNull(game.campaign)
    val level = run.definition
    val won = game.outcome == Outcome.WIN
    val earned = run.starsEarned(game)
    val accent = if (won) Gold else Red
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Emblem(!reduced, Modifier.fillMaxWidth().height(111.dp), accent, victory = won)
        Text(if (won) "Bölüm tamamlandı" else "Bölüm başarısız", color = accent,
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
        Text("${level.id} · ${level.name}", color = Ink)
        Stars(earned, 32, !reduced)
        if (newRecord) Text("Yeni rekor", fontWeight = FontWeight.Bold, color = Gold)
        CampaignCard("${game.turn} tur · ${progress.record(level.id).attempts} deneme", accent) {
            val second = won && level.stars.second.all { run.met(game, it) }
            val goals = level.mainGoals + level.stars.second + level.stars.third
            goals.distinct().forEach { goal ->
                val met = run.met(game, goal) && (goal.type != GoalType.TIME || won)
                val status = if (met) "Tamam" else "Eksik"
                Text("$status · ${goal.description}", color = if (met) Mint else Muted, fontSize = 13.sp)
            }
            if (won && !second && level.stars.third.type == GoalType.TIME && run.met(game, level.stars.third)) {
                Text("Üçüncü yıldız için ikinci yıldızı da kazan.", color = Muted, fontSize = 12.sp)
            }
            if (!won) Text(if (!game.alive(com.hexdominion.game.core.model.Owner.PLAYER)) "Başkent kaybedildi."
                else "Tur sınırı doldu.", color = Red)
        }
        Spacer(Modifier.height(4.dp))
        val hasNext = won && level.id < 200 && progress.unlocked(level.id + 1)
        if (hasNext) {
            CommandButton("Sonraki bölüm", { next(level.id + 1) }, Modifier.fillMaxWidth(), accent = Gold,
                icon = MenuSymbol.PLAY, height = 54.dp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CommandButton("Tekrar oyna", replay, Modifier.weight(1f), if (hasNext) Tone.SECONDARY else Tone.PRIMARY,
                accent = if (hasNext) Gold else accent, icon = MenuSymbol.REPLAY, height = 50.dp, fontSize = 14.sp,
                horizontalPadding = 8.dp)
            CommandButton("Kampanya", campaign, Modifier.weight(1f), Tone.SECONDARY, icon = MenuSymbol.CAMPAIGN,
                height = 50.dp, fontSize = 14.sp, horizontalPadding = 8.dp)
        }
    }
}

@Composable
private fun CampaignCard(title: String, accent: Color, content: @Composable ColumnScope.() -> Unit) {
    HexPanel(Modifier.fillMaxWidth(), accent = accent, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(title.uppercase(), color = accent, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.5.sp)
        content()
    }
}

@Composable
private fun StarRule(count: Int, text: String, earned: Boolean) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.width(46.dp).padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            repeat(count) { CampaignStar(if (earned) Gold else Gold.copy(alpha = 0.35f), Modifier.size(13.dp)) }
        }
        Text(text, color = if (earned) Ink else Ink.copy(alpha = 0.85f), fontSize = 14.sp)
    }
}

@Composable
private fun Stars(count: Int, dpSize: Int, motion: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(if (dpSize <= 10) 2.dp else 6.dp),
        modifier = if (dpSize < 12) Modifier else Modifier.semantics { contentDescription = "$count yıldız" }) {
        repeat(3) { index ->
            val fill = index < count
            val scale = remember(fill, motion) { Animatable(if (fill && motion) 0.55f else 1f) }
            if (fill && motion) LaunchedEffect(index, fill) {
                delay(110L * index)
                scale.animateTo(1.18f, tween(160))
                scale.animateTo(1f, tween(110))
            }
            CampaignStar(if (fill) Gold else Line, Modifier.size(dpSize.dp).graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            })
        }
    }
}

@Composable
private fun CampaignStar(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val path = Path()
        val unit = size.minDimension / 2
        repeat(10) { index ->
            val angle = index * (PI / 5) - PI / 2
            val width = unit * if (index % 2 == 0) 0.94f else 0.43f
            val point = center + Offset(cos(angle).toFloat() * width, sin(angle).toFloat() * width)
            if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
        }
        path.close()
        drawPath(path, color)
    }
}

@Composable
private fun LockGlyph(modifier: Modifier) {
    Canvas(modifier) {
        val n = size.minDimension
        drawArc(Muted, 180f, 180f, false, Offset(n * 0.25f, n * 0.09f),
            Size(n * 0.5f, n * 0.6f), style = Stroke(n * 0.10f))
        drawRoundRect(Muted, Offset(n * 0.15f, n * 0.48f), Size(n * 0.7f, n * 0.44f), CornerRadius(n * 0.1f))
    }
}
