package com.hexdominion.game.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import com.hexdominion.game.ui.components.*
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
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 10.dp)) {
        ScreenHeader("Oyun modları", "Ana menü", { model.show(Screen.MENU) })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (message != null) Text(message, color = Red)
            HexPanel(Modifier.fillMaxWidth(), accent = Gold, selected = true, contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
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
                    Spacer(Modifier.height(2.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CommandButton(if (dailyRecord == null) "Başlat" else "Tekrar oyna",
                            { model.startReplay(ReplayMode.DAILY) }, Modifier.weight(1f), accent = Gold,
                            enabled = !busy, icon = MenuSymbol.PLAY, height = 46.dp, fontSize = 15.sp)
                        CommandButton("Rekorlar", { model.openReplayMode(ReplayMode.DAILY) }, Modifier.weight(0.8f),
                            Tone.SECONDARY, accent = Gold, enabled = !busy, height = 46.dp, fontSize = 14.sp)
                    }
                }
            }
            SectionTitle("Hikâye ve maç")
            ModeCard("Kampanya", "Beş dünyada 200 bölüm", MenuSymbol.CAMPAIGN, Blue, !busy) { model.show(Screen.CAMPAIGN) }
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ModeCard("Klasik", "Temel fetih kuralları", MenuSymbol.PLAY, Blue, !busy, Modifier.weight(1f).fillMaxHeight(), tall = true) { model.start() }
                ModeCard("Hızlı Maç", "Haritanı ve rakiplerini seç", MenuSymbol.MATCH, Mint, !busy, Modifier.weight(1f).fillMaxHeight(), tall = true) {
                    model.show(Screen.QUICK_MATCH)
                }
            }
            SectionTitle("Sonsuz modlar")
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
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 10.dp)) {
        ScreenHeader(mode.title, "Oyun modları", { model.show(Screen.MODES) }, accent = accent, eyebrow = mode.tagline()) {
            ModeIcon(mode.symbol(), accent, big = true)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DetailPanel("Nasıl oynanır?", accent) {
                for (line in mode.rules()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.padding(top = 7.dp).size(6.dp).background(accent, chamfer(2.dp)))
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
            CommandButton("Kayıttan devam et", { model.startReplay(mode, load = true) }, Modifier.fillMaxWidth(),
                accent = accent, enabled = !busy, icon = MenuSymbol.PLAY, height = 54.dp)
            Spacer(Modifier.height(12.dp))
            CommandButton("Yeni oyun", { model.startReplay(mode) }, Modifier.fillMaxWidth(), Tone.SECONDARY,
                accent = Red, enabled = !busy, height = 48.dp, fontSize = 15.sp, detail = "Kayıtlı oyun silinir")
        } else {
            val played = mode == ReplayMode.DAILY && info.daily.record(day) != null
            CommandButton(if (played) "Tekrar oyna" else "Başlat", { model.startReplay(mode) }, Modifier.fillMaxWidth(),
                accent = accent, enabled = !busy, icon = MenuSymbol.PLAY, height = 54.dp)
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
    HexPanel(Modifier.fillMaxWidth(), accent = accent, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title.uppercase(), color = accent, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.5.sp)
        content()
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
    Box(Modifier.background(Gold.copy(alpha = 0.12f), chamfer(5.dp)).padding(horizontal = 8.dp, vertical = 4.dp)) {
        Text("$hours:$minutes:$seconds", color = Gold, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.sp)
    }
}

@Composable
private fun ModeCard(
    title: String, description: String, symbol: MenuSymbol, accent: Color, enabled: Boolean,
    modifier: Modifier = Modifier, tall: Boolean = false, click: () -> Unit
) {
    if (tall) {
        // Half-width card: icon above the text so the description gets the full width.
        HexPanel(modifier.fillMaxWidth(), accent = accent, onClick = click, enabled = enabled,
            contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ModeIcon(symbol, accent)
                Spacer(Modifier.weight(1f))
                Chevron(accent)
            }
            Column {
                Text(title, color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(description, color = Muted, fontSize = 12.sp, lineHeight = 15.sp)
            }
        }
        return
    }
    HexPanel(modifier.fillMaxWidth(), accent = accent, onClick = click, enabled = enabled,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            ModeIcon(symbol, accent)
            Column(Modifier.weight(1f)) {
                Text(title, color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(description, color = Muted, fontSize = 12.sp, lineHeight = 15.sp)
            }
            Chevron(accent)
        }
    }
}

@Composable
private fun ModeIcon(symbol: MenuSymbol, accent: Color, big: Boolean = false) {
    val side = if (big) 52.dp else 38.dp
    Box(Modifier.size(side).background(accent.copy(alpha = .14f), chamfer(if (big) 10.dp else 7.dp)),
        contentAlignment = Alignment.Center) {
        MenuIcon(symbol, accent, Modifier.size(if (big) 28.dp else 21.dp))
    }
}

@Composable
private fun Chevron(accent: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(14.dp)) {
        val w = size.width
        val stroke = 2.dp.toPx()
        drawLine(accent.copy(alpha = 0.7f), androidx.compose.ui.geometry.Offset(w * 0.35f, w * 0.18f),
            androidx.compose.ui.geometry.Offset(w * 0.70f, w * 0.5f), stroke, androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(accent.copy(alpha = 0.7f), androidx.compose.ui.geometry.Offset(w * 0.70f, w * 0.5f),
            androidx.compose.ui.geometry.Offset(w * 0.35f, w * 0.82f), stroke, androidx.compose.ui.graphics.StrokeCap.Round)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text.uppercase(), color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
        modifier = Modifier.padding(top = 8.dp, start = 2.dp))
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
        HexPanel(Modifier.fillMaxWidth(), accent = accent, verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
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
        Spacer(Modifier.height(4.dp))
        CommandButton(if (next) "Sonraki mücadele" else "Yeniden başlat", {
            if (next) model.nextReplay() else model.startReplay(run.mode, retryDay = run.day)
        }, Modifier.fillMaxWidth(), accent = accent, enabled = !busy,
            icon = if (next) MenuSymbol.PLAY else MenuSymbol.REPLAY, height = 54.dp)
        CommandButton("Oyun modları", model::leaveReplayResult, Modifier.fillMaxWidth(), Tone.SECONDARY,
            enabled = !busy, height = 48.dp, fontSize = 15.sp)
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
