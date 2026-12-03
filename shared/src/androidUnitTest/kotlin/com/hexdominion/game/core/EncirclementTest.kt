package com.hexdominion.game.core

import com.hexdominion.game.core.balance.GameBalanceConfig
import com.hexdominion.game.core.conquest.EncirclementDetector
import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.hex.HexGrid
import com.hexdominion.game.core.model.*
import org.junit.Assert.*
import org.junit.Test

class EncirclementTest {
    private val balance = GameBalanceConfig()
    private val engine = GameEngine(balance)
    private val grid = HexGrid.radius(4)
    private val origin = HexCoordinate(0, 0)
    private val player = Owner.PLAYER
    private val red = Owner.ENEMY_RED

    @Test fun neutralAndHostileRegionsAreBothCaptured() {
        val adjacent = HexCoordinate(1, 0)
        val loop = (origin.neighbors() + adjacent.neighbors()).toSet() - setOf(origin, adjacent)
        val cells = setup(loop) + (adjacent to balance.cell(adjacent, Terrain.CASTLE, red))
        assertEquals(setOf(origin, adjacent), enclosed(cells))
    }

    @Test fun gapOnPathToEdgePreventsCapture() {
        val loop = origin.neighbors().toSet()
        val gap = HexCoordinate(1, 0)
        assertTrue(enclosed(setup(loop - gap)).isEmpty())
    }

    @Test fun mountainsCannotCloseAGap() {
        val gap = HexCoordinate(1, 0)
        val cells = setup(origin.neighbors().toSet() - gap) + (gap to balance.cell(gap, Terrain.MOUNTAIN))
        assertTrue(enclosed(cells).isEmpty())
    }

    @Test fun mapEdgeIsAlwaysOpen() {
        val border = HexCoordinate(4, -2)
        assertFalse(border in enclosed(setup(grid.neighborsOf(border).toSet())))
    }

    @Test fun twoDisconnectedPocketsCanCloseTogether() {
        val left = HexCoordinate(-2, 0)
        val right = HexCoordinate(2, 0)
        assertEquals(setOf(left, right), enclosed(setup((left.neighbors() + right.neighbors()).toSet())))
    }

    @Test fun protectedCapitalAndMountainStayInPlaceInsidePocket() {
        val interior = setOf(origin, HexCoordinate(1, 0), HexCoordinate(0, 1))
        val wall = interior.flatMap(HexCoordinate::neighbors).toSet() - interior
        val capital = HexCoordinate(1, 0)
        val mountain = HexCoordinate(0, 1)
        val cells = setup(wall) + mapOf(
            capital to balance.cell(capital, Terrain.CAPITAL, red),
            mountain to balance.cell(mountain, Terrain.MOUNTAIN)
        )
        assertEquals(setOf(origin), enclosed(cells))
    }

    @Test fun closingGateTriggersMultipleWavesAndChargesOnlyDirectCapture() {
        val wall = grid.coordinates.filter { it.distance(origin) == 2 }.toSet()
        val inside = grid.coordinates.filter { it.distance(origin) < 2 }.toSet()
        val gate = HexCoordinate(2, 0)
        val playerCapital = HexCoordinate(-2, 0)
        val enemyCapital = HexCoordinate(4, 0)
        val cells = setup(wall - gate) + mapOf(
            playerCapital to balance.cell(playerCapital, Terrain.CAPITAL, player),
            enemyCapital to balance.cell(enemyCapital, Terrain.CAPITAL, red),
            origin to balance.cell(origin, Terrain.ENERGY, red)
        )
        val state = GameState(grid, cells, listOf(player, red),
            mapOf(player to playerCapital, red to enemyCapital), mapOf(player to 6, red to 6))
        assertTrue(enclosed(cells).isEmpty())
        val result = engine.play(state, player, GameAction.Capture(gate))
        assertNull(result.error)
        assertEquals(gate, result.captures.first().before.coordinate)
        assertEquals(0, result.captures.first().wave)
        assertEquals(inside, result.captures.drop(1).map { it.before.coordinate }.toSet())
        assertTrue(result.captures.maxOf { it.wave } > 1)
        assertEquals(result.captures.size, result.captures.distinctBy { it.before.coordinate }.size)
        assertEquals(7, result.state.energyOf(player))
        assertEquals(8, result.state.stats.captured)
        assertEquals(7, result.state.stats.besieged)
        assertTrue(enclosed(result.state.cells).isEmpty())
    }

    private fun setup(wall: Set<HexCoordinate>): Map<HexCoordinate, HexCell> =
        grid.coordinates.associateWith { balance.cell(it, Terrain.PLAIN, if (it in wall) player else Owner.NEUTRAL) }

    private fun enclosed(cells: Map<HexCoordinate, HexCell>) = EncirclementDetector.enclosed(grid, cells, player)
}
