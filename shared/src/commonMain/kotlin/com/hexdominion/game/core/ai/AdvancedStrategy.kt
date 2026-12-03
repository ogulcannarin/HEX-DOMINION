package com.hexdominion.game.core.ai

import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.engine.SupplyLines
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.model.*
import kotlin.random.Random

enum class Strategy { EXPANSION, ENERGY, DEFENSE, SIEGE, SUPPLY_CUT, ATTACK, UPGRADE, POWER, WAIT }
data class Decision(val action: GameAction, val strategy: Strategy)

internal class AdvancedStrategy(private val engine: GameEngine) {
    private data class Option(val decision: Decision, val score: Double, val result: GameState? = null)

    fun decide(state: GameState, difficulty: Difficulty, random: Random): Decision {
        val choices = mainOptions(state, difficulty)
        val best = choices.first()
        val power = if (!state.tactics.spentPower) powers(state, difficulty, best, random) else null
        if (power != null) return power
        return if (difficulty == Difficulty.EASY && choices.size > 1 && best.score < 500 && random.nextInt(4) == 0) {
            choices.take(4).random(random).decision
        } else best.decision
    }

    private fun mainOptions(state: GameState, difficulty: Difficulty): List<Option> {
        if (state.outcome != null) return listOf(Option(Decision(GameAction.Pass, Strategy.WAIT), 0.0))
        val actor = state.actor
        val affordable = engine.candidates(state).filterValues { it <= state.energyOf(actor) }
        val strategic = difficulty != Difficulty.EASY
        val home = state.capitals.getValue(actor)
        val threatened = threat(state, actor, home)
        val enemies = state.turnOrder.filter { it != actor && state.alive(it) }
        val exchanges = state.duelCaptures.asSequence().filter { state.turn - it.turn <= 5 }
            .groupingBy { it.coordinate }.eachCount().filterValues { it >= 2 }
        val route = capitalRoutes(state, enemies, exchanges)
        val front = state.supplied(actor).minOfOrNull { route[it] ?: Int.MAX_VALUE } ?: Int.MAX_VALUE
        val hasProduction = engine.regeneration(state, actor) >=
            engine.balance.advancedTurnRegeneration + engine.balance.advancedProductionCap
        val energyNeed = if (hasProduction) 0.24 else if (state.energyOf(actor) >= 8) 0.65 else 1.0
        val captures = affordable.map { (hex, price) ->
            val cell = state.cells.getValue(hex)
            val neighbors = state.grid.neighborsOf(hex).map(state.cells::getValue)
            val isCapital = enemies.any { state.capitals[it] == hex }
            val open = neighbors.count { it.owner != actor && it.terrain != Terrain.MOUNTAIN }
            val friendly = neighbors.count { it.owner == actor }
            val attack = cell.owner != Owner.NEUTRAL
            val defends = attack && hex.distance(home) == 1
            val distance = route[hex] ?: 30
            val connected = state.grid.neighborsOf(hex).any { it in state.supplied(actor) }
            val progress = if (connected && front != Int.MAX_VALUE) (front - distance).coerceIn(0, 1) else 0
            val preparation = if (strategic) siegePreparation(state, hex, actor) else 0.0
            val exchanged = if (strategic && attack && !isCapital && !defends && affordable.size > 1) {
                exchanges[hex] ?: 0
            } else 0
            val relayCut = if (strategic && attack && !isCapital && hex in state.supplied(cell.owner)) {
                (state.supplied(cell.owner).size - SupplyLines.connected(state, cell.owner, excluded = hex).size - 1)
                    .coerceAtLeast(0)
            } else 0
            val strategy = when {
                isCapital -> Strategy.ATTACK
                defends -> Strategy.DEFENSE
                relayCut > 0 -> Strategy.SUPPLY_CUT
                cell.energyProduction > 0 -> Strategy.ENERGY
                preparation >= 1.6 -> Strategy.SIEGE
                attack -> Strategy.ATTACK
                else -> Strategy.EXPANSION
            }
            val value = if (isCapital) 500.0 else {
                2.1 + open * 0.46 + friendly * 0.28 - price * 0.53 +
                    cell.energyProduction * (if (strategic) 2.4 else 1.55) * energyNeed +
                    if (strategic) (if (attack) 1.25 else 0.0) + 7.0 / (1 + distance) + progress * 4.5 +
                        preparation + relayCut * 1.2 + (if (defends) 6.0 else 0.0) -
                        (if (exchanged >= 2 && relayCut == 0) (exchanged * 2.0).coerceAtMost(9.0) else 0.0)
                    else 0.0
            }
            Option(Decision(GameAction.Capture(hex), strategy), value)
        }.sortedByDescending { it.score }

        val examined = captures.take(if (strategic) 6 else 4).map { option ->
            val move = option.decision.action as GameAction.Capture
            val result = engine.play(state, actor, move)
            val after = result.state
            val cut = if (strategic && state.cells.getValue(move.coordinate).owner != Owner.NEUTRAL) {
                enemies.filter { after.alive(it) }.sumOf { enemy ->
                    val afterCount = after.supplied(enemy).size
                    val actuallyLost = state.territory(enemy) - after.territory(enemy)
                    (state.supplied(enemy).size - afterCount - actuallyLost).coerceAtLeast(0)
                }
            } else 0
            val penalty = if (strategic && after.outcome == null) {
                9.0 * threat(after, actor, home) + if (move.coordinate !in after.supplied(actor)) 1.4 else 0.0
            } else 0.0
            val tag = when {
                cut > 0 -> Strategy.SUPPLY_CUT
                result.captures.size > 1 -> Strategy.SIEGE
                else -> option.decision.strategy
            }
            option.copy(decision = option.decision.copy(strategy = tag), result = after,
                score = option.score + cut * 3.3 + (result.captures.size - 1) * 4.2
                    + result.bonusEnergy * 0.35 - penalty)
        }
        val upgrades = if (state.tactics.capturesLeft != null) emptyList() else {
            state.cells.values.asSequence().filter { it.owner == actor && it.level < 3 }
                .mapNotNull { cell ->
                    val price = engine.inspectUpgrade(state, cell.coordinate).takeIf { it.error == null }?.cost
                        ?: return@mapNotNull null
                    val neighbors = state.grid.neighborsOf(cell.coordinate)
                    val exposed = neighbors.count { state.cells.getValue(it).owner in enemies }
                    val capital = cell.coordinate == home
                    val critical = capital || cell.energyProduction > 0
                    if (exposed == 0 && !capital) return@mapNotNull null
                    val relay = if (strategic && exposed > 0 && !capital && cell.coordinate in state.supplied(actor)) {
                        (state.supplied(actor).size - SupplyLines.connected(state, actor, cell.coordinate).size - 1)
                            .coerceAtLeast(0)
                    } else 0
                    val gain = when {
                        capital && threatened > 0 -> {
                            // A fortification matters most when it changes an enemy's attack window.
                            val upgraded = engine.play(state, actor, GameAction.Upgrade(cell.coordinate)).state
                            val prevented = threatened - threat(upgraded, actor, home)
                            2.0 + prevented * 18.0
                        }
                        (critical || relay > 0) && exposed > 0 -> 4.4 + exposed * 0.55 + relay * 0.8
                        capital -> 1.1
                        else -> exposed * 0.73
                    }
                    val score = gain - price * 0.48 - (cell.level - 1) * 1.1 -
                        (if (difficulty == Difficulty.EASY) 1.0 else 0.0)
                    if (score < 0.5) null else Option(Decision(GameAction.Upgrade(cell.coordinate),
                        if (capital && threatened > 0) Strategy.DEFENSE else Strategy.UPGRADE), score)
                }.sortedByDescending { it.score }.take(3).toList()
        }
        val ranked = (examined + upgrades + Option(Decision(GameAction.Pass, Strategy.WAIT), 0.05))
            .sortedByDescending { it.score }
        if (difficulty != Difficulty.HARD) return ranked
        return ranked.take(5).map { option ->
            val after = option.result ?: engine.play(state, actor, option.decision.action).state
            if (after.outcome != null || after.actor == actor) option
            else option.copy(score = option.score + forecast(after, actor, home, route) * 1.28)
        }.sortedByDescending { it.score }
    }

