package com.hexdominion.game.core

import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.model.*
import org.junit.Assert.*
import org.junit.Test

class AdvancedRulesTest {
    private val engine = GameEngine()
    private val blue = Owner.PLAYER
    private val red = Owner.ENEMY_RED
    private val yellow = Owner.ENEMY_YELLOW
    private val purple = Owner.ENEMY_PURPLE

    @Test fun powersHaveIndependentCooldownsPerEmpireAndExpireAtTheRightRound() {
        var state = match()
        val first = use(state, Power.BLITZ)
        assertEquals(4, first.tactics.cooldown(blue, Power.BLITZ, first.turn))
        assertEquals(MoveError.POWER_USED, engine.powerAvailability(first, Power.SHIELD))
        state = pass(first)
        assertEquals(red, state.actor)
        assertNull(engine.powerAvailability(state, Power.BLITZ))
        state = pass(use(state, Power.BLITZ))
        for (remaining in 3 downTo 1) {
            assertEquals(remaining, state.tactics.cooldown(blue, Power.BLITZ, state.turn))
            assertEquals(MoveError.COOLDOWN, engine.powerAvailability(state, Power.BLITZ))
            state = pass(pass(state))
        }
        assertEquals(5, state.turn)
        assertNull(engine.powerAvailability(state, Power.BLITZ))
    }

    @Test fun overchargeClampsEnergyAndHasFiveRoundCooldown() {
        val state = match().withEnergy(blue, 8)
        val result = engine.play(state, blue, GameAction.Activate(Power.OVERCHARGE))
        assertEquals(10, result.state.energyOf(blue))
        assertEquals(2, result.bonusEnergy)
        assertEquals(5, result.state.tactics.cooldown(blue, Power.OVERCHARGE, 1))
        assertEquals(MoveError.FULL_ENERGY, engine.powerAvailability(state.withEnergy(blue, 10), Power.OVERCHARGE))
        var later = pass(pass(result.state))
        assertEquals(4, later.tactics.cooldown(blue, Power.OVERCHARGE, 2))
        repeat(4) { later = pass(pass(later)) }
        assertNull(engine.powerAvailability(later.withEnergy(blue, 4), Power.OVERCHARGE))
    }

    @Test fun shieldIncreasesDefenseForTwoCasterTurnsAndSabotageExpiresNextTurn() {
        val state = match().blank()
        val home = state.capitals.getValue(blue)
        val adjacent = state.grid.neighborsOf(home).first()
        val board = state.place(adjacent, Terrain.CASTLE, red)
        val base = engine.defense(board, board.cells.getValue(home))
        val shield = use(board, Power.SHIELD, home)
        assertEquals(base + 2, engine.defense(shield, shield.cells.getValue(home)))
        val next = pass(pass(shield))
        assertEquals(base + 2, engine.defense(next, next.cells.getValue(home)))
        val expired = pass(pass(next))
        assertEquals(base, engine.defense(expired, expired.cells.getValue(home)))

        val old = engine.inspect(board, adjacent).cost!!
        val sabotaged = use(board, Power.SABOTAGE, adjacent)
        assertEquals(old - 2, engine.inspect(sabotaged, adjacent).cost)
        assertEquals(5, sabotaged.tactics.cooldown(blue, Power.SABOTAGE, 1))
        val restored = pass(pass(sabotaged))
        assertEquals(old, engine.inspect(restored, adjacent).cost)
    }

    @Test fun blitzAppliesNormalCostsTwiceAndSwitchesActorOnlyAfterSecondCapture() {
        val state = match().blank()
        val ready = use(state, Power.BLITZ)
        val firstHex = engine.candidates(ready).keys.first()
        val first = play(ready, GameAction.Capture(firstHex))
        assertEquals(blue, first.actor)
        assertEquals(1, first.turn)
        assertEquals(5, first.energyOf(blue))
        assertEquals(1, first.tactics.capturesLeft)
        assertEquals(MoveError.BLITZ_ACTIVE, engine.inspectUpgrade(first, firstHex).error)
        val stale = engine.play(first, blue, GameAction.Capture(firstHex))
        assertEquals(MoveError.OWNED, stale.error)
        assertSame(first, stale.state)
        val secondHex = engine.candidates(first).keys.first()
        val second = play(first, GameAction.Capture(secondHex))
        assertEquals(red, second.actor)
        assertEquals(4, second.energyOf(blue))
        assertNull(second.tactics.capturesLeft)
        assertEquals(2, second.stats.moves)
        assertEquals(red, pass(first).actor)
    }

