package com.hexdominion.game.core

import com.hexdominion.game.core.ai.EnemyAI
import com.hexdominion.game.core.engine.Foresight
import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.engine.SupplyLines
import com.hexdominion.game.core.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class ForesightTest {
    private val engine = GameEngine()
    private val foresight = Foresight(engine)
    private val ai = EnemyAI(engine)

    /** Mid-game positions with the player to move, reached by letting the AI play both sides. */
    private fun positions(): List<GameState> = buildList {
        for (seed in 1L..6L) {
            val options = MatchOptions(seed, opponents = (seed % 3 + 1).toInt(),
                size = MapSize.entries[(seed % 3).toInt()], difficulty = Difficulty.NORMAL)
            var state = engine.newGame(options)
            val random = Random(seed)
            repeat(60) {
                if (state.outcome != null || !state.alive(Owner.PLAYER)) return@repeat
                if (state.actor == Owner.PLAYER && it % 5 == 0) add(state)
                state = engine.play(state, state.actor, ai.choose(state, Difficulty.NORMAL, random)).state
            }
        }
        // The classic rules have no supply, so cover them too.
        var classic = engine.newGame(7)
        repeat(30) {
            if (classic.outcome != null) return@repeat
            if (classic.actor == Owner.PLAYER) add(classic)
            classic = engine.play(classic, classic.actor, ai.choose(classic, Difficulty.NORMAL)).state
        }
    }

    @Test fun capturePreviewMatchesWhatTheMoveReallyDoes() {
        var sieges = 0
        var cuts = 0
        for (state in positions()) {
            for (target in engine.candidates(state).keys) {
                val preview = foresight.capture(state, target)
                val funded = state.copy(energy = state.energy + (Owner.PLAYER to engine.balance.maxEnergy))
                val result = engine.play(funded, Owner.PLAYER, GameAction.Capture(target))
                assertNull(result.error)
                assertEquals(result.captures.filter { it.wave > 0 }.map { it.before.coordinate }.toSet(), preview.siege)
                if (state.options != null && result.eliminated == null) {
                    val taken = result.captures.map { it.before.coordinate }.toSet()
                    val lost = state.turnOrder.filter { it != Owner.PLAYER && state.alive(it) }.flatMap { rival ->
                        state.supplied(rival) - taken - SupplyLines.connected(result.state, rival)
                    }.toSet()
                    assertEquals(lost, preview.cut)
                }
                sieges += preview.siege.size
                cuts += preview.cut.size
            }
        }
        // The sample must exercise both forecasts, or the checks above prove little.
        assertTrue("no siege in sample", sieges > 0)
        assertTrue("no supply cut in sample", cuts > 0)
    }

    @Test fun everyTileTheNextRivalCanTakeIsFlagged() {
        var flagged = 0
        for (state in positions()) {
            val threats = foresight.threats(state)
            assertTrue(threats.all { state.cells.getValue(it).owner == Owner.PLAYER })
            val handed = engine.play(state, Owner.PLAYER, GameAction.Pass).state
            if (handed.outcome != null || handed.actor == Owner.PLAYER) continue
            val reachable = engine.candidates(handed, handed.actor).filter { (hex, cost) ->
                state.cells.getValue(hex).owner == Owner.PLAYER && cost <= handed.energyOf(handed.actor)
            }.keys
            assertTrue("missed ${reachable - threats}", threats.containsAll(reachable))
            flagged += threats.size
        }
        assertTrue(flagged > 0)
    }

    @Test fun illegalTargetsHaveNoPreview() {
        val state = engine.newGame(MatchOptions(3))
        val home = state.capitals.getValue(Owner.PLAYER)
        assertTrue(foresight.capture(state, home).isEmpty)
        val far = state.capitals.getValue(Owner.ENEMY_RED)
        assertTrue(foresight.capture(state, far).isEmpty)
        assertTrue(foresight.threats(state.copy(outcome = Outcome.LOSS)).isEmpty())
    }
}