    private fun powers(state: GameState, difficulty: Difficulty, best: Option, random: Random): Decision? {
        if (best.score >= 500 || difficulty == Difficulty.EASY && random.nextInt(3) == 0) return null
        val actor = state.actor
        val home = state.capitals.getValue(actor)
        val enemies = state.turnOrder.filter { it != actor && state.alive(it) }
        val hasThreat = threat(state, actor, home) > 0
        val targets = engine.candidates(state)
        val available = buildList {
            add(GameAction.Activate(Power.BLITZ))
            add(GameAction.Activate(Power.OVERCHARGE))
            val exposed = state.cells.values.asSequence().filter { cell ->
                cell.owner == actor && state.grid.neighborsOf(cell.coordinate).any { state.cells.getValue(it).owner in enemies }
            }.sortedByDescending { if (it.coordinate == home) 8 else it.energyProduction + it.level }
                .take(2)
            exposed.forEach { add(GameAction.Activate(Power.SHIELD, it.coordinate)) }
            targets.entries.asSequence().filter { state.cells.getValue(it.key).owner in enemies }
                .sortedByDescending {
                    val cell = state.cells.getValue(it.key)
                    (if (it.key in state.capitals.values) 20 else 0) +
                        engine.defense(state, cell) + cell.energyProduction * 2 +
                        if (it.value > state.energyOf(actor)) 3 else 0
                }.take(4).forEach { add(GameAction.Activate(Power.SABOTAGE, it.key)) }
        }

        return available.asSequence().filter { engine.inspectPower(state, it) == null }.map { action ->
            val activated = engine.play(state, actor, action)
            val adjusted = activated.state
            val score = when (action.power) {
                Power.BLITZ -> {
                    val first = best.decision.action
                    if (first !is GameAction.Capture) 0.0 else {
                        val follow = engine.play(adjusted, actor, first).state
                        if (follow.outcome != null || follow.actor != actor) 0.0 else {
                            val second = mainOptions(follow, Difficulty.NORMAL).first()
                            if (second.decision.action !is GameAction.Capture) 0.0 else {
                                val tactical = second.decision.strategy in listOf(
                                    Strategy.SUPPLY_CUT, Strategy.SIEGE, Strategy.DEFENSE
                                )
                                val target = (second.decision.action as GameAction.Capture).coordinate
                                val reserve = follow.energyOf(actor) - (engine.inspect(follow, target).cost ?: 0)
                                second.score.coerceIn(0.0, 10.0) * 0.26 +
                                    (if (second.score >= 500) 14.0 else if (tactical) 2.2 else 0.0) -
                                    (if (reserve < 3 && !tactical && second.score < 500) 1.55 else 0.0)
                            }
                        }
                    }
                }
                Power.OVERCHARGE -> {
                    val follow = mainOptions(adjusted, Difficulty.NORMAL).first()
                    val enablesCapture = (follow.decision.action as? GameAction.Capture)?.let {
                        engine.inspect(state, it.coordinate).error == MoveError.LOW_ENERGY
                    } == true
                    activated.bonusEnergy * 0.95 + if (enablesCapture) 1.9 else 0.0
                }
                Power.SHIELD -> {
                    val target = checkNotNull(action.target)
                    val before = threat(state, actor, target)
                    val after = threat(adjusted, actor, target)
                    val protectsCapital = target == home && hasThreat
                    if (protectsCapital) (before - after) * 10.0 + before * 3.0
                    else (before - after) * 6.0 + state.cells.getValue(target).energyProduction * before * 2.0
                }
                Power.SABOTAGE -> {
                    val target = checkNotNull(action.target)
                    val old = engine.inspect(state, target)
                    val new = engine.inspect(adjusted, target)
                    val opensAttack = old.error == MoveError.LOW_ENERGY && new.error == null
                    val ranked = mainOptions(adjusted, if (difficulty == Difficulty.HARD) Difficulty.HARD else Difficulty.NORMAL)
                    val candidate = ranked.firstOrNull { it.decision.action == GameAction.Capture(target) }
                    val saving = (old.cost ?: 0) - (new.cost ?: 0)
                    if (new.error != null || candidate == null || saving <= 0) 0.0
                    else (if (opensAttack) 4.3 else 0.95) +
                        (if (target in state.capitals.values) 10.0 else 0.0) +
                        saving * 1.13 - (ranked.first().score - candidate.score) * 0.8 -
                        (if (!opensAttack && state.energyOf(actor) >= 9 && target !in state.capitals.values) 0.65 else 0.0)
                }
            }
            action to score
        }.filter { it.second >= if (difficulty == Difficulty.EASY) 4.0 else 2.7 }
            .maxByOrNull { it.second }?.let { Decision(it.first, Strategy.POWER) }
    }

