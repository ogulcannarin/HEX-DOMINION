package com.hexdominion.game.core.engine

import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.model.GameState
import com.hexdominion.game.core.model.Owner

object SupplyLines {
    fun connected(state: GameState, owner: Owner, excluded: HexCoordinate? = null): Set<HexCoordinate> {
        val home = state.capitals[owner] ?: return emptySet()
        if (home == excluded || state.cells[home]?.owner != owner) return emptySet()
        val visited = mutableSetOf(home)
        val frontier = ArrayDeque(listOf(home))
        while (frontier.isNotEmpty()) {
            for (neighbor in state.grid.neighborsOf(frontier.removeFirst())) {
                if (neighbor != excluded && state.cells[neighbor]?.owner == owner && visited.add(neighbor)) {
                    frontier.addLast(neighbor)
                }
            }
        }
        return visited
    }
}