    @Test fun upgradesSpendOneMoveIncreaseEffectiveDefenseAndStopAtLevelThree() {
        var state = match()
        val home = state.capitals.getValue(blue)
        val original = engine.defense(state, state.cells.getValue(home))
        val first = play(state, GameAction.Upgrade(home))
        assertEquals(red, first.actor)
        assertEquals(4, first.energyOf(blue))
        assertEquals(2, first.cells.getValue(home).level)
        assertEquals(original + 1, engine.defense(first, first.cells.getValue(home)))
        state = pass(first)
        val second = play(state, GameAction.Upgrade(home))
        assertEquals(3, second.cells.getValue(home).level)
        assertEquals(2, second.energyOf(blue))
        assertEquals(original + 2, engine.defense(second, second.cells.getValue(home)))
        val back = pass(second)
        val rejected = engine.play(back, blue, GameAction.Upgrade(home))
        assertEquals(MoveError.MAX_LEVEL, rejected.error)
        assertSame(back, rejected.state)
    }

    @Test fun cuttingSupplyRemovesProductionAndDefenseUntilConnectionIsRestored() {
        val bridge = HexCoordinate(-2, 2)
        val middle = HexCoordinate(-1, 1)
        val powerPlant = HexCoordinate(0, 0)
        val raider = HexCoordinate(-2, 1)
        val board = match().blank().place(bridge, Terrain.PLAIN, blue)
            .place(middle, Terrain.PLAIN, blue).place(powerPlant, Terrain.ENERGY, blue, level = 2)
            .place(raider, Terrain.PLAIN, red).withEnergy(blue, 3).copy(actor = red)
        val original = engine.defense(board, board.cells.getValue(powerPlant))
        assertTrue(powerPlant in board.supplied(blue))
        val separated = play(board, GameAction.Capture(bridge))
        assertEquals(blue, separated.actor)
        assertEquals(4, separated.energyOf(blue))
        assertEquals(blue, separated.cells.getValue(powerPlant).owner)
        assertFalse(powerPlant in separated.supplied(blue))
        assertEquals(original - 1, engine.defense(separated, separated.cells.getValue(powerPlant)))
        val rejoined = play(separated, GameAction.Capture(bridge))
        assertTrue(powerPlant in rejoined.supplied(blue))
        assertEquals(original, engine.defense(rejoined, rejoined.cells.getValue(powerPlant)))
        assertEquals(rejoined.energyOf(blue) + 2, pass(rejoined).energyOf(blue))
    }

    @Test fun fourEmpiresPlayInOrderWithIndependentEnergyAndInactiveSeatsAreSkipped() {
        val first = match(3)
        var state = first
        for (owner in listOf(blue, red, yellow, purple)) {
            assertEquals(owner, state.actor)
            assertEquals(first.energyOf(owner), state.energyOf(owner))
            state = pass(state.withEnergy(owner, 0))
        }
        assertEquals(2, state.turn)
        assertEquals(blue, state.actor)
        assertEquals(1, state.energyOf(blue))
        assertEquals(0, state.energyOf(red))
        assertEquals(1, pass(state).energyOf(red))

        val redHome = first.capitals.getValue(red)
        val otherRed = first.cells.values.first { it.owner == red && it.coordinate != redHome }.coordinate
        val invader = first.grid.neighborsOf(redHome).first { it !in first.capitals.values && it != otherRed }
        val setup = first.place(otherRed, Terrain.PLAIN, red, level = 3)
            .place(invader, Terrain.PLAIN, blue).withEnergy(blue, 10)
        val result = engine.play(setup, blue, GameAction.Capture(redHome))
        assertEquals(red, result.eliminated)
        assertEquals(yellow, result.state.actor)
        assertFalse(result.state.alive(red))
        assertEquals(0, result.state.territory(red))
        assertEquals(Owner.NEUTRAL, result.state.cells.getValue(otherRed).owner)
        assertEquals(1, result.state.cells.getValue(otherRed).level)
        assertNull(result.state.outcome)
        assertEquals(MoveError.WRONG_TURN, engine.play(result.state, red, GameAction.Pass).error)
    }

    @Test fun playerEliminationLetsOtherEmpiresFinishAndOnlySurvivorWins() {
        var state = match(2).blank()
        val blueHome = state.capitals.getValue(blue)
        val nearBlue = state.grid.neighborsOf(blueHome).first()
        state = state.place(nearBlue, Terrain.PLAIN, red).withEnergy(red, 10).copy(actor = red)
        val eliminated = play(state, GameAction.Capture(blueHome))
        assertFalse(eliminated.alive(blue))
        assertNull(eliminated.outcome)
        assertEquals(yellow, eliminated.actor)

        val redHome = state.capitals.getValue(red)
        val nearRed = state.grid.neighborsOf(redHome).first()
        val win = play(eliminated.place(nearRed, Terrain.PLAIN, yellow).withEnergy(yellow, 10),
            GameAction.Capture(redHome))
        assertEquals(Outcome.LOSS, win.outcome)
        assertEquals(yellow, win.winner)
        assertEquals(0, win.territory(red))
        assertEquals(MoveError.FINISHED, engine.play(win, yellow, GameAction.Pass).error)
    }

