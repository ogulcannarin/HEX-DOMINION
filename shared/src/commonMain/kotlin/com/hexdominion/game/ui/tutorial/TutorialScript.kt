package com.hexdominion.game.ui.tutorial

import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.hex.HexGrid
import com.hexdominion.game.core.model.*
import com.hexdominion.game.ui.animation.MoveAnimation

enum class Tone { INFO, GOOD, BAD, GOLD }

/** A short message pinned above a tile, or to the top of the board when [at] is null. */
data class Callout(val text: String, val tone: Tone = Tone.INFO, val at: HexCoordinate? = null, val big: Boolean = false)

/** One still of a tutorial lesson; the screen shows each frame for [millis] and then moves on. */
data class TutorialFrame(
    val game: GameState,
    val millis: Int,
    val energy: Int,
    val pointer: HexCoordinate? = null,
    val press: Boolean = false,
    val selected: HexCoordinate? = null,
    val candidates: Map<HexCoordinate, Int> = emptyMap(),
    val animation: MoveAnimation? = null,
    val callout: Callout? = null,
    val labels: Map<HexCoordinate, String> = emptyMap(),
    val blocked: HexCoordinate? = null,
    val highlight: Set<HexCoordinate> = emptySet(),
    val power: Power? = null
)

data class TutorialLesson(
    val title: String,
    val body: String,
    val frames: List<TutorialFrame>,
    val tag: String? = null,
    val powers: Boolean = false
)

/**
 * Scripted lessons played on real game states: every move goes through [GameEngine],
 * so the animations and numbers match what the player will see in a match.
 */
object TutorialScript {
    private val player = Owner.PLAYER
    private val red = Owner.ENEMY_RED
    private const val ADVANCED = "Hızlı maç ve kampanya"

    fun lessons(engine: GameEngine = GameEngine()): List<TutorialLesson> = listOf(
        capture(engine), energy(engine), terrain(engine), siege(engine),
        supply(engine), capital(engine), attackPowers(engine), defense(engine)
    )

    private fun capture(engine: GameEngine): TutorialLesson {
        val plain = HexCoordinate(-1, 1)
        val forest = HexCoordinate(0, 1)
        val s = Scene(engine, board(2, advanced = false, energy = 6,
            terrain = mapOf(forest to Terrain.FOREST, HexCoordinate(1, -1) to Terrain.CASTLE,
                HexCoordinate(1, 0) to Terrain.MOUNTAIN, HexCoordinate(0, -1) to Terrain.ENERGY),
            owners = mapOf(HexCoordinate(-1, 2) to player, HexCoordinate(2, -1) to red)))
        s.show(1700, Callout("Mavi bölgeler senin", at = HexCoordinate(-2, 2)))
        s.show(1500, Callout("Parlayan kenarlar fethedebileceğin komşular"))
        s.point(plain, 800)
        s.tap(plain, 1100, Callout("Ova · 1 enerji", at = plain))
        s.act(GameAction.Capture(plain), 1300, Callout("Fethedildi! −1 enerji", Tone.GOOD, plain))
        s.point(forest, 800)
        s.tap(forest, 1100, Callout("Orman · 2 enerji", at = forest))
        s.act(GameAction.Capture(forest), 1300, Callout("−2 enerji", Tone.GOOD, forest))
        s.show(1900, Callout("Sınırını adım adım genişlet"))
        return TutorialLesson("Bölge fethet",
            "Mavi bölgeler senin. Sınırına komşu bir altıgene dokun, ardından Fethet’e bas. Her fetih enerji harcar.",
            s.frames)
    }

