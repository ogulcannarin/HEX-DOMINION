package com.hexdominion.game.core

import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.hex.*
import com.hexdominion.game.core.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.sqrt

class HexGridTest {
    @Test fun neighborsAreUniqueAndSymmetric() {
        val center = HexCoordinate(-2, 3)
        assertEquals(6, center.neighbors().toSet().size)
        center.neighbors().forEach {
            assertEquals(1, center.distance(it))
            assertTrue(center in it.neighbors())
        }
    }

    @Test fun hexRadiusAndEdges() {
        for (radius in 0..8) {
            val grid = HexGrid.radius(radius)
            assertEquals(1 + 3 * radius * (radius + 1), grid.coordinates.size)
            assertEquals(if (radius == 0) 1 else 6 * radius, grid.coordinates.count(grid::isBorder))
            assertTrue(grid.coordinates.all { it.distance(HexCoordinate(0, 0)) <= radius })
        }
    }

    @Test fun axialRoundTripsAtCentersAndInsideAllEdges() {
        val grid = HexGrid.radius(4)
        for (coordinate in grid.coordinates) {
            val center = HexMath.toPixel(coordinate)
            assertEquals(coordinate, HexMath.fromPixel(center.x, center.y))
            for (neighbor in coordinate.neighbors()) {
                val other = HexMath.toPixel(neighbor)
                val x = center.x + (other.x - center.x) * 0.495
                val y = center.y + (other.y - center.y) * 0.495
                assertEquals(coordinate, HexMath.fromPixel(x, y))
            }
        }
        assertEquals(HexCoordinate(1, -1), HexMath.cubeRound(0.63, -0.57))
    }

    @Test fun fittedTouchGeometryWorksAcrossAspectRatiosAndRejectsOutside() {
        val grid = HexGrid.radius(4)
        for ((width, height) in listOf(320.0 to 570.0, 1080.0 to 430.0, 720.0 to 720.0)) {
            val layout = HexLayout.fit(grid, width, height)
            assertEquals(HexPoint(width / 2, height / 2), layout.center(HexCoordinate(0, 0)))
            grid.coordinates.forEach {
                val center = layout.center(it)
                assertEquals(it, layout.hit(center.x, center.y, grid))
                assertTrue(center.x >= layout.size * sqrt(3.0) / 2 - 0.001)
                assertTrue(center.y >= layout.size - 0.001)
            }
            assertNull(layout.hit(-100.0, -100.0, grid))
            assertNull(layout.hit(width, 0.0, grid))
        }
    }

    @Test fun generatedMapIsSeededSymmetricAndConnected() {
        val engine = GameEngine()
        val first = engine.newGame(12)
        assertEquals(first.cells, engine.newGame(12).cells)
        assertNotEquals(first.cells, engine.newGame(13).cells)
        for (radius in 1..5) for (seed in 0L..12) {
            val board = engine.newGame(seed, radius)
            assertEquals(2, board.territory(Owner.PLAYER))
            assertEquals(2, board.territory(Owner.ENEMY_RED))
            board.cells.forEach { (hex, cell) ->
                assertEquals(cell.terrain, board.cells.getValue(HexCoordinate(-hex.q, -hex.r)).terrain)
            }
            val visited = mutableSetOf(board.capitals.getValue(Owner.PLAYER))
            val queue = ArrayDeque(visited)
            while (queue.isNotEmpty()) {
                board.grid.neighborsOf(queue.removeFirst()).forEach {
                    if (board.cells.getValue(it).terrain != Terrain.MOUNTAIN && visited.add(it)) queue.addLast(it)
                }
            }
            assertEquals(board.cells.values.count { it.terrain != Terrain.MOUNTAIN }, visited.size)
        }
    }
}
