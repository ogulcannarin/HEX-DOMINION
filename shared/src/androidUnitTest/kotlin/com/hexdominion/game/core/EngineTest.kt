package com.hexdominion.game.core

import com.hexdominion.game.core.ai.EnemyAI
import com.hexdominion.game.core.balance.GameBalanceConfig
import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class EngineTest {
    private val engine = GameEngine()
    private val player = Owner.PLAYER
    private val enemy = Owner.ENEMY_RED

    @Test fun rejectsNonAdjacentSelfMountainOutsideAndUnfundedMovesWithoutMutation() {
        val state = engine.newGame(12)
        val target = engine.candidates(state).keys.first()
        val mountainState = withCell(state, target, Terrain.MOUNTAIN)
        val empty = state.copy(energy = state.energy + (player to 0))
        val cases = listOf(
            Triple(state, state.capitals.getValue(enemy), MoveError.NOT_ADJACENT),
            Triple(state, state.capitals.getValue(player), MoveError.OWNED),
            Triple(state, HexCoordinate(140, 20), MoveError.OUTSIDE),
            Triple(mountainState, target, MoveError.MOUNTAIN),
            Triple(empty, target, MoveError.LOW_ENERGY)
        )
        for ((before, coordinate, error) in cases) {
            val result = engine.play(before, player, GameAction.Capture(coordinate))
            assertSame(before, result.state)
            assertEquals(error, result.error)
        }
    }

    @Test fun directEnergyCapturePaysCostGivesBonusThenProducesOnNextTurn() {
        val before = engine.newGame(12)
        val energy = engine.candidates(before).keys.first { before.cells.getValue(it).terrain == Terrain.ENERGY }
        val capture = engine.play(before, player, GameAction.Capture(energy))
        assertEquals(2, capture.bonusEnergy)
        assertEquals(6, capture.state.energyOf(player))
        assertEquals(6, capture.state.energyOf(enemy))
        assertEquals(enemy, capture.state.actor)
        assertEquals(player, capture.state.cells.getValue(energy).owner)
        val next = engine.play(capture.state, enemy, GameAction.Pass).state
        assertEquals(9, next.energyOf(player))
        assertEquals(2, next.turn)
        val after = engine.play(engine.play(next, player, GameAction.Pass).state, enemy, GameAction.Pass).state
        assertEquals(10, after.energyOf(player))
        assertEquals(8, after.energyOf(enemy))
    }

    @Test fun ownedCastleAddsDefenseAndConsumesEnergy() {
        val initial = engine.newGame(12)
        val target = engine.candidates(initial).keys.first()
        val neutral = withCell(initial, target, Terrain.CASTLE)
        val fortified = withCell(initial, target, Terrain.CASTLE, enemy)
        assertEquals(3, engine.inspect(neutral, target).cost)
        assertEquals(6, engine.inspect(fortified, target).cost)
        val result = engine.play(fortified, player, GameAction.Capture(target))
        assertEquals(0, result.state.energyOf(player))
        assertEquals(player, result.state.cells.getValue(target).owner)
    }

    @Test fun repeatedActionsDuringOpponentTurnHaveNoEffect() {
        val before = engine.newGame(6)
        val target = engine.candidates(before).keys.first()
        val first = engine.play(before, player, GameAction.Capture(target)).state
        for (index in 0 until 100) {
            val action = if (index % 2 == 0) GameAction.Capture(target) else GameAction.Pass
            val duplicate = engine.play(first, player, action)
            assertEquals(MoveError.WRONG_TURN, duplicate.error)
            assertSame(first, duplicate.state)
        }
        assertEquals(1, first.stats.moves)
    }

    @Test fun eitherSideCanCaptureOpposingCapitalAndEndTheGame() {
        val initial = engine.newGame(12)
        for ((attacker, defender, outcome) in listOf(
            Triple(player, enemy, Outcome.WIN), Triple(enemy, player, Outcome.LOSS)
        )) {
            val target = initial.capitals.getValue(defender)
            val foothold = initial.grid.neighborsOf(target).first()
            val before = withCell(initial, foothold, Terrain.PLAIN, attacker).copy(actor = attacker)
            val after = engine.play(before, attacker, GameAction.Capture(target)).state
            assertEquals(outcome, after.outcome)
            assertEquals(MoveError.FINISHED, engine.play(after, attacker, GameAction.Pass).error)
        }
    }

    @Test fun roundLimitWaitsForBothSidesThenComparesTerritory() {
        val short = GameEngine(GameBalanceConfig(maxTurns = 1))
        val initial = short.newGame(12)
        val moved = short.play(initial, player, GameAction.Pass).state
        assertNull(moved.outcome)
        assertEquals(Outcome.DRAW, short.play(moved, enemy, GameAction.Pass).state.outcome)
        val target = short.candidates(initial).keys.first()
        val expanded = short.play(initial, player, GameAction.Capture(target)).state
        assertEquals(Outcome.WIN, short.play(expanded, enemy, GameAction.Pass).state.outcome)
        val reply = short.candidates(moved).keys.first()
        assertEquals(Outcome.LOSS, short.play(moved, enemy, GameAction.Capture(reply)).state.outcome)
    }

    @Test fun bothSidesBlockedByMountainsEndInDraw() {
        val initial = engine.newGame(12)
        val board = initial.cells.mapValues { (hex, cell) ->
            if (cell.owner == Owner.NEUTRAL) engine.balance.cell(hex, Terrain.MOUNTAIN) else cell
        }
        assertEquals(Outcome.DRAW, engine.play(initial.copy(cells = board), player, GameAction.Pass).state.outcome)
    }

    @Test fun defaultLimitProcessesExactlyFiftyRounds() {
        var state = engine.newGame(12)
        repeat(99) {
            assertNull(state.outcome)
            state = engine.play(state, state.actor, GameAction.Pass).state
        }
        assertEquals(50, state.turn)
        assertEquals(enemy, state.actor)
        assertNull(state.outcome)
        val final = engine.play(state, enemy, GameAction.Pass).state
        assertEquals(Outcome.DRAW, final.outcome)
        assertEquals(100, final.stats.moves)
    }

    @Test fun restartRecoversTheExactInitialSetup() {
        val before = engine.newGame(33)
        assertEquals(enemy, engine.play(before, player, GameAction.Pass).state.actor)
        val after = engine.newGame(33)
        assertEquals(before.cells, after.cells)
        assertEquals(before.energy, after.energy)
        assertEquals(GameStats(), after.stats)
        assertEquals(player, after.actor)
        assertEquals(1, after.turn)
        assertNull(after.outcome)
    }

    @Test fun allDifficultiesCompleteSeededMatchesWithLegalMoves() {
        val ai = EnemyAI(engine)
        for (difficulty in Difficulty.entries) for (seed in 0L until 24L) {
            val random = Random(seed)
            var state = engine.newGame(seed)
            var actions = 0
            while (state.outcome == null && actions < 100) {
                val move = ai.choose(state, if (state.actor == player) Difficulty.NORMAL else difficulty, random)
                val result = engine.play(state, state.actor, move)
                assertNull("Seed $seed, $difficulty, turn ${state.turn}", result.error)
                assertTrue(result.state.energy.values.all { it in 0..engine.balance.maxEnergy })
                assertTrue(result.captures.all { it.before.terrain != Terrain.MOUNTAIN })
                state = result.state
                actions++
            }
            assertNotNull("Seed $seed, $difficulty, actions $actions", state.outcome)
            assertTrue(state.turn in 1..engine.balance.maxTurns)
        }
    }

    private fun withCell(state: GameState, hex: HexCoordinate, terrain: Terrain, owner: Owner = Owner.NEUTRAL) =
        state.copy(cells = state.cells + (hex to engine.balance.cell(hex, terrain, owner)))
}