    private fun energy(engine: GameEngine): TutorialLesson {
        val crystal = HexCoordinate(0, 1)
        val s = Scene(engine, board(2, advanced = false, energy = 3,
            terrain = mapOf(crystal to Terrain.ENERGY, HexCoordinate(0, -1) to Terrain.FOREST,
                HexCoordinate(1, -1) to Terrain.MOUNTAIN),
            owners = mapOf(HexCoordinate(-1, 2) to player, HexCoordinate(-1, 1) to player,
                HexCoordinate(2, -1) to red)))
        s.show(1700, Callout("Enerjin azaldı: 3", Tone.BAD))
        s.show(1500, Callout("Bu bir enerji bölgesi", Tone.GOOD, crystal), highlight = setOf(crystal))
        s.point(crystal, 800)
        s.tap(crystal, 1000, Callout("Enerji bölgesi · 2 enerji", at = crystal))
        val bonus = s.act(GameAction.Capture(crystal), 1600).bonusEnergy
        s.retitle(Callout("+$bonus enerji bonusu!", Tone.GOOD, crystal))
        val regeneration = engine.regeneration(s.state, player)
        val production = regeneration - engine.balance.turnRegeneration
        s.newTurn(2300, Callout("Yeni tur: +$regeneration enerji (${engine.balance.turnRegeneration} temel + $production üretim)", Tone.GOOD))
        s.show(1900, Callout("Enerji en fazla ${engine.balance.maxEnergy} birikir"))
        return TutorialLesson("Enerjini yönet",
            "Her yeni turda enerjin yenilenir. Enerji bölgeleri anında bonus verir ve elinde kaldıkça her tur ek enerji üretir.",
            s.frames)
    }

    private fun terrain(engine: GameEngine): TutorialLesson {
        val mountain = HexCoordinate(0, 1)
        val rival = HexCoordinate(0, 2)
        val s = Scene(engine, board(2, advanced = false, energy = 6,
            terrain = mapOf(HexCoordinate(-1, 0) to Terrain.FOREST, HexCoordinate(0, 0) to Terrain.CASTLE,
                mountain to Terrain.MOUNTAIN, HexCoordinate(1, -1) to Terrain.ENERGY),
            owners = mapOf(HexCoordinate(-1, 2) to player, HexCoordinate(-1, 1) to player,
                rival to red, HexCoordinate(2, -1) to red)))
        val costs = s.costs() + (mountain to "✕")
        s.show(2300, Callout("Her arazinin bedeli farklı"), labels = costs)
        s.point(mountain, 800, labels = costs)
        s.tap(mountain, 1500, Callout("Dağlardan geçilemez", Tone.BAD, mountain), labels = costs, blocked = mountain)
        val price = checkNotNull(engine.inspect(s.state, rival, player).cost)
        val defense = engine.defense(s.state, s.state.cells.getValue(rival))
        s.point(rival, 800, labels = costs)
        s.tap(rival, 1800, Callout("Rakip ovası: ${price - defense} + $defense savunma = $price", Tone.BAD, rival),
            labels = costs)
        s.act(GameAction.Capture(rival), 1500, Callout("Rakipten aldın!", Tone.GOOD, rival))
        s.show(1600, Callout("Kaleler pahalı ama sağlam", Tone.GOLD, HexCoordinate(0, 0)))
        return TutorialLesson("Araziyi oku",
            "Ova 1, orman 2, kale 3 enerji tutar. Rakibe ait bölgelerde savunma da bedele eklenir. Dağlardan geçilemez.",
            s.frames)
    }

    private fun siege(engine: GameEngine): TutorialLesson {
        val center = HexCoordinate(0, 0)
        val gap = HexCoordinate(2, 0)
        val grid = HexGrid.radius(3)
        val ring = grid.coordinates.filter { it.distance(center) == 2 && it != gap }
        val pocket = grid.coordinates.filter { it.distance(center) <= 1 }.toSet()
        val s = Scene(engine, board(3, advanced = false, energy = 4, grid = grid,
            terrain = mapOf(center to Terrain.CASTLE, HexCoordinate(0, -1) to Terrain.ENERGY,
                HexCoordinate(-1, 1) to Terrain.FOREST, HexCoordinate(-2, -1) to Terrain.MOUNTAIN,
                HexCoordinate(3, -1) to Terrain.FOREST),
            owners = ring.associateWith { player } + (HexCoordinate(1, 0) to red) + (HexCoordinate(2, -3) to red)))
        s.show(1900, Callout("Ortadaki alanı neredeyse çevirdin"), highlight = pocket)
        s.show(1500, Callout("Tek bir boşluk kaldı", Tone.GOLD, gap), highlight = setOf(gap))
        s.point(gap, 800)
        s.tap(gap, 900, Callout("Halkayı kapat", at = gap))
        val result = s.act(GameAction.Capture(gap), 2200)
        val taken = result.captures.count { it.wave > 0 }
        s.retitle(Callout("KUŞATMA! +$taken bölge bedelsiz", Tone.GOLD, big = true))
        s.show(2200, Callout("Başkentler ve dağlar kuşatmayla alınmaz"))
        return TutorialLesson("Kuşatma",
            "Bir alanın haritanın kenarına giden bütün yollarını kapat: içerideki bölgeler tek hamlede ve bedelsiz senin olur.",
            s.frames)
    }

