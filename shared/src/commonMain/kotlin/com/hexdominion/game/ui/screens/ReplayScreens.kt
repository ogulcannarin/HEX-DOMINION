package com.hexdominion.game.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hexdominion.game.core.model.GameState
import com.hexdominion.game.core.model.Outcome
import com.hexdominion.game.core.replay.*
import com.hexdominion.game.ui.components.Emblem
import com.hexdominion.game.ui.components.MenuIcon
import com.hexdominion.game.ui.components.MenuSymbol
import com.hexdominion.game.ui.theme.*
import com.hexdominion.game.viewmodel.GameViewModel
import com.hexdominion.game.viewmodel.ReplayMenuState
import com.hexdominion.game.viewmodel.Screen
import kotlinx.coroutines.delay
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate

@Composable
internal fun ModesScreen(model: GameViewModel, info: ReplayMenuState, busy: Boolean, message: String?) {
    val now by produceState(Clock.System.now()) {
        while (true) {
            value = Clock.System.now()
            delay(1000)
        }
    }
    val day = UtcChallengeClock.day(now)
    val mission = remember(day) { model.replayModes.daily(day) }
    val dailyRecord = info.daily.record(day)
    val streak = remember(info.daily, day) { info.daily.streak(day) }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        TextButton(onClick = { model.show(Screen.MENU) }, contentPadding = PaddingValues(horizontal = 0.dp)) {
            Text("‹  Ana menü")
        }
        Text("Oyun modları", color = Ink, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (message != null) Text(message, color = Red)
            Surface(shape = RoundedCornerShape(17.dp), color = Panel,
                border = BorderStroke(1.dp, Gold.copy(alpha = 0.48f))) {
                Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        ModeIcon(MenuSymbol.DAILY, Gold)
                        Column(Modifier.weight(1f)) {
                            Text("Günlük Mücadele", color = Ink, fontWeight = FontWeight.Black, fontSize = 18.sp)
                            Text(mission.kind.title, color = Gold, fontSize = 12.sp)
                        }
                        DailyCountdown(now)
                    }
                    Text(mission.game.campaign?.definition?.mainGoals.orEmpty().joinToString(" · ") { it.description },
                        color = Ink, fontSize = 13.sp)
                    val status = if (dailyRecord?.won == true) "Tamamlandı" else "Açık"
                    Text("$status · ${streak.current} günlük seri · En uzun ${streak.longest}",
                        color = if (dailyRecord?.won == true) Mint else Muted, fontSize = 12.sp)
                    if (dailyRecord != null) Text("Bugünün rekoru ${dailyRecord.bestScore}", color = Muted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { model.startReplay(ReplayMode.DAILY) }, enabled = !busy,
                            modifier = Modifier.weight(1f).heightIn(min = 42.dp)) {
                            Text(if (dailyRecord == null) "Başlat" else "Tekrar oyna")
                        }
                        OutlinedButton(onClick = { model.openReplayMode(ReplayMode.DAILY) }, enabled = !busy,
                            border = BorderStroke(1.dp, Line), modifier = Modifier.heightIn(min = 42.dp)) {
                            Text("Rekorlar", color = Gold)
                        }
                    }
                }
            }
            ModeCard("Kampanya", "Beş dünyada 200 bölüm", MenuSymbol.CAMPAIGN, Blue, !busy) { model.show(Screen.CAMPAIGN) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeCard("Klasik", "Temel fetih kuralları", MenuSymbol.PLAY, Blue, !busy, Modifier.weight(1f)) { model.start() }
                ModeCard("Hızlı Maç", "Haritanı ve rakiplerini seç", MenuSymbol.MATCH, Mint, !busy, Modifier.weight(1f)) {
                    model.show(Screen.QUICK_MATCH)
                }
            }
            for (mode in listOf(ReplayMode.ENDLESS, ReplayMode.SURVIVAL)) {
                val record = if (mode == ReplayMode.ENDLESS) {
                    info.personal.endless.bestStreak.takeIf { it > 0 }?.let { "Rekor $it harita" }
                } else info.personal.survival.bestWave.takeIf { it > 0 }?.let { "Rekor $it. dalga" }
                val label = if (mode == ReplayMode.ENDLESS) "Arka arkaya fetih haritaları" else "Başkentini dalgalara karşı savun"
                val description = listOfNotNull(if (mode in info.saves) "Kayıtlı oyun var" else null, label, record)
                    .joinToString(" · ")
                ModeCard(mode.title, description, mode.symbol(), mode.accent(), !busy) { model.openReplayMode(mode) }
            }
        }
    }
}

