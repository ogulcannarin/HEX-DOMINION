package com.hexdominion.game.ui.screens

import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hexdominion.game.core.model.*
import com.hexdominion.game.core.campaign.GoalType
import com.hexdominion.game.core.replay.ReplayMode
import com.hexdominion.game.core.replay.ReplayModes
import com.hexdominion.game.ui.components.*
import com.hexdominion.game.ui.components.HexBoard
import com.hexdominion.game.ui.animation.MoveAnimation
import com.hexdominion.game.core.engine.Foresight
import com.hexdominion.game.ui.theme.*
import com.hexdominion.game.viewmodel.*
import kotlinx.coroutines.delay

@Composable
internal fun GameScreen(ui: GameUiState, game: GameState, model: GameViewModel) {
    val enabled = ui.acceptsInput()
    val advanced = game.options != null
    val mission = game.campaign
    val run = ui.replay
    val limit = model.engine.turnLimit(game)
    val upgradeAvailable = advanced && mission?.definition?.upgrades != false
    val showPowers = advanced && mission?.definition?.powers?.isEmpty() != true
    val window = LocalWindowInfo.current.containerSize
    val compact = with(LocalDensity.current) { window.width.toDp() < 350.dp || window.height.toDp() < 640.dp }
    val settings = ui.preferences
    val animation = ui.animation

    val candidates = remember(game, enabled, ui.targeting) {
        if (enabled && ui.targeting == null) model.engine.candidates(game, Owner.PLAYER) else emptyMap()
    }
    val powerTargets = remember(game, ui.targeting, enabled) {
        val power = ui.targeting
        if (!enabled || power == null) emptySet() else game.cells.keys.filterTo(mutableSetOf()) {
            model.engine.inspectPower(game, GameAction.Activate(power, it)) == null
        }
    }
    val foresight = remember(model.engine) { Foresight(model.engine) }
    // Forecasts only matter while the player is deciding, so skip them during rival turns.
    val threats = remember(game, enabled) { if (enabled) foresight.threats(game) else emptySet() }
    val preview = remember(game, ui.selected, enabled, ui.targeting) {
        val selected = ui.selected
        if (!enabled || ui.targeting != null || selected == null) null else foresight.capture(game, selected)
    }
    val chosen = ui.selected?.let(game.cells::get)
    val check = remember(game, ui.selected) {
        ui.selected?.let { model.engine.inspect(game, it, Owner.PLAYER) }
    }
    val upgrade = if (upgradeAvailable && chosen?.owner == Owner.PLAYER) model.engine.inspectUpgrade(game, chosen.coordinate) else null
    val energy = game.energyOf(Owner.PLAYER)
    val maximum = model.engine.balance.maxEnergy
    val playerTerritory = remember(game.cells) { game.territory(Owner.PLAYER) }
    val enemyTerritory = remember(game.cells) { game.turnOrder.drop(1).sumOf(game::territory) }
    val turnState = when {
        game.outcome != null -> "Oyun sona erdi"
        advanced && !game.alive(Owner.PLAYER) -> "Elendin · maç sürüyor"
        animation?.power != null && ui.busy -> animation.power.power.title
        game.actor != Owner.PLAYER && animation?.captures?.firstOrNull()?.owner != Owner.PLAYER ->
            if (advanced) "${game.actor.factionName} oynuyor" else "Rakip oynuyor"
        ui.busy -> "Hamle işleniyor"
        game.tactics.capturesLeft != null -> "Yıldırım · ${game.tactics.capturesLeft} fetih"
        else -> "Sıra sende"
    }

    Column(Modifier.fillMaxSize().padding(horizontal = if (compact) 12.dp else 16.dp,
        vertical = if (compact) 6.dp else 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val masthead = when {
                    run?.mode == ReplayMode.SURVIVAL -> "DALGA ${run.stage} · TUR ${game.turn}"
                    run?.mode == ReplayMode.ENDLESS -> "MÜCADELE ${run.stage} · ${game.turn}/$limit"
                    run?.mode == ReplayMode.DAILY -> "GÜNLÜK · ${game.turn}/$limit"
                    mission != null -> "BÖLÜM ${mission.definition.id} · ${game.turn}/$limit"
                    advanced && compact -> "HEX DOMINION · ${game.turn}/$limit"
                    else -> "HEX DOMINION"
                }
                Text(masthead, fontSize = 12.sp, maxLines = 1, fontWeight = FontWeight.Bold,
                    letterSpacing = if (compact) 1.sp else 2.sp, color = Muted)
                Text(turnState, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Ink,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            CommandButton("Duraklat", model::pause, tone = Tone.SECONDARY, enabled = !ui.paused && game.outcome == null,
                height = 40.dp, fontSize = 13.sp, horizontalPadding = 12.dp)
        }
        Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
        HexPanel(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = if (compact) 7.dp else 10.dp),
            verticalArrangement = Arrangement.Top) {
            Column(Modifier.fillMaxWidth()) {
                if (advanced) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        for (owner in game.turnOrder) {
                            val count = remember(game.cells, owner) { game.territory(owner) }
                            Territory(if (owner == Owner.PLAYER) "Sen" else owner.factionName, count, owner.accent(),
                                active = game.actor == owner, motion = !settings.reducedMotion)
                        }
                    }
                    if (!compact && mission == null && run == null) {
                        Spacer(Modifier.height(2.dp))
                        Text("Tur ${game.turn} / $limit", color = Muted,
                            fontSize = 12.sp, modifier = Modifier.align(Alignment.End))
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Territory("Sen", playerTerritory, Blue, active = game.actor == Owner.PLAYER, motion = !settings.reducedMotion)
                        Territory("Rakip", enemyTerritory, Red, active = game.actor != Owner.PLAYER, motion = !settings.reducedMotion)
                        Territory("Tur", game.turn, Ink, "/ $limit")
                    }
                }
                Spacer(Modifier.height(if (compact) 4.dp else 7.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val income = if (advanced) model.engine.regeneration(game, Owner.PLAYER) else null
                    Text(income?.let { "Enerji · +$it/tur" } ?: "Enerji", color = Mint,
                        fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    AnimatedEnergy(energy, maximum, settings.reducedMotion,
                        Modifier.padding(horizontal = 9.dp).weight(1f).height(6.dp))
                    Text("$energy / $maximum", color = Mint, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
        if (mission != null) {
            val goals = mission.definition.mainGoals
            val active = goals.firstOrNull { !mission.met(game, it) } ?: goals.first()
            val counter = if (active.amount > 1 && active.type != GoalType.TIME) {
                " · ${mission.progress(game, active).coerceAtMost(active.amount)}/${active.amount}"
            } else ""
            Row(Modifier.fillMaxWidth().padding(top = 6.dp).background(Gold.copy(alpha = 0.10f), chamfer(7.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("HEDEF", color = Gold.copy(alpha = 0.7f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                Spacer(Modifier.width(8.dp))
                Text(active.description + counter, color = Gold, fontSize = 12.sp, maxLines = 2, fontWeight = FontWeight.SemiBold)
            }
        }
        if (run != null) {
            val remaining = if (run.mode == ReplayMode.SURVIVAL) ReplayModes.nextWaveTurn(run.stage) - game.turn else null
            Text(if (remaining == null) "Skor ${run.score}"
                else "Skor ${run.score} · $remaining tur sonra sınırda yeni tehdit",
                modifier = Modifier.padding(horizontal = 3.dp, vertical = 4.dp),
                color = if (remaining == null) Mint else Gold, fontSize = 12.sp)
            run.notice?.takeIf { remaining != null && remaining >= 5 }?.let {
                Text(it, color = Muted, fontSize = 11.sp, maxLines = 2,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            ui.replayMessage?.let { Text(it, color = Red, fontSize = 11.sp) }
        }
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(vertical = if (compact) 5.dp else 9.dp)
                .background(Brush.radialGradient(listOf(Color(0xFF1A2A48), Night.copy(alpha = 0.9f))), chamfer(18.dp))
                .border(1.dp, Line.copy(alpha = 0.65f), chamfer(18.dp)),
            contentAlignment = Alignment.Center
        ) {
            HexBoard(game, ui.selected, candidates, enabled, settings.reducedMotion, animation,
                { model.select(it, ui.revision) }, Modifier.fillMaxSize().padding(if (compact) 5.dp else 8.dp),
                powerTargets = powerTargets, motionActive = !ui.paused && ui.screen == Screen.GAME,
                missionTargets = mission?.marked.orEmpty(), siegePreview = preview?.siege.orEmpty(),
                cutPreview = preview?.cut.orEmpty(), threats = threats)
            animation?.let { BattleNotice(it, settings.reducedMotion, Modifier.align(Alignment.TopCenter).padding(top = 8.dp)) }
        }
        if (showPowers) {
            PowerPanel(game, ui, model)
            Spacer(Modifier.height(6.dp))
        }
        HexPanel(Modifier.fillMaxWidth(), accent = chosen?.owner?.accent() ?: ui.targeting?.accent,
            contentPadding = PaddingValues(if (compact) 10.dp else 13.dp), verticalArrangement = Arrangement.Top) {
            Column(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(10.dp).background(chosen?.owner?.accent() ?: Blue, chamfer(3.dp)))
                    Text(ui.targeting?.title ?: chosen?.terrain?.label ?: "Bölge seç", color = Ink, fontWeight = FontWeight.Bold,
                        fontSize = 18.sp, modifier = Modifier.weight(1f))
                    val costLabel = check?.cost?.let { "$it enerji" }
                    if (costLabel != null) {
                        val costColor = if (check.error == MoveError.LOW_ENERGY) Red else Mint
                        Text(costLabel, color = costColor, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                            modifier = Modifier.background(costColor.copy(alpha = 0.12f), chamfer(5.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp))
                    }
                }
                val hint = if (ui.targeting != null) {
                    if (ui.error == MoveError.INVALID_TARGET) "Vurgulu bir hedef seç."
                    else if (ui.targeting == Power.SHIELD) "Kalkan için dost bölge seç."
                    else "Sabotaj için komşu rakip bölge seç."
                } else when (check?.error) {
                    MoveError.LOW_ENERGY -> "Yetersiz enerji. Tur geçerek enerji biriktir."
                    MoveError.MOUNTAIN -> "Bu bölge geçilemez."
                    MoveError.NOT_ADJACENT -> "Önce komşu bir bölgeyi ele geçir."
                    else -> chosen?.let { cell ->
                        buildList {
                            add(cell.owner.label)
                            if (cell.owner != Owner.NEUTRAL) {
                                if (advanced) add("Sv. ${cell.level}")
                                add("${model.engine.defense(game, cell)} savunma")
                                if (advanced && cell.coordinate !in game.supplied(cell.owner)) add("İkmal kesik")
                            }
                            if (cell.energyProduction > 0 && (cell.owner == Owner.NEUTRAL ||
                                    cell.coordinate in game.supplied(cell.owner))) add("+${cell.energyProduction} enerji / tur")
                        }.joinToString(" · ")
                    } ?: "Vurgulu bir komşu bölgeye dokun."
                }
                val forecast = preview?.takeUnless { it.isEmpty }?.let {
                    listOfNotNull(
                        it.siege.size.takeIf { n -> n > 0 }?.let { n -> "Kuşatma: +$n bölge bedelsiz" },
                        it.cut.size.takeIf { n -> n > 0 }?.let { n -> "İkmal keser: $n rakip bölge" }
                    ).joinToString(" · ")
                }
                val capitalAtRisk = game.capitals[Owner.PLAYER] in threats
                // Forecasts replace the hint line instead of adding one, so the board never jumps.
                val alert = when {
                    ui.error != null || ui.targeting != null -> null
                    forecast != null && check?.error == null -> forecast to Gold
                    capitalAtRisk && chosen == null -> (if (showPowers || upgradeAvailable) "Başkentin saldırı altında! Kalkan ya da güçlendirme düşün."
                        else "Başkentin saldırı altında! Saldırı yolunu kapat.") to Red
                    else -> null
                }
                Text(alert?.first ?: hint, color = alert?.second ?: if (ui.error != null) Red else Muted, fontSize = 13.sp,
                    fontWeight = if (alert != null) FontWeight.Bold else FontWeight.Normal, maxLines = 2,
                    modifier = Modifier.padding(top = 2.dp).semantics { liveRegion = LiveRegionMode.Polite })
                Spacer(Modifier.height(if (compact) 5.dp else 8.dp))
                val padding = if (compact) 4.dp else 8.dp
                val actionFont = if (compact) 13.sp else 15.sp
                Row(horizontalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 10.dp)) {
                    CommandButton("Fethet", { model.capture(ui.revision) }, Modifier.weight(1.15f),
                        enabled = enabled && ui.targeting == null && check?.cost != null && check.error == null,
                        height = 50.dp, fontSize = actionFont, horizontalPadding = padding)
                    if (upgradeAvailable) {
                        CommandButton("Güçlendir", { model.upgrade(ui.revision) }, Modifier.weight(1.15f), Tone.SECONDARY,
                            accent = Mint, enabled = enabled && ui.targeting == null && upgrade?.cost != null && upgrade.error == null,
                            height = 50.dp, fontSize = 13.sp, horizontalPadding = 4.dp,
                            detail = upgrade?.cost?.let { "$it enerji" })
                    }
                    CommandButton("Tur geç", { model.pass(ui.revision) }, Modifier.weight(1f), Tone.SECONDARY,
                        enabled = enabled, height = 50.dp, fontSize = actionFont, horizontalPadding = padding)
                }
            }
        }
    }

    if (ui.paused) {
        AlertDialog(onDismissRequest = model::resume, shape = chamfer(16.dp), containerColor = PanelRaised,
            title = { Text("Oyun duraklatıldı", fontWeight = FontWeight.Black) },
            text = mission?.let { run -> { Text(run.definition.mainGoals.joinToString("\n") { it.description } +
                "\nBaşkentini kaybedersen veya süre dolarsa bölüm sona erer.") } },
            confirmButton = { CommandButton("Devam et", model::resume, icon = MenuSymbol.PLAY, height = 44.dp, fontSize = 15.sp) },
            dismissButton = { CommandButton(if (mission == null) "Ana menü" else "Kampanya", { model.show(when {
                run != null -> Screen.MODES
                mission != null -> Screen.CAMPAIGN
                else -> Screen.MENU
            }) }, tone = Tone.SECONDARY, height = 44.dp, fontSize = 14.sp) })
    }
}

@Composable
private fun PowerPanel(game: GameState, ui: GameUiState, model: GameViewModel) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Power.entries.filter { game.campaign?.definition?.powers?.contains(it) != false }.forEach { power ->
            val cooldown = game.tactics.cooldown(Owner.PLAYER, power, game.turn)
            val enabled = ui.acceptsInput() && model.engine.powerAvailability(game, power) == null
            val armed = ui.targeting == power
            val note = when {
                cooldown > 0 -> "$cooldown tur"
                armed -> "İptal"
                game.actor == Owner.PLAYER && game.tactics.spentPower -> "Bu tur"
                power == Power.OVERCHARGE && game.energyOf(Owner.PLAYER) == model.engine.balance.maxEnergy -> "Enerji dolu"
                else -> "Hazır"
            }
            HexPanel(Modifier.weight(1f).height(50.dp), accent = if (enabled || armed) power.accent else null,
                onClick = { model.power(power, ui.revision) }, enabled = enabled, selected = armed,
                contentPadding = PaddingValues(horizontal = 2.dp), verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(power.title, fontSize = 12.sp, maxLines = 1, fontWeight = FontWeight.Bold,
                    color = if (enabled || armed) power.accent else Muted.copy(alpha = 0.7f))
                Text(note, fontSize = 10.sp, maxLines = 1, color = if (armed) Ink else Muted)
            }
        }
    }
}

@Composable
private fun Territory(
    label: String, value: Int, accent: Color, suffix: String? = null, active: Boolean = false, motion: Boolean = false
) {
    val displayed by animateIntAsState(value, tween(if (motion) 280 else 0), label = "territory count")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (active) Box(Modifier.size(5.dp).background(accent, CircleShape))
        Text(label, color = Muted, fontSize = 13.sp)
        Text(displayed.toString(), color = accent, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
        if (suffix != null) Text(suffix, color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun BattleNotice(animation: MoveAnimation, reduced: Boolean, modifier: Modifier = Modifier) {
    var visible by remember(animation.id) { mutableStateOf(true) }
    var countTarget by remember(animation.id) { mutableIntStateOf(if (reduced) animation.siegeCount else 0) }
    LaunchedEffect(animation.id, reduced) {
        if (animation.siegeCount > 0 && !reduced) delay(110)
        countTarget = animation.siegeCount
        delay(maxOf(animation.visualDuration(reduced), 400).toLong())
        visible = false
    }
    if (!visible) return
    val owner = animation.captures.firstOrNull()?.owner
    val eventColor = when {
        animation.hasCapital || animation.siegeCount > 0 -> Gold
        animation.power != null -> animation.power.power.accent
        owner == Owner.PLAYER || animation.upgrade != null -> Blue
        else -> return
    }
    val text = when {
        animation.hasCapital -> "BAŞKENT FETHİ"
        animation.siegeCount > 0 -> animation.siegeTitle
        animation.power != null -> animation.power.power.title
        animation.upgrade != null -> "GÜÇLENDİRİLDİ"
        else -> "FETİH"
    }
    val regionCount by animateIntAsState(countTarget,
        tween(if (reduced) 0 else animation.duration / 2), label = "conquest tally")
    val details = when {
        animation.siegeCount > 0 -> if (regionCount > 0) "+$regionCount bölge" else null
        animation.spentEnergy > 0 -> "−${animation.spentEnergy} enerji"
        animation.bonusEnergy > 0 -> "+${animation.bonusEnergy} enerji"
        else -> null
    }
    Surface(modifier, shape = chamfer(9.dp), color = Panel.copy(alpha = 0.96f),
        border = androidx.compose.foundation.BorderStroke(1.dp, eventColor.copy(alpha = 0.7f))) {
        Row(Modifier.padding(horizontal = 11.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text, color = eventColor, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 0.7.sp)
            if (details != null) Text(details, color = Ink, fontSize = 11.sp)
        }
    }
}