    private fun supply(engine: GameEngine): TutorialLesson {
        val bridge = HexCoordinate(0, 0)
        val outpost = HexCoordinate(-1, 1)
        val s = Scene(engine, board(3, advanced = true, energy = 6,
            terrain = mapOf(outpost to Terrain.ENERGY, HexCoordinate(1, 1) to Terrain.MOUNTAIN,
                HexCoordinate(-1, -1) to Terrain.FOREST, HexCoordinate(2, 0) to Terrain.CASTLE),
            owners = mapOf(HexCoordinate(-2, 2) to player, HexCoordinate(-2, 1) to player,
                HexCoordinate(-1, 0) to player, HexCoordinate(2, -2) to red, HexCoordinate(1, -1) to red,
                bridge to red, HexCoordinate(0, 1) to red, outpost to red)))
        val chain = setOf(HexCoordinate(2, -2), HexCoordinate(1, -1), bridge)
        s.show(2000, Callout("Rakip bölgeleri başkentine bağlı", Tone.BAD, HexCoordinate(1, -1)), highlight = chain)
        s.point(bridge, 800)
        s.tap(bridge, 1100, Callout("İkmal hattını ortadan kes", at = bridge))
        s.act(GameAction.Capture(bridge), 1500, Callout("İkmal kesildi!", Tone.GOOD, bridge))
        val cost = checkNotNull(engine.inspect(s.state, outpost, player).cost)
        s.show(2300, Callout("Kesik çizgili bölgeler enerji üretmez", Tone.BAD, outpost))
        s.show(2300, Callout("Savunmaları düştü: artık $cost enerji", Tone.GOOD, outpost),
            labels = mapOf(outpost to "$cost"))
        return TutorialLesson("İkmal hattı",
            "Başkente bağlantısı kopan bölgeler kesik çizgiyle görünür. Enerji üretmezler ve daha kolay düşerler. Senin hattın için de geçerli!",
            s.frames, tag = ADVANCED)
    }

    private fun capital(engine: GameEngine): TutorialLesson {
        val target = HexCoordinate(2, -2)
        val s = Scene(engine, board(2, advanced = false, energy = 7,
            terrain = mapOf(HexCoordinate(0, 0) to Terrain.CASTLE, HexCoordinate(0, 1) to Terrain.FOREST,
                HexCoordinate(-1, 0) to Terrain.MOUNTAIN),
            owners = listOf(HexCoordinate(-1, 2), HexCoordinate(-2, 1), HexCoordinate(-1, 1), HexCoordinate(0, 0),
                HexCoordinate(1, -1)).associateWith { player } +
                mapOf(HexCoordinate(2, -1) to red, HexCoordinate(1, -2) to red)))
        s.show(1800, Callout("Rakip başkent", Tone.BAD, target), highlight = setOf(target))
        val price = checkNotNull(engine.inspect(s.state, target, player).cost)
        s.point(target, 800)
        s.tap(target, 1300, Callout("Başkent · $price enerji", Tone.GOLD, target))
        s.act(GameAction.Capture(target), 2600, Callout("ZAFER!", Tone.GOLD, big = true))
        s.show(2100, Callout("Kendi başkentini de koru!", Tone.BAD, HexCoordinate(-2, 2)))
        return TutorialLesson("Başkenti düşür",
            "Rakibin başkentini fethedince imparatorluğu çöker. Başkentler kuşatmayla alınamaz; tur sınırında en çok bölgesi olan kazanır.",
            s.frames)
    }

