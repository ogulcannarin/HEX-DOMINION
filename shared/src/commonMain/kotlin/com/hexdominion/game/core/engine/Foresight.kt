package com.hexdominion.game.core.engine

import com.hexdominion.game.core.conquest.ConquestManager
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.model.GameState
import com.hexdominion.game.core.model.Owner

/** What a capture would do beyond taking its own tile. */
data class CapturePreview(
    /** Tiles a closed pocket would hand over for free. */
    val siege: Set<HexCoordinate>,
    /** Rival tiles that would stay rival but lose their supply line. */
    val cut: Set<HexCoordinate>
) {
    val isEmpty: Boolean get() = siege.isEmpty() && cut.isEmpty()
}

/**
 * Read-only forecasts for the board. They reuse the engine's own rules, so a preview
 * always matches what the move will really do.
 */
class Foresight(private val engine: GameEngine) {
    fun capture(state: GameState, target: HexCoordinate, owner: Owner = Owner.PLAYER): CapturePreview {
        if (engine.inspect(state, target, owner).cost == null) return EMPTY
        val acting = state.copy(actor = owner)
        val events = ConquestManager.capture(acting, target)
        val siege = events.filter { it.wave > 0 }.mapTo(linkedSetOf()) { it.before.coordinate }
        // Supply only exists under the advanced rules; a fallen capital neutralizes its empire instead.
        if (state.options == null || state.capitals.values.contains(target)) return CapturePreview(siege, emptySet())
        val taken = events.mapTo(mutableSetOf()) { it.before.coordinate }
        val after = state.copy(cells = state.cells + taken.associateWith { state.cells.getValue(it).copy(owner = owner, level = 1) })
        val cut = state.turnOrder.asSequence().filter { it != owner && state.alive(it) }.flatMap { rival ->
            val connected = SupplyLines.connected(after, rival)
            state.supplied(rival).asSequence().filter { it !in taken && it !in connected }
        }.toCollection(linkedSetOf())
        return CapturePreview(siege, cut)
    }

    /**
     * The player's tiles some living rival can afford to capture on its coming turn,
     * counting the income it collects when that turn starts.
     */
    fun threats(state: GameState, owner: Owner = Owner.PLAYER): Set<HexCoordinate> {
        if (state.outcome != null || !state.alive(owner)) return emptySet()
        val result = linkedSetOf<HexCoordinate>()
        for (rival in state.turnOrder) {
            if (rival == owner || !state.alive(rival)) continue
            val budget = (state.energyOf(rival) + engine.regeneration(state, rival)).coerceAtMost(engine.balance.maxEnergy)
            for (cell in state.cells.values) {
                if (cell.owner != owner || cell.coordinate in result) continue
                if (state.grid.neighborsOf(cell.coordinate).none { state.cells.getValue(it).owner == rival }) continue
                val cost = engine.inspect(state, cell.coordinate, rival).cost ?: continue
                if (cost <= budget) result.add(cell.coordinate)
            }
        }
        return result
    }

    private companion object { val EMPTY = CapturePreview(emptySet(), emptySet()) }
}
