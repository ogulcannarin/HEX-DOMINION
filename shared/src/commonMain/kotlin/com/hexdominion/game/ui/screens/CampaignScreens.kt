package com.hexdominion.game.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.hexdominion.game.ui.components.Emblem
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
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        TextButton(onClick = back, contentPadding = PaddingValues(horizontal = 0.dp)) { Text("‹  Ana menü") }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Kampanya", modifier = Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Black, color = Ink)
            CampaignStar(Gold, Modifier.size(16.dp))
            Text(" ${progress.totalStars} / 600", color = Gold, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (item in World.entries) {
                val active = item == world
                Surface(onClick = { selectWorld(item) },
                    modifier = Modifier.weight(1f).height(42.dp).semantics { selected = active },
                    shape = RoundedCornerShape(9.dp),
                    color = if (active) item.tint().copy(alpha = 0.20f) else Panel,
                    border = BorderStroke(1.dp, if (active) item.tint().copy(alpha = 0.72f) else Line)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Dünya ${item.id}", color = if (active) item.tint() else Muted,
                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        }
        key(world) {
            LazyVerticalGrid(columns = GridCells.Fixed(5), modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp),
                contentPadding = PaddingValues(bottom = 16.dp)) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().height(137.dp)
                        .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.16f), Panel)),
                            RoundedCornerShape(18.dp))) {
                        Emblem(!reduced, Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(132.dp), accent)
                        Column(Modifier.align(Alignment.CenterStart).fillMaxWidth(0.66f).padding(12.dp)) {
                            Text(world.title, fontWeight = FontWeight.Black, fontSize = 21.sp, lineHeight = 23.sp, color = accent)
                            Spacer(Modifier.height(8.dp))
                            Text("$completed / ${world.levels.count()} bölüm", color = Ink, fontSize = 13.sp)
                            Spacer(Modifier.height(5.dp))
                            LinearProgressIndicator(progress = { completed.toFloat() / world.levels.count() },
                                modifier = Modifier.fillMaxWidth().height(4.dp), color = accent, trackColor = Line)
                        }
                    }
                }
                items(world.levels.toList(), key = { it }) { id ->
                    val level = checkNotNull(catalog[id])
                    val record = progress.record(id)
                    val open = progress.unlocked(id)
                    val active = id == progress.currentLevel
                    Surface(onClick = { selectLevel(id) }, modifier = Modifier.height(66.dp)
                        .semantics {
                            contentDescription = "Bölüm $id, " + when {
                                !open -> "kilitli"
                                active -> "sıradaki bölüm"
                                else -> "${record.stars} yıldız"
                            }
                        },
                        shape = RoundedCornerShape(12.dp), color = if (active) accent.copy(alpha = 0.21f) else Panel,
                        border = BorderStroke(1.dp, when {
                            active -> accent
                            level.special -> Gold.copy(alpha = 0.64f)
                            else -> Line
                        })) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text(id.toString(), color = if (open) Ink else Muted, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            if (!open) LockGlyph(Modifier.size(12.dp)) else {
                                Spacer(Modifier.height(4.dp))
                                Stars(record.stars, 8, false)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LevelDetailScreen(level: LevelDefinition, progress: CampaignProgress, start: () -> Unit, back: () -> Unit) {
    val accent = level.world.tint()
    val record = progress.record(level.id)
    val open = progress.unlocked(level.id)
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        TextButton(onClick = back) { Text("‹  Kampanya") }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("Bölüm ${level.id} · ${level.world.title}", color = accent, fontWeight = FontWeight.Bold)
            Text(level.name, color = Ink, fontWeight = FontWeight.Black, style = MaterialTheme.typography.headlineLarge)
            if (level.special) Text("Özel mücadele", color = Gold, fontWeight = FontWeight.SemiBold)
            CampaignCard("Ana hedef", accent) { level.mainGoals.forEach { Text(it.description, color = Ink) } }
            CampaignCard("Yıldız kriterleri", Gold) {
                Text("1 yıldız · Ana hedefi tamamla", color = Ink)
                Text("2 yıldız · " + level.stars.second.joinToString(" + ") { it.description }, color = Ink)
                Text("3 yıldız · İlk iki yıldızı kazan ve " + level.stars.third.description.lowercase() + ".", color = Ink)
                Stars(record.stars, 19, false)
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
        Button(onClick = start, enabled = open, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).height(52.dp)) {
            Text(if (open) "Bölümü başlat" else "Önce ${level.id - 1}. bölümü tamamla", fontWeight = FontWeight.Bold)
        }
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
        if (won && level.id < 200 && progress.unlocked(level.id + 1)) {
            Button(onClick = { next(level.id + 1) }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text("Sonraki bölüm")
            }
        }
        OutlinedButton(onClick = replay, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Tekrar oyna") }
        OutlinedButton(onClick = campaign, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Kampanyaya dön") }
    }
}

@Composable
private fun CampaignCard(title: String, accent: Color, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = Panel,
        border = BorderStroke(1.dp, Line)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, color = accent, fontWeight = FontWeight.Bold)
            content()
        }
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
