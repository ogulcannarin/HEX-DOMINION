package com.hexdominion.game.core

import com.hexdominion.game.core.ai.EnemyAI
import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.model.*
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class DuelLoopStudy {
    @Test fun countsRepeatedBoardsAndRecapturesOnThePairedSeeds() {
        val engine = GameEngine()
        val ai = EnemyAI(engine)
        var matches = 0
        var atLimit = 0
        var repeatedRounds = 0
        var roundSamples = 0
        var exchanges = 0
        for (size in MapSize.entries) for (difficulty in Difficulty.entries) for (seed in 0L until 6L) {
            val original = engine.newGame(MatchOptions(seed, 1, size, difficulty))
            for (first in original.turnOrder) {
                matches++
                val order = listOf(first) + original.turnOrder.filter { it != first }
                val random = order.associateWith { Random(seed xor ((it.ordinal + 1) * 918_271L)) }
                var state = original.copy(turnOrder = order, actor = first)
                val positions = ArrayDeque<List<Owner>>()
                val last = mutableMapOf<HexCoordinate, Triple<Owner, Owner, Int>>()
                var observedRound = 0
                while (state.outcome == null) {
                    if (state.actor == first && state.turn != observedRound) {
                        observedRound = state.turn
                        val position = original.grid.coordinates.map { state.cells.getValue(it).owner }
                        if (position in positions) repeatedRounds++
                        roundSamples++
                        positions.addLast(position)
                        if (positions.size > 4) positions.removeFirst()
                    }
                    val moved = engine.play(state, state.actor, ai.choose(state, difficulty, random.getValue(state.actor)))
                    check(moved.error == null)
                    for (capture in moved.captures) {
                        if (capture.before.owner == Owner.NEUTRAL) continue
                        val old = last[capture.before.coordinate]
                        if (old != null && old.first == capture.owner && old.second == capture.before.owner &&
                            state.turn - old.third <= 2) exchanges++
                        last[capture.before.coordinate] = Triple(capture.before.owner, capture.owner, state.turn)
                    }
                    state = moved.state
                }
                if (state.turn == engine.balance.maxTurns && state.turnOrder.count(state::alive) > 1) atLimit++
            }
        }
        assertEquals(108, matches)
        println("DUELS matches=$matches atLimit=$atLimit rounds=$roundSamples repeatingBoards=$repeatedRounds rapidRetakes=$exchanges")
    }
}