    private fun siegePreparation(state: GameState, hex: HexCoordinate, actor: Owner): Double =
        state.grid.neighborsOf(hex).asSequence().filter {
            !state.grid.isBorder(it) && state.cells.getValue(it).let { cell ->
                cell.owner != actor && cell.terrain != Terrain.MOUNTAIN && cell.terrain != Terrain.CAPITAL
            }
        }.map { around -> state.grid.neighborsOf(around).count { state.cells.getValue(it).owner == actor } }
            .filter { it >= 3 }.sumOf { (it - 2) * 0.8 }

    private fun threat(state: GameState, owner: Owner, target: HexCoordinate): Double =
        state.grid.neighborsOf(target).map { state.cells.getValue(it).owner }.toSet()
            .filter { it != owner && state.alive(it) }.sumOf { enemy ->
                val cost = engine.inspect(state, target, enemy).cost ?: return@sumOf 0.0
                val enemyEnergy = state.energyOf(enemy)
                when {
                    cost <= enemyEnergy -> 1.0
                    cost <= minOf(engine.balance.maxEnergy, enemyEnergy + engine.regeneration(state, enemy)) -> 0.55
                    else -> 0.15
                }
            }

    private fun forecast(state: GameState, owner: Owner, home: HexCoordinate, route: Map<HexCoordinate, Int>): Double {
        val enemy = state.actor
        val immediate = engine.inspect(state, home, enemy)
        if (immediate.error == null) return -65.0
        val replies = engine.candidates(state, enemy).asSequence().filter { it.value <= state.energyOf(enemy) }
            .map { (hex, cost) ->
                val cell = state.cells.getValue(hex)
                val disrupts = if (cell.owner == owner) 1.3 else 0.0
                val nearness = 5.0 / (1 + hex.distance(home))
                hex to disrupts + nearness + cell.energyProduction - cost * 0.25
            }.sortedByDescending { it.second }.take(3).toList()
        if (replies.isEmpty()) return continuation(state, owner, route)
        return replies.minOf { (hex, score) ->
                val reply = engine.play(state, enemy, GameAction.Capture(hex)).state
                if (!reply.alive(owner)) return@minOf -65.0
                val tilesLost = state.territory(owner) - reply.territory(owner)
                val supplyLost = (state.supplied(owner).size - reply.supplied(owner).size - tilesLost).coerceAtLeast(0)
                continuation(reply, owner, route) - score * 0.3 - tilesLost * 1.55 - supplyLost * 1.5
        }
    }