    private fun attackPowers(engine: GameEngine): TutorialLesson {
        val rival = HexCoordinate(0, 0)
        val first = HexCoordinate(-2, 0)
        val second = HexCoordinate(-1, 0)
        val s = Scene(engine, board(2, advanced = true, energy = 3,
            terrain = mapOf(HexCoordinate(0, 1) to Terrain.FOREST, HexCoordinate(1, 0) to Terrain.MOUNTAIN),
            owners = mapOf(HexCoordinate(-1, 2) to player, HexCoordinate(-1, 1) to player,
                HexCoordinate(-2, 1) to player, HexCoordinate(1, -1) to red, rival to red)))
        val rule = engine.balance.powers
        s.show(1900, Callout("Her tur bir özel güç kullanabilirsin"))
        s.act(GameAction.Activate(Power.OVERCHARGE), 1900,
            Callout("Enerji patlaması: +${rule.getValue(Power.OVERCHARGE).amount} enerji", Tone.GOOD), power = Power.OVERCHARGE)
        s.freshTurn()
        s.act(GameAction.Activate(Power.BLITZ), 1700,
            Callout("Yıldırım: bu tur ${rule.getValue(Power.BLITZ).amount} fetih!", Tone.GOOD), power = Power.BLITZ)
        s.point(first, 700, power = Power.BLITZ)
        s.tap(first, 600, power = Power.BLITZ)
        s.act(GameAction.Capture(first), 1000, Callout("1", Tone.GOOD, first), power = Power.BLITZ)
        s.point(second, 600, power = Power.BLITZ)
        s.tap(second, 600, power = Power.BLITZ)
        s.act(GameAction.Capture(second), 1300, Callout("2", Tone.GOOD, second), power = Power.BLITZ)
        s.freshTurn()
        val before = checkNotNull(engine.inspect(s.state, rival, player).cost)
        s.show(1500, Callout("Rakip bölge: $before enerji", Tone.BAD, rival), labels = mapOf(rival to "$before"),
            power = Power.SABOTAGE)
        s.point(rival, 700, power = Power.SABOTAGE, labels = mapOf(rival to "$before"))
        s.act(GameAction.Activate(Power.SABOTAGE, rival), 1900, power = Power.SABOTAGE)
        val after = checkNotNull(engine.inspect(s.state, rival, player).cost)
        s.retitle(Callout("Sabotaj: savunma kırıldı", Tone.GOOD, rival), labels = mapOf(rival to "$after"))
        s.tap(rival, 600, power = Power.SABOTAGE, labels = mapOf(rival to "$after"))
        s.act(GameAction.Capture(rival), 1600, Callout("Sadece $after enerjiyle aldın!", Tone.GOOD, rival),
            power = Power.SABOTAGE)
        return TutorialLesson("Saldırı güçleri",
            "Güç kullanmak hamle sayılmaz. Enerji patlaması anında enerji verir, Yıldırım iki fetih hakkı tanır, Sabotaj rakibin savunmasını kırar.",
            s.frames, tag = ADVANCED, powers = true)
    }

    private fun defense(engine: GameEngine): TutorialLesson {
        val front = HexCoordinate(-1, 1)
        val s = Scene(engine, board(2, advanced = true, energy = 6,
            terrain = mapOf(HexCoordinate(0, 2) to Terrain.FOREST, HexCoordinate(-1, 0) to Terrain.MOUNTAIN),
            owners = mapOf(HexCoordinate(-1, 2) to player, front to player, HexCoordinate(-2, 1) to player,
                HexCoordinate(0, 1) to player, HexCoordinate(1, -1) to red, HexCoordinate(1, 0) to red,
                HexCoordinate(0, 0) to red)))
        fun threat() = mapOf(front to "${checkNotNull(engine.inspect(s.state, front, red).cost)}")
        val shield = engine.balance.powers.getValue(Power.SHIELD)
        s.show(2000, Callout("Rakip bu bölgeye saldırabilir", Tone.BAD, front), labels = threat(),
            highlight = setOf(front))
        s.point(front, 800, labels = threat(), power = Power.SHIELD)
        s.act(GameAction.Activate(Power.SHIELD, front), 1900,
            Callout("Kalkan: ${shield.duration} tur +${shield.amount} savunma", Tone.GOOD, front), power = Power.SHIELD)
        s.retitle(Callout("Rakip için daha pahalı", Tone.GOOD, front), labels = threat(), millis = 1700)
        s.tap(front, 800, Callout("Güçlendir", at = front), labels = threat())
        s.act(GameAction.Upgrade(front), 1800, Callout("Güçlendirme: kalıcı savunma", Tone.GOLD, front))
        s.retitle(Callout("Ama bu turki hamleni harcar", Tone.BAD), labels = threat(), millis = 2100)
        return TutorialLesson("Savun",
            "Kalkan bir bölgene birkaç tur ek savunma verir. Güçlendirme kalıcıdır ama o turki hamlenin yerine geçer.",
            s.frames, tag = ADVANCED, powers = true)
    }

