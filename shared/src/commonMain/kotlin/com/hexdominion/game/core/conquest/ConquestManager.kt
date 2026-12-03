package com.hexdominion.game.core.conquest

import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.model.*

object ConquestManager {
    fun capture(state: GameState, coordinate: HexCoordinate): List<CaptureEvent> {
        val target = state.cells.getValue(coordinate)
        val owner = state.actor
        val updated = state.cells + (coordinate to target.copy(owner = owner))
        val enclosed = EncirclementDetector.enclosed(state.grid, updated, owner)
        if (enclosed.isEmpty()) return listOf(CaptureEvent(target, owner))

        // Resolve a pocket in waves, propagating inward from the newly closed border.
        val pending = enclosed.toMutableSet()
        val events = mutableListOf(CaptureEvent(target, owner))
        var wave = 1
        var frontier = listOf(coordinate)
        while (pending.isNotEmpty()) {
            val next = frontier.flatMap(state.grid::neighborsOf).filter(pending::remove)
                .ifEmpty {
                    val boundary = pending.filter { hex ->
                        state.grid.neighborsOf(hex).any { updated.getValue(it).owner == owner }
                    }
                    // Protected cells can separate the eligible tiles within a pocket.
                    (boundary.ifEmpty { listOf(pending.first()) }).onEach(pending::remove)
                }
            for (hex in next) events.add(CaptureEvent(state.cells.getValue(hex), owner, wave))
            frontier = next
            wave++
        }
        return events
    }
}
