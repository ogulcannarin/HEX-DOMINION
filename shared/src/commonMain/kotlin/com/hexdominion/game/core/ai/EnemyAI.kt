package com.hexdominion.game.core.ai

import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.model.*
import kotlin.random.Random

class EnemyAI(private val engine: GameEngine) {
    private val strategy = AdvancedStrategy(engine)

    fun choose(state: GameState, difficulty: Difficulty, random: Random = Random.Default): GameAction {
        if (state.options != null) return strategy.decide(state, difficulty, random).action
        if (state.outcome != null) return GameAction.Pass
        val available = affordable(state)
        if (available.isEmpty()) return GameAction.Pass
        if (difficulty == Difficulty.EASY && random.nextInt(4) == 0) {
            return GameAction.Capture(available.keys.random(random))
        }
        val ranked = available.map { (coordinate, cost) ->
            evaluate(state, coordinate, cost, difficulty != Difficulty.EASY)
        }.sortedByDescending { it.score }
        val best = if (difficulty == Difficulty.HARD) ranked.take(5).maxBy { candidate ->
            val response = candidate.result.state
            if (response.outcome != null) candidate.score else {
                val reply = affordable(response).map { (coordinate, cost) ->
                    evaluate(response, coordinate, cost, strategic = true).score
                }.maxOrNull() ?: 0.0
                candidate.score - reply * 0.75
            }
        } else ranked.first()
        return GameAction.Capture(best.coordinate)
    }

    fun decide(state: GameState, difficulty: Difficulty, random: Random = Random.Default): Decision =
        if (state.options != null) strategy.decide(state, difficulty, random)
        else Decision(choose(state, difficulty, random), Strategy.EXPANSION)

    private fun affordable(state: GameState): Map<HexCoordinate, Int> =
        engine.candidates(state).filterValues { it <= state.energyOf(state.actor) }

    private data class Candidate(val coordinate: HexCoordinate, val score: Double, val result: MoveResult)

    private fun evaluate(state: GameState, coordinate: HexCoordinate, cost: Int, strategic: Boolean): Candidate {
        val actor = state.actor
        val result = engine.play(state, actor, GameAction.Capture(coordinate))
        val cell = state.cells.getValue(coordinate)
        if (cell.terrain == Terrain.CAPITAL) return Candidate(coordinate, 1000.0, result)

        val neighbors = state.grid.neighborsOf(coordinate).map(state.cells::getValue)
        val owned = neighbors.count { it.owner == actor }
        val expanding = neighbors.count { it.owner == Owner.NEUTRAL && it.terrain != Terrain.MOUNTAIN }
        var score = expanding * 0.7 + owned * 0.35 - cost * 0.8
        if (strategic) {
            val home = state.capitals.getValue(actor)
            val opposing = state.capitals.filter { (owner, hex) ->
                owner != actor && state.cells.getValue(hex).owner == owner
            }.values
            val hostileNeighbors = neighbors.count { it.owner != actor && it.owner != Owner.NEUTRAL }
            score += cell.energyProduction * 3 + result.bonusEnergy * 0.5
            score += (result.captures.size - 1) * 4.5
            score += 6.0 / (1.0 + opposing.minOf { it.distance(coordinate) })
            score += 2.5 * hostileNeighbors / (1.0 + home.distance(coordinate))
            score -= hostileNeighbors * 0.65
            score += owned * hostileNeighbors * 0.3
            val reply = result.state
            if (reply.outcome == null && engine.inspect(reply, home).error == null) score -= 16
        }
        return Candidate(coordinate, score, result)
    }
}
