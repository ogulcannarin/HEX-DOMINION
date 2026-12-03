package com.hexdominion.game.core

import com.hexdominion.game.core.ai.EnemyAI
import com.hexdominion.game.core.campaign.*
import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.model.*
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class CampaignSimulationTest {
    private val engine = GameEngine()
    private val enemy = EnemyAI(engine)
    private val blue = Owner.PLAYER

    private enum class Approach(val tactics: Double, val stars: Double, val reserve: Double) {
        DIRECT(1.35, 0.55, 0.16), ECONOMY(1.0, 1.3, 1.0), SELECTIVE(1.2, 1.6, 0.42)
    }

    @Test fun threeStrategiesExerciseEveryLevel() {
        val began = System.nanoTime()
        val levels = CampaignCatalog.builtIn.levels
        val runsByWorld = IntArray(5)
        val winsByWorld = IntArray(5)
        val winsByStrategy = IntArray(3)
        val unsolved = mutableListOf<Int>()
        val shortOfThree = mutableListOf<Int>()
        var actions = 0
        var deadline = 0
        val filter = System.getProperty("hex.campaign.levels")?.split(',')?.map(String::toInt)?.toSet()
        for (level in levels.filter { filter == null || it.id in filter }) {
            var highest = 0
            val traces = mutableListOf<String>()
            for (method in Approach.entries) {
                val (game, steps) = simulate(level, method)
                val stars = checkNotNull(game.campaign).starsEarned(game)
                highest = maxOf(highest, stars)
                if (filter != null) traces += "$method ${game.outcome} t${game.turn} alive=${game.alive(blue)} " +
                    (level.mainGoals + level.stars.second).joinToString { goal ->
                        "${goal.type}=${game.campaign?.progress(game, goal)}/${goal.amount}"
                    }
                runsByWorld[level.world.ordinal]++
                if (game.outcome == Outcome.WIN) {
                    winsByWorld[level.world.ordinal]++
                    winsByStrategy[method.ordinal]++
                }
                if (game.turn == level.maxTurns && game.outcome == Outcome.LOSS && game.alive(blue)) deadline++
                actions += steps
            }
            if (highest == 0) unsolved += level.id
            if (highest < 3) shortOfThree += level.id
            if (filter != null) println("CAMPAIGN_LEVEL ${level.id} best=$highest " + traces.joinToString(" | "))
        }
        println("CAMPAIGN runs=${runsByWorld.sum()} wins=${winsByWorld.sum()} actions=$actions deadlineLosses=$deadline")
        println("CAMPAIGN worldRuns=${runsByWorld.toList()} worldWins=${winsByWorld.toList()} strategyWins=${winsByStrategy.toList()}")
        println("CAMPAIGN unsolved=$unsolved shortOfThree=$shortOfThree seconds=${(System.nanoTime() - began) / 1_000_000_000.0}")
        if (filter == null) assertEquals(600, runsByWorld.sum())
        assertTrue("Unsolved levels: $unsolved", unsolved.isEmpty())
        assertTrue("Levels without a three-star solution: $shortOfThree", shortOfThree.isEmpty())
    }

    private fun simulate(level: LevelDefinition, method: Approach): Pair<GameState, Int> {
        val random = Random(level.seed xor (method.ordinal * 19_991L))
        var state = engine.newGame(level)
        var actions = 0
        val budget = level.maxTurns * state.turnOrder.size * 3
        while (state.outcome == null && actions < budget) {
            val action = if (state.actor == blue) choose(state, method)
                else enemy.choose(state, level.difficulty, random)
            val result = engine.play(state, state.actor, action)
            assertNull("Level ${level.id}, turn ${state.turn}, ${state.actor}: $action", result.error)
            state = result.state
            assertTrue(state.energy.values.all { it in 0..engine.balance.maxEnergy })
            actions++
        }
        assertNotNull("Unfinished level ${level.id} $method", state.outcome)
        assertTrue(state.turn <= level.maxTurns)
        return state to actions
    }

    private fun choose(state: GameState, style: Approach): GameAction {
        val run = checkNotNull(state.campaign)
        val goals = run.definition.mainGoals
        val extras = run.definition.stars.second
        val all = goals + extras
        val money = state.energyOf(blue)
        val captures = engine.candidates(state)
        val missing = all.filter { !run.met(state, it) && it.type !in listOf(GoalType.TIME, GoalType.HOLD, GoalType.RESERVE, GoalType.UPGRADE) }
        val routes = missing.associateWith { goal -> distances(state, targets(state, run, goal.type)) }
        val playerCells = state.cells.values.filter { it.owner == blue }
        fun valueOf(hex: HexCoordinate, cost: Int): Double {
            val focus = missing.sumOf { goal ->
                val trail = routes.getValue(goal)
                val distance = trail[hex] ?: return@sumOf 0.0
                val importance = if (goal in goals) 1.0 else style.stars * 0.62
                val closest = playerCells.minOf { trail[it.coordinate] ?: 99 }
                val delta = (closest - distance).coerceIn(0, 2)
                (7.0 / (1 + distance) + delta * 2.7) * importance
            }
            val cell = state.cells.getValue(hex)
            val connected = state.grid.neighborsOf(hex).any { it in state.supplied(blue) }
            val neighbors = state.grid.neighborsOf(hex).map(state.cells::getValue)
            val room = neighbors.count { it.owner == Owner.NEUTRAL && it.terrain != Terrain.MOUNTAIN }
            val hostile = neighbors.count { it.owner != blue && it.owner != Owner.NEUTRAL }
            val growth = if (missing.any { it.type == GoalType.LAND }) room * 0.85 - hostile * 1.1 else 0.0
            val energy = cell.energyProduction * (if (money < 6) 2.7 else 0.8) * style.reserve
            return focus * style.tactics + energy + growth + (if (connected) 1.0 else 0.0) - cost * (0.47 + 0.2 * style.reserve)
        }
        val candidates = captures.entries.filter { it.value <= money }.sortedByDescending { valueOf(it.key, it.value) }.take(9)
        val options = candidates.map { GameAction.Capture(it.key) }.toMutableList<GameAction>()
        if (run.definition.upgrades && state.tactics.capturesLeft == null) {
            val home = state.capitals.getValue(blue)
            val toUpgrade = listOf(home) + playerCells.filter { it.terrain in listOf(Terrain.CASTLE, Terrain.ENERGY) }
                .map(HexCell::coordinate).take(2)
            options.addAll(toUpgrade.filter { engine.inspectUpgrade(state, it).error == null }.map(GameAction::Upgrade))
        }
        options.add(GameAction.Pass)

        val evaluated = options.map { action ->
            val result = engine.play(state, blue, action)
            check(result.error == null)
            val next = result.state
            val nextRun = checkNotNull(next.campaign)
            val immediate = when (action) {
                is GameAction.Capture -> valueOf(action.coordinate, result.spentEnergy)
                is GameAction.Upgrade -> if (action.coordinate == state.capitals[blue]) 0.6 else -0.7
                else -> 0.0
            }
            val mission = goals.sumOf { goal ->
                val gain = nextRun.progress(next, goal).coerceAtMost(goal.amount) -
                    run.progress(state, goal).coerceAtMost(goal.amount)
                gain * when (goal.type) {
                    GoalType.LAND -> 4.0
                    GoalType.ENERGY -> 11.0
                    GoalType.FORTS, GoalType.UPGRADE -> 16.0
                    GoalType.SIEGE, GoalType.CUT, GoalType.CAPITAL, GoalType.ELIMINATE -> 24.0
                    else -> 0.0
                }
            }
            val extra = style.stars * extras.sumOf { goal ->
                val gain = nextRun.progress(next, goal).coerceAtMost(goal.amount) -
                    run.progress(state, goal).coerceAtMost(goal.amount)
                gain * if (goal.type == GoalType.RESERVE) 1.2 else 13.0
            }
            val danger = if (next.outcome != null) 0.0 else threat(next)
            val victory = when (next.outcome) {
                Outcome.LOSS -> -9000.0
                Outcome.WIN -> when (nextRun.starsEarned(next)) {
                    3 -> 9000.0
                    2 -> if (style == Approach.DIRECT) 8000.0 else 24.0
                    else -> if (style == Approach.DIRECT || state.turn >= run.definition.maxTurns - 1) 6000.0
                        else if (style == Approach.SELECTIVE) -150.0 else 1.0
                }
                else -> 0.0
            }
            val material = if (action is GameAction.Capture) 1.2 + result.captures.size * 0.83
                else if (action == GameAction.Pass && money < 5) 1.1 * style.reserve else 0.0
            action to immediate + mission + extra + material + victory - danger
        }.sortedByDescending { it.second }
        val best = evaluated.first()
        if (best.second >= 1000.0 || state.tactics.spentPower) return best.first
        val finish = best.first is GameAction.Capture
        if (money < 6 && engine.powerAvailability(state, Power.OVERCHARGE) == null && (finish || candidates.isEmpty())) {
            return GameAction.Activate(Power.OVERCHARGE)
        }
        val target = (best.first as? GameAction.Capture)?.coordinate
        if (target != null && state.cells.getValue(target).owner != Owner.NEUTRAL && captures.getValue(target) >= 4) {
            val sabotage = GameAction.Activate(Power.SABOTAGE, target)
            if (engine.inspectPower(state, sabotage) == null) return sabotage
        }
        if (threat(state) > 1.0 && best.second < 45) {
            val shield = GameAction.Activate(Power.SHIELD, state.capitals.getValue(blue))
            if (engine.inspectPower(state, shield) == null) return shield
        }
        if (finish && candidates.size >= 2 && money >= 6 && style != Approach.ECONOMY &&
            engine.powerAvailability(state, Power.BLITZ) == null) {
            return GameAction.Activate(Power.BLITZ)
        }
        return best.first
    }

    private fun threat(state: GameState): Double {
        val home = state.capitals.getValue(blue)
        return state.turnOrder.asSequence().filter { it != blue && state.alive(it) }.sumOf { owner ->
            val cost = engine.inspect(state, home, owner).cost ?: return@sumOf 0.0
            val budget = state.energyOf(owner) + if (state.turn > 1) engine.regeneration(state, owner) else 0
            if (cost <= budget && cost <= engine.balance.maxEnergy) 105.0 else 12.0
        }
    }

    private fun targets(state: GameState, run: CampaignRun, type: GoalType): Set<HexCoordinate> = when (type) {
        GoalType.CAPITAL -> setOf(state.capitals.getValue(Owner.ENEMY_RED))
        GoalType.ELIMINATE -> state.capitals.filterKeys { it != blue && state.alive(it) }.values.toSet()
        GoalType.CUT -> run.marked.filter { state.cells.getValue(it).owner.let { owner -> owner != blue && owner != Owner.NEUTRAL } }.toSet()
        GoalType.SIEGE -> run.marked.filter { it !in run.forts && state.cells.getValue(it).owner != blue }.toSet()
        GoalType.FORTS -> run.forts.filter { state.cells.getValue(it).owner != blue }.toSet()
        GoalType.ENERGY -> state.cells.values.filter { it.terrain == Terrain.ENERGY && it.owner != blue }.map(HexCell::coordinate).toSet()
        else -> emptySet()
    }

    private fun distances(state: GameState, targets: Set<HexCoordinate>): Map<HexCoordinate, Int> {
        val result = targets.associateWith { 0 }.toMutableMap()
        val frontier = ArrayDeque(targets)
        while (frontier.isNotEmpty()) {
            val hex = frontier.removeFirst()
            val distance = result.getValue(hex) + 1
            for (neighbor in state.grid.neighborsOf(hex)) {
                if (neighbor !in result && state.cells.getValue(neighbor).terrain != Terrain.MOUNTAIN) {
                    result[neighbor] = distance
                    frontier.addLast(neighbor)
                }
            }
        }
        return result
    }
}
