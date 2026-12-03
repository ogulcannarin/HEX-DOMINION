package com.hexdominion.game.ui.animation

import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.model.CaptureEvent
import com.hexdominion.game.core.model.GameState
import com.hexdominion.game.core.model.HexCell
import com.hexdominion.game.core.model.MoveResult
import com.hexdominion.game.core.model.Owner
import com.hexdominion.game.core.model.Power
import com.hexdominion.game.core.model.PowerEvent
import com.hexdominion.game.core.model.Terrain

object Motion {
    const val selection = 135
    const val color = 235
    const val bounce = 210
    const val capital = 815
    const val energy = 310
    const val opponentThink = 135
    const val particles = 24
}

data class MoveAnimation(
    val id: Long,
    val captures: List<CaptureEvent>,
    val bonusEnergy: Int,
    val power: PowerEvent? = null,
    val upgrade: HexCoordinate? = null,
    val spentEnergy: Int = 0,
    val encirclingTiles: Set<HexCoordinate> = emptySet(),
    val neutralized: Map<HexCoordinate, HexCell> = emptyMap(),
    val shieldedHits: Set<HexCoordinate> = emptySet()
) {
    val siegeCount = captures.count { it.wave > 0 }
    val hasCapital = captures.any { it.before.terrain == Terrain.CAPITAL }
    private val lastWave = captures.maxOfOrNull { it.wave } ?: 0
    val duration = when {
        hasCapital -> maxOf(Motion.capital, if (siegeCount > 0) siegeDuration else 0)
        siegeCount > 0 -> siegeDuration
        captures.isNotEmpty() -> 330
        power == null -> 285
        power.power == Power.BLITZ -> 380
        power.power == Power.SHIELD -> 440
        power.power == Power.SABOTAGE -> 400
        else -> 500
    }

    private val siegeDuration: Int get() = (550 + siegeCount * 20).coerceIn(550, 980)

    fun waveStart(wave: Int): Float =
        if (wave == 0 || lastWave == 0) 0f else 120f + (duration - Motion.color - 165) * (wave - 1f) / lastWave

    fun visualDuration(reduced: Boolean): Int = if (reduced) minOf(duration, 135) else duration

    val siegeTitle: String get() = when {
        siegeCount >= 10 -> "ZİNCİRLEME ZAFER"
        siegeCount >= 5 -> "BÜYÜK FETİH"
        else -> "KUŞATMA"
    }

    companion object {
        /** Builds the board animation for [move], or null when the move has nothing to show. */
        fun from(id: Long, prior: GameState?, move: MoveResult): MoveAnimation? {
            if (move.captures.isEmpty() && move.power == null && move.upgrade == null) return null
            val captured = move.captures.mapTo(mutableSetOf()) { it.before.coordinate }
            val siege = move.captures.filter { it.wave > 0 }
            val boundary = siege.flatMap { move.state.grid.neighborsOf(it.before.coordinate) }.filterTo(mutableSetOf()) {
                it !in captured && move.state.cells[it]?.owner == siege.first().owner
            }
            val neutralized = if (move.eliminated != null && prior != null) prior.cells.filter { (hex, cell) ->
                cell.owner == move.eliminated && move.state.cells[hex]?.owner == Owner.NEUTRAL
            } else emptyMap()
            val shieldedHits = prior?.tactics?.effects.orEmpty().filter { it.power == Power.SHIELD && it.target in captured }
                .mapTo(mutableSetOf()) { it.target }
            return MoveAnimation(id, move.captures, move.bonusEnergy, move.power, move.upgrade,
                move.spentEnergy, boundary, neutralized, shieldedHits)
        }
    }
}