    private fun continuation(state: GameState, owner: Owner, route: Map<HexCoordinate, Int>): Double {
        if (state.outcome != null) return if (state.winner == owner) 12.0 else 0.0
        val supplied = state.supplied(owner)
        val front = supplied.minOfOrNull { route[it] ?: 30 } ?: 30
        val budget = (state.energyOf(owner) + if (state.actor == owner) 0 else engine.regeneration(state, owner))
            .coerceAtMost(engine.balance.maxEnergy)
        return engine.candidates(state, owner).asSequence().filter { it.value <= budget }.maxOfOrNull { (hex, price) ->
            if (state.capitals.any { (rival, target) -> rival != owner && state.alive(rival) && target == hex }) {
                13.0
            } else {
                val distance = route[hex] ?: 30
                val connects = state.grid.neighborsOf(hex).any { it in supplied }
                val advance = if (connects) (front - distance).coerceIn(0, 2) else 0
                val production = if (budget < 7) state.cells.getValue(hex).energyProduction else 0
                advance * 3.9 + 4.1 / (1 + distance) + production * 0.8 - price * 0.1
            }
        }?.coerceAtLeast(0.0) ?: 0.0
    }

    private fun capitalRoutes(
        state: GameState, enemies: List<Owner>, exchanges: Map<HexCoordinate, Int>
    ): Map<HexCoordinate, Int> {
        val distances = enemies.associate { state.capitals.getValue(it) to 0 }.toMutableMap()
        val frontier = ArrayDeque(distances.keys)
        while (frontier.isNotEmpty()) {
            val hex = frontier.removeFirst()
            val next = distances.getValue(hex) + 1 + (exchanges[hex] ?: 0).coerceAtMost(4)
            for (neighbor in state.grid.neighborsOf(hex)) {
                if (next < (distances[neighbor] ?: Int.MAX_VALUE) && state.cells.getValue(neighbor).terrain != Terrain.MOUNTAIN) {
                    distances[neighbor] = next
                    frontier.addLast(neighbor)
                }
            }
        }
        return distances
    }
}
