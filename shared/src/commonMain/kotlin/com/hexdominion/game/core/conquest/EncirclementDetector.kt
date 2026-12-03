package com.hexdominion.game.core.conquest

import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.hex.HexGrid
import com.hexdominion.game.core.model.HexCell
import com.hexdominion.game.core.model.Owner
import com.hexdominion.game.core.model.Terrain

object EncirclementDetector {
    fun enclosed(grid: HexGrid, cells: Map<HexCoordinate, HexCell>, owner: Owner): Set<HexCoordinate> {
        // Every tile except the acting side's territory can carry a route to the edge.
        val open = grid.coordinates.filterTo(mutableSetOf()) { grid.isBorder(it) && cells.getValue(it).owner != owner }
        val frontier = ArrayDeque(open)
        while (frontier.isNotEmpty()) {
            for (neighbor in grid.neighborsOf(frontier.removeFirst())) {
                if (cells.getValue(neighbor).owner != owner && open.add(neighbor)) frontier.addLast(neighbor)
            }
        }
        return grid.coordinates.filterTo(linkedSetOf()) { coordinate ->
            val cell = cells.getValue(coordinate)
            coordinate !in open && cell.owner != owner &&
                cell.terrain != Terrain.MOUNTAIN && cell.terrain != Terrain.CAPITAL
        }
    }
}
