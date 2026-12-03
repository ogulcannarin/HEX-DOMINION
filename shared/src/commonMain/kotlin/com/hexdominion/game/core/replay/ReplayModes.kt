package com.hexdominion.game.core.replay

import com.hexdominion.game.core.campaign.CampaignCatalog
import com.hexdominion.game.core.campaign.GoalType
import com.hexdominion.game.core.campaign.LevelDefinition
import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.hex.HexGrid
import com.hexdominion.game.core.model.*
import kotlinx.datetime.LocalDate
import kotlin.random.Random

enum class ReplayMode(val title: String, val persistent: Boolean) {
    ENDLESS("Sonsuz Fetih", true), DAILY("Günlük Mücadele", false), SURVIVAL("Hayatta Kalma", true)
}

enum class DailyKind(val title: String, internal val template: Int) {
    CAPITAL("Süreli başkent fethi", 10), LAND("Bölge kontrolü", 35),
    SIEGE("Büyük kuşatma", 40), ENERGY("Enerji yönetimi", 54),
    FORTS("Kale fethi", 49), RIVALS("Çoklu rakip", 60),
    SUPPLY("İkmal kesme", 59), POWERS("Sınırlı güç", 51),
    DEFENSE("Başkent savunması", 73)
}

data class DailyMission(val day: LocalDate, val kind: DailyKind, val game: GameState)

data class ReplayRun(
    val mode: ReplayMode,
    val seed: Long,
    val stage: Int = 1,
    val completed: Int = 0,
    val score: Long = 0,
    val captured: Long = 0,
    val sieges: Long = 0,
    val eliminated: Long = 0,
    val scoredCells: Set<HexCoordinate> = emptySet(),
    val scoredEmpires: Set<Owner> = emptySet(),
    val day: LocalDate? = null,
    val dailyKind: DailyKind? = null,
    val notice: String? = null
) {
    init {
        require(stage >= 1 && completed >= 0 && score >= 0 && captured >= 0 && sieges >= 0 && eliminated >= 0)
        require((mode == ReplayMode.DAILY) == (day != null && dailyKind != null))
    }
}

data class ReplayCheckpoint(val run: ReplayRun, val game: GameState)

class ReplayModes(private val engine: GameEngine) {
    private val catalog get() = CampaignCatalog.builtIn

    fun endless(seed: Long, stage: Int = 1): GameState {
        require(stage >= 1)
        val tier = when (stage) {
            in 1..3 -> 0
            in 4..7 -> 1
            in 8..13 -> 2
            else -> 3
        }
        val roll = mix(seed, stage.toLong())
        val choices = endlessTemplates[tier]
        val base = escalate(template(choices[roll.mod(choices.size.toLong()).toInt()]), stage)
        return generated(base, roll, Difficulty.entries[tier.coerceAtMost(2)])
    }

    /**
     * Past the last template tier the maps stop getting harder on their own, so later stages
     * keep tightening the energy balance: rivals start richer first, then the player starts poorer.
     */
    internal fun escalate(base: LevelDefinition, stage: Int): LevelDefinition {
        val pressure = (stage - LAST_TIER_STAGE).coerceAtLeast(0)
        if (pressure == 0) return base
        val enemy = (base.enemyEnergy + (pressure + 1) / 2).coerceAtMost(engine.balance.maxEnergy)
        val surplus = (pressure + 1) / 2 - (enemy - base.enemyEnergy)
        val player = (base.startingEnergy - surplus / 3).coerceAtLeast(minOf(base.startingEnergy, MIN_PLAYER_ENERGY))
        return base.copy(enemyEnergy = enemy, startingEnergy = player)
    }

    fun daily(day: LocalDate): DailyMission {
        val seed = dailySeed(day)
        val kind = DailyKind.entries[day.toEpochDay().mod(DailyKind.entries.size.toLong()).toInt()]
        val base = template(kind.template)
        return DailyMission(day, kind, generated(base, seed xor base.seed, base.difficulty))
    }