@Composable
internal fun ReplayDetailScreen(mode: ReplayMode, model: GameViewModel, info: ReplayMenuState, busy: Boolean, message: String?) {
    val now by produceState(Clock.System.now()) {
        while (true) {
            value = Clock.System.now()
            delay(1000)
        }
    }
    val day = UtcChallengeClock.day(now)
    val accent = mode.accent()
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        TextButton(onClick = { model.show(Screen.MODES) }, contentPadding = PaddingValues(horizontal = 0.dp)) {
            Text("‹  Oyun modları")
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                ModeIcon(mode.symbol(), accent)
                Column {
                    Text(mode.title, color = Ink, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                    Text(mode.tagline(), color = accent, fontSize = 13.sp)
                }
            }
            DetailPanel("Nasıl oynanır?", accent) {
                for (line in mode.rules()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("•", color = accent, fontWeight = FontWeight.Bold)
                        Text(line, color = Ink, fontSize = 14.sp)
                    }
                }
            }
            if (mode == ReplayMode.DAILY) {
                val mission = remember(day) { model.replayModes.daily(day) }
                val today = info.daily.record(day)
                DetailPanel("Bugünün mücadelesi", accent) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(mission.kind.title, color = Ink, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        DailyCountdown(now)
                    }
                    Text(mission.game.campaign?.definition?.mainGoals.orEmpty().joinToString(" · ") { it.description },
                        color = Muted, fontSize = 13.sp)
                    Text(when {
                        today?.won == true -> "Tamamlandı · bugünün en iyisi ${today.bestScore}"
                        today != null -> "Denendi · bugünün en iyisi ${today.bestScore}"
                        else -> "Henüz oynanmadı"
                    }, color = if (today?.won == true) Mint else Muted, fontSize = 13.sp)
                }
            }
            DetailPanel("Kişisel rekorlar", Gold) {
                for ((label, value) in records(mode, info, day)) ReplayStat(label, value)
            }
            if (message != null) Text(message, color = Red)
        }
        val resume = mode.persistent && mode in info.saves
        if (resume) {
            Button(onClick = { model.startReplay(mode, load = true) }, enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(50.dp)) { Text("Kayıttan devam et", fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { model.startReplay(mode) }, enabled = !busy, border = BorderStroke(1.dp, Line),
                modifier = Modifier.fillMaxWidth().height(46.dp)) { Text("Yeni oyun (kayıt silinir)", color = Muted) }
        } else {
            val played = mode == ReplayMode.DAILY && info.daily.record(day) != null
            Button(onClick = { model.startReplay(mode) }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                Text(if (played) "Tekrar oyna" else "Başlat", fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

private fun records(mode: ReplayMode, info: ReplayMenuState, day: LocalDate): List<Pair<String, String>> =
    when (mode) {
        ReplayMode.ENDLESS -> info.personal.endless.let {
            listOf(
                "En iyi fetih serisi" to "${it.bestStreak} harita",
                "Toplam fethedilen harita" to it.totalMaps.toString(),
                "En iyi skor" to (info.records[mode] ?: 0).toString(),
                "Oynanan seri" to it.runs.toString()
            )
        }
        ReplayMode.DAILY -> info.daily.streak(day).let {
            listOf(
                "Tamamlanan mücadele" to it.completed.toString(),
                "En iyi sonuç" to info.daily.bestScore().toString(),
                "Güncel seri" to "${it.current} gün",
                "En uzun seri" to "${it.longest} gün"
            )
        }
        ReplayMode.SURVIVAL -> info.personal.survival.let {
            listOf(
                "En yüksek dalga" to it.bestWave.toString(),
                "En uzun dayanma" to "${it.longestTurns} tur",
                "En iyi skor" to (info.records[mode] ?: 0).toString(),
                "Oynanan oyun" to it.runs.toString()
            )
        }
    }

@Composable
private fun DetailPanel(title: String, accent: Color, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = Panel, border = BorderStroke(1.dp, Line)) {
        Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(title, color = accent, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

private fun ReplayMode.tagline() = when (this) {
    ReplayMode.ENDLESS -> "Kaybedene kadar harita harita ilerle"
    ReplayMode.DAILY -> "Her gün herkes için aynı harita"
    ReplayMode.SURVIVAL -> "Başkentini dalgalara karşı savun"
}

private fun ReplayMode.rules() = when (this) {
    ReplayMode.ENDLESS -> listOf(
        "Haritanın hedefini tamamla, seri bir sonraki haritayla sürer.",
        "Her haritada yeni bir harita üretilir; rakipler aşama aşama zorlaşır.",
        "İleri aşamalarda rakipler daha çok enerjiyle başlar.",
        "Bir haritayı kaybettiğinde seri biter. Oyun her hamlede kaydedilir."
    )
    ReplayMode.DAILY -> listOf(
        "Mücadele her gün UTC gece yarısı yenilenir.",
        "Aynı gün herkes aynı haritayı ve hedefi oynar; internet gerekmez.",
        "İstediğin kadar tekrar oynayabilirsin, en iyi sonucun saklanır.",
        "Art arda günlerde tamamlayarak seri oluştur."
    )
    ReplayMode.SURVIVAL -> listOf(
        "Her ${ReplayModes.nextWaveTurn(1) - 1} turda yeni bir saldırı dalgası gelir.",
        "Her dalgada rakipler güçlenir, enerji takviyesi alır ve yeni imparatorluklar katılabilir.",
        "Dalgalar arasında sınırını güçlendir, kalkan ve güçlerini hazırla.",
        "Başkentin düştüğünde oyun biter. Oyun her hamlede kaydedilir."
    )
}

@Composable
private fun DailyCountdown(now: Instant) {
    val remaining = UtcChallengeClock.secondsRemaining(now)
    val hours = (remaining / 3600).toString().padStart(2, '0')
    val minutes = (remaining / 60 % 60).toString().padStart(2, '0')
    val seconds = (remaining % 60).toString().padStart(2, '0')
    Text("$hours:$minutes:$seconds", color = Gold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
}

@Composable
private fun ModeCard(
    title: String, description: String, symbol: MenuSymbol, accent: Color, enabled: Boolean,
    modifier: Modifier = Modifier, click: () -> Unit
) {
    Surface(onClick = click, enabled = enabled, modifier = modifier,
        shape = RoundedCornerShape(14.dp), color = Panel, border = BorderStroke(1.dp, Line)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 59.dp).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            ModeIcon(symbol, accent)
            Column(Modifier.weight(1f)) {
                Text(title, color = Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(description, color = Muted, fontSize = 11.sp, lineHeight = 14.sp)
            }
        }
    }
}

@Composable
private fun ModeIcon(symbol: MenuSymbol, accent: Color) {
    Surface(shape = RoundedCornerShape(8.dp), color = accent.copy(alpha = .14f)) {
        Box(Modifier.size(33.dp), contentAlignment = Alignment.Center) {
            MenuIcon(symbol, accent, Modifier.size(20.dp))
        }
    }
}

@Composable
internal fun ReplayResult(
    run: ReplayRun, game: GameState, info: ReplayMenuState, record: Boolean, reduced: Boolean,
    busy: Boolean, message: String?, model: GameViewModel
) {
    val won = game.outcome == Outcome.WIN
    val next = run.mode == ReplayMode.ENDLESS && won
    val accent = if (won) Gold else run.mode.accent()
    val best = run.day?.let { info.daily.record(it)?.bestScore } ?: info.records[run.mode] ?: 0
    val heading = when {
        next -> "Mücadele tamamlandı"
        run.mode == ReplayMode.SURVIVAL -> "Başkent düştü"
        run.mode == ReplayMode.ENDLESS -> "Seri sona erdi"
        won -> "Günlük hedef tamamlandı"
        else -> "Günlük mücadele sona erdi"
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Emblem(!reduced, Modifier.fillMaxWidth().height(122.dp), accent, victory = won)
        Text(heading, color = accent, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
        Text(run.day?.let { "${run.mode.title} · $it UTC" } ?: run.mode.title, color = Muted)
        Text(run.score.toString(), color = Ink, fontSize = 39.sp, fontWeight = FontWeight.Black)
        Text(if (record) "Yeni kişisel rekor" else "Kişisel rekor $best", color = Gold)
        Surface(shape = RoundedCornerShape(15.dp), color = Panel, border = BorderStroke(1.dp, Line)) {
            Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val progress = when (run.mode) {
                    ReplayMode.ENDLESS -> "Tamamlanan mücadele" to run.completed
                    ReplayMode.SURVIVAL -> "Savunulan aşama" to run.completed
                    ReplayMode.DAILY -> "Günlük hedef" to if (won) "Tamamlandı" else "Yarım kaldı"
                }
                ReplayStat(progress.first, progress.second.toString())
                when (run.mode) {
                    ReplayMode.ENDLESS -> ReplayStat("En iyi fetih serisi", "${info.personal.endless.bestStreak} harita")
                    ReplayMode.SURVIVAL -> {
                        ReplayStat("Ulaşılan dalga", run.stage.toString())
                        ReplayStat("En yüksek dalga", info.personal.survival.bestWave.toString())
                    }
                    ReplayMode.DAILY -> ReplayStat("Günlük seri", "${info.daily.streak(checkNotNull(run.day)).current} gün")
                }
                ReplayStat("Fethedilen farklı bölge", run.captured.toString())
                ReplayStat("Kuşatma", run.sieges.toString())
                ReplayStat("Elenen imparatorluk", run.eliminated.toString())
                if (run.mode == ReplayMode.SURVIVAL) ReplayStat("Ulaşılan tur", game.turn.toString())
            }
        }
        if (message != null) Text(message, color = Red)
        Button(onClick = {
            if (next) model.nextReplay() else model.startReplay(run.mode, retryDay = run.day)
        }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(49.dp)) {
            Text(if (next) "Sonraki mücadele" else "Yeniden başlat")
        }
        OutlinedButton(onClick = model::leaveReplayResult, enabled = !busy, modifier = Modifier.fillMaxWidth().height(47.dp)) {
            Text("Oyun modları")
        }
    }
}

@Composable
private fun ReplayStat(label: String, number: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Muted)
        Text(number, color = Ink, fontWeight = FontWeight.SemiBold)
    }
}

private fun ReplayMode.accent() = when (this) {
    ReplayMode.ENDLESS -> Mint
    ReplayMode.DAILY -> Gold
    ReplayMode.SURVIVAL -> Red
}

private fun ReplayMode.symbol() = when (this) {
    ReplayMode.ENDLESS -> MenuSymbol.ENDLESS
    ReplayMode.DAILY -> MenuSymbol.DAILY
    ReplayMode.SURVIVAL -> MenuSymbol.SURVIVAL
}