    @Test fun turnLimitFindsLargestSurvivorAndTiesDrawEvenWithThreeOpponents() {
        var state = match(3).blank().copy(turn = engine.balance.maxTurns, actor = purple)
        assertEquals(Outcome.DRAW, pass(state).outcome)
        val adjacent = state.grid.neighborsOf(state.capitals.getValue(yellow)).first()
        state = state.place(adjacent, Terrain.PLAIN, yellow)
        val winner = pass(state)
        assertEquals(yellow, winner.winner)
        assertEquals(Outcome.LOSS, winner.outcome)
    }

    @Test fun invalidActionsLeaveStateUnchanged() {
        val state = match()
        val opponent = state.capitals.getValue(red)
        val cases = listOf(
            GameAction.Activate(Power.SHIELD, opponent) to MoveError.INVALID_TARGET,
            GameAction.Activate(Power.SABOTAGE, opponent) to MoveError.INVALID_TARGET,
            GameAction.Upgrade(opponent) to MoveError.INVALID_TARGET,
            GameAction.Activate(Power.OVERCHARGE, opponent) to MoveError.INVALID_TARGET
        )
        for ((action, error) in cases) {
            val rejected = engine.play(state, blue, action)
            assertEquals(error, rejected.error)
            assertSame(state, rejected.state)
        }
        val classic = engine.newGame(9)
        assertEquals(MoveError.CLASSIC_RULES, engine.play(classic, blue, GameAction.Activate(Power.BLITZ)).error)
    }

    @Test fun everyMapSizeAndEmpireCountHasAccessibleSymmetricStarts() {
        for (size in MapSize.entries) for (opponents in 1..3) for (seed in listOf(Long.MIN_VALUE, 1L, 2L, 42L)) {
            val options = MatchOptions(seed, opponents, size)
            val first = engine.newGame(options)
            val replay = engine.newGame(options)
            assertEquals(first.cells, replay.cells)
            assertEquals(first.capitals, replay.capitals)
            assertEquals(1 + 3 * size.radius * (size.radius + 1), first.cells.size)
            assertEquals(opponents + 1, first.capitals.values.toSet().size)
            assertTrue(first.turnOrder.all { first.territory(it) == 2 && first.supplied(it).size == 2 })
            val openings = first.turnOrder.map { owner ->
                engine.candidates(first, owner).keys.map { first.cells.getValue(it).terrain }.groupingBy { it }.eachCount()
            }
            assertEquals(1, openings.toSet().size)
            assertTrue(openings.all { (it[Terrain.ENERGY] ?: 0) >= 1 })

            val origin = first.capitals.getValue(blue)
            val visited = mutableSetOf(origin)
            val queue = ArrayDeque(listOf(origin))
            while (queue.isNotEmpty()) {
                first.grid.neighborsOf(queue.removeFirst()).forEach {
                    if (first.cells.getValue(it).terrain != Terrain.MOUNTAIN && visited.add(it)) queue.addLast(it)
                }
            }
            assertTrue(visited.containsAll(first.capitals.values))
            assertEquals(first.cells.values.count { it.terrain != Terrain.MOUNTAIN }, visited.size)
        }
    }

    private fun match(opponents: Int = 1) = engine.newGame(MatchOptions(9, opponents, MapSize.SMALL))

    private fun GameState.blank(): GameState = copy(cells = cells.mapValues { (hex, cell) ->
        if (hex in capitals.values) cell else engine.balance.cell(hex, Terrain.PLAIN)
    })

    private fun GameState.place(hex: HexCoordinate, terrain: Terrain, owner: Owner, level: Int = 1) =
        copy(cells = cells + (hex to engine.balance.cell(hex, terrain, owner).copy(level = level)))

    private fun GameState.withEnergy(owner: Owner, amount: Int) = copy(energy = energy + (owner to amount))

    private fun play(state: GameState, action: GameAction): GameState {
        val result = engine.play(state, state.actor, action)
        assertNull(result.error)
        return result.state
    }

    private fun pass(state: GameState) = play(state, GameAction.Pass)
    private fun use(state: GameState, power: Power, target: HexCoordinate? = null) =
        play(state, GameAction.Activate(power, target))
}