    fun new(mode: ReplayMode, seed: Long, day: LocalDate): ReplayCheckpoint = when (mode) {
        ReplayMode.ENDLESS -> ReplayCheckpoint(ReplayRun(mode, seed), endless(seed))
        ReplayMode.SURVIVAL -> {
            val game = engine.newGame(MatchOptions(seed, 1, MapSize.LARGE, Difficulty.EASY))
            ReplayCheckpoint(ReplayRun(mode, seed), game.copy(survival = true))
        }
        ReplayMode.DAILY -> {
            val mission = daily(day)
            ReplayCheckpoint(ReplayRun(mode, dailySeed(day), day = day, dailyKind = mission.kind), mission.game)
        }
    }

    fun next(checkpoint: ReplayCheckpoint): ReplayCheckpoint {
        val (run, game) = checkpoint
        require(run.mode == ReplayMode.ENDLESS && game.outcome == Outcome.WIN)
        val stage = run.stage + 1
        return ReplayCheckpoint(run.copy(stage = stage, scoredCells = emptySet(), scoredEmpires = emptySet()), endless(run.seed, stage))
    }

    fun advance(run: ReplayRun, previous: GameState, move: MoveResult): ReplayCheckpoint {
        require(move.error == null)
        var game = move.state
        var updated = ReplayScoring.move(run, previous.actor, move)
        if (run.mode == ReplayMode.SURVIVAL && game.outcome == null &&
            game.turn > previous.turn && game.turn == nextWaveTurn(run.stage)) {
            val contested = game.turnOrder.any { it != Owner.PLAYER && game.alive(it) }
            val stage = run.stage + 1
            val arrival = deployWave(game, stage)
            game = arrival.first
            updated = ReplayScoring.wave(updated, contested).copy(stage = stage, notice = arrival.second)
        }
        return ReplayCheckpoint(updated, game)
    }

    fun opponentRandom(run: ReplayRun, game: GameState): Random =
        Random(mix(run.seed, game.stats.moves.toLong() * 7 + game.actor.ordinal + run.stage.toLong() * 19))

    private fun deployWave(game: GameState, stage: Int): Pair<GameState, String> {
        val difficulty = when (stage) {
            1, 2 -> Difficulty.EASY
            3, 4 -> Difficulty.NORMAL
            else -> Difficulty.HARD
        }
        val options = checkNotNull(game.options).copy(difficulty = difficulty)
        val surge = waveSurge(stage)
        // Every rival alive when the wave lands is re-armed, so later waves strike sooner.
        val armed = game.energy.mapValues { (owner, value) ->
            if (owner == Owner.PLAYER || !game.alive(owner)) value
            else (value + surge).coerceAtMost(engine.balance.maxEnergy)
        }
        val revised = game.copy(options = options, energy = armed)
        // A new empire joins only existing neutral terrain and cannot act before the player.
        val faction = Owner.entries.drop(2).firstOrNull { !game.alive(it) }
        if (faction == null) return revised to "Rakipler mevcut cephelerde baskıyı sürdürüyor."
        val home = game.capitals.getValue(Owner.PLAYER)
        val neutral = game.cells.values.filter {
            it.owner == Owner.NEUTRAL && it.terrain in setOf(Terrain.PLAIN, Terrain.FOREST) &&
                it.coordinate !in game.capitals.values && it.coordinate.distance(home) >= 4
        }.mapTo(linkedSetOf(), HexCell::coordinate)
        val camp = neutral.filter { game.grid.isBorder(it) }
            .filter { hex -> game.grid.neighborsOf(hex).none { game.cells.getValue(it).owner == Owner.PLAYER } }
            .filter { hex -> game.grid.neighborsOf(hex).any { it in neutral } }
            .maxByOrNull { it.distance(home) }
            ?: return revised to "Güvenli bir çıkarma noktası kalmadı. Mevcut cepheleri koru."
        val post = game.grid.neighborsOf(camp).first { it in neutral }
        val roster = Owner.entries.drop(1).filter { it in game.turnOrder || it == faction }
        val cells = game.cells + (camp to engine.balance.cell(camp, Terrain.CAPITAL, faction)) +
            (post to engine.balance.cell(post, Terrain.PLAIN, faction))
        return revised.copy(
            grid = HexGrid(game.grid.coordinates),
            cells = cells,
            turnOrder = roster,
            capitals = game.capitals + (faction to camp),
            energy = armed + (faction to (4 + surge).coerceAtMost(engine.balance.maxEnergy)),
            tactics = game.tactics.copy(
                readyOnTurn = game.tactics.readyOnTurn.filterKeys { it.first != faction },
                effects = game.tactics.effects.filterNot { it.caster == faction }),
            options = options.copy(opponents = roster.size - 1)
        ) to when (faction) {
            Owner.ENEMY_RED -> "Kırmızı imparatorluk sınırda yeniden konuşlandı."
            Owner.ENEMY_YELLOW -> "Sarı imparatorluk sınırda yeni bir cephe açtı."
            else -> "Mor imparatorluk sınırda yeni bir cephe açtı."
        }
    }