    private fun board(
        radius: Int, advanced: Boolean, energy: Int,
        terrain: Map<HexCoordinate, Terrain> = emptyMap(),
        owners: Map<HexCoordinate, Owner> = emptyMap(),
        grid: HexGrid = HexGrid.radius(radius)
    ): GameState {
        val balance = GameEngine().balance
        val capitals = mapOf(player to HexCoordinate(-radius, radius), red to HexCoordinate(radius, -radius))
        val cells = grid.coordinates.associateWith { hex ->
            val capital = capitals.entries.firstOrNull { it.value == hex }?.key
            if (capital != null) balance.cell(hex, Terrain.CAPITAL, capital)
            else balance.cell(hex, terrain[hex] ?: Terrain.PLAIN, owners[hex] ?: Owner.NEUTRAL)
        }
        return GameState(grid, cells, listOf(player, red), capitals, mapOf(player to energy, red to 6),
            options = if (advanced) MatchOptions(seed = 1) else null)
    }

    private class Scene(private val engine: GameEngine, var state: GameState) {
        val frames = mutableListOf<TutorialFrame>()
        private var pointer: HexCoordinate? = null
        private var energy = state.energyOf(Owner.PLAYER)

        fun costs(): Map<HexCoordinate, String> = candidates().mapValues { "${it.value}" }

        fun show(millis: Int, callout: Callout? = null, labels: Map<HexCoordinate, String> = emptyMap(),
                 highlight: Set<HexCoordinate> = emptySet(), power: Power? = null) {
            pointer = null
            add(millis, callout, labels = labels, highlight = highlight, power = power)
        }

        fun point(hex: HexCoordinate, millis: Int, callout: Callout? = null,
                  labels: Map<HexCoordinate, String> = emptyMap(), power: Power? = null) {
            pointer = hex
            add(millis, callout, labels = labels, power = power)
        }

        fun tap(hex: HexCoordinate, millis: Int, callout: Callout? = null,
                labels: Map<HexCoordinate, String> = emptyMap(), blocked: HexCoordinate? = null, power: Power? = null) {
            pointer = hex
            add(millis, callout, press = true, selected = hex, labels = labels, blocked = blocked, power = power)
        }

        fun act(action: GameAction, millis: Int, callout: Callout? = null, power: Power? = null): MoveResult {
            val prior = state.copy(actor = Owner.PLAYER)
            val result = engine.play(prior, Owner.PLAYER, action)
            check(result.error == null) { "Tutorial move $action failed: ${result.error}" }
            state = result.state
            energy = state.energyOf(Owner.PLAYER)
            add(millis, callout, animation = MoveAnimation.from(0, prior, result), power = power)
            return result
        }

        /** Replaces the callout of the last frame, or adds a follow-up frame when [millis] is given. */
        fun retitle(callout: Callout, labels: Map<HexCoordinate, String>? = null, millis: Int? = null) {
            val last = frames.removeAt(frames.lastIndex)
            if (millis == null) frames.add(last.copy(callout = callout, labels = labels ?: last.labels))
            else {
                frames.add(last)
                frames.add(last.copy(millis = millis, callout = callout, labels = labels ?: emptyMap(),
                    animation = null, press = false, selected = null, blocked = null))
            }
        }

        fun newTurn(millis: Int, callout: Callout) {
            energy = (energy + engine.regeneration(state, Owner.PLAYER)).coerceAtMost(engine.balance.maxEnergy)
            state = state.copy(actor = Owner.PLAYER, energy = state.energy + (Owner.PLAYER to energy))
            pointer = null
            add(millis, callout)
        }

        /** Starts a new player turn so the next power is ready again. */
        fun freshTurn() {
            state = state.copy(actor = Owner.PLAYER, tactics = TurnTactics(effects = state.tactics.effects))
        }

        private fun candidates() = engine.candidates(state, Owner.PLAYER)

        private fun add(
            millis: Int, callout: Callout?, press: Boolean = false, selected: HexCoordinate? = null,
            animation: MoveAnimation? = null, labels: Map<HexCoordinate, String> = emptyMap(),
            blocked: HexCoordinate? = null, highlight: Set<HexCoordinate> = emptySet(), power: Power? = null
        ) {
            frames.add(TutorialFrame(state, millis, energy, pointer, press, selected,
                if (state.outcome == null) candidates() else emptyMap(), animation, callout, labels, blocked,
                highlight, power))
        }
    }
}