    private fun template(id: Int): LevelDefinition = checkNotNull(catalog[id])

    private fun generated(base: LevelDefinition, seed: Long, difficulty: Difficulty): GameState {
        val varied = base.copy(seed = seed, difficulty = difficulty, tutorial = null,
            variant = seed.mod(24L).toInt())
        val board = engine.newGame(varied)
        if (validStart(board)) return board
        val original = engine.newGame(base.copy(difficulty = difficulty))
        if (validStart(original)) return original
        return engine.newGame(template(1))
    }

    internal fun validStart(game: GameState): Boolean {
        val mission = game.campaign ?: return false
        if (mission.definition.mainGoals.all { mission.met(game, it) } ||
            engine.candidates(game).values.none { it <= game.energyOf(Owner.PLAYER) }) return false
        val start = game.capitals.getValue(Owner.PLAYER)
        val reachable = mutableSetOf(start)
        val pending = ArrayDeque(listOf(start))
        while (pending.isNotEmpty()) {
            game.grid.neighborsOf(pending.removeFirst()).forEach {
                if (game.cells.getValue(it).terrain != Terrain.MOUNTAIN && reachable.add(it)) pending.addLast(it)
            }
        }
        return reachable.containsAll(game.capitals.values + mission.marked) &&
            mission.definition.mainGoals.all { goal ->
                when (goal.type) {
                    GoalType.ENERGY -> reachable.count { game.cells.getValue(it).terrain == Terrain.ENERGY } >= goal.amount
                    GoalType.FORTS -> mission.forts.size >= goal.amount
                    GoalType.LAND -> reachable.size >= goal.amount
                    else -> true
                }
            }
    }

    companion object {
        const val DAILY_GENERATOR_VERSION = 1
        private const val WAVE_LENGTH = 6
        private val endlessTemplates = listOf(
            listOf(6, 9, 14, 18, 20, 24, 29),
            listOf(35, 39, 40, 51, 52, 54, 59),
            listOf(71, 73, 78, 82, 84, 95, 100, 108),
            listOf(144, 150, 154, 161, 169, 180, 190, 200)
        )

        private const val LAST_TIER_STAGE = 14
        private const val MIN_PLAYER_ENERGY = 3

        fun nextWaveTurn(stage: Int): Int = stage * WAVE_LENGTH + 1

        /** Energy each rival receives when wave [stage] arrives: +1 at wave 2, up to +6 from wave 12. */
        fun waveSurge(stage: Int): Int = (stage / 2).coerceIn(0, 6)
        fun dailySeed(day: LocalDate): Long = mix(0x484558444159L xor DAILY_GENERATOR_VERSION.toLong(), day.toEpochDay())

        private fun mix(seed: Long, index: Long): Long {
            var value = seed + index * -7046029254386353131L
            value = (value xor (value ushr 30)) * -4658895280553007687L
            value = (value xor (value ushr 27)) * -7723592293110705685L
            return value xor (value ushr 31)
        }
    }
}
