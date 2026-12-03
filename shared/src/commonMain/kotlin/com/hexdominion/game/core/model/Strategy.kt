package com.hexdominion.game.core.model

import com.hexdominion.game.core.hex.HexCoordinate

enum class MapSize(val radius: Int) { SMALL(3), MEDIUM(4), LARGE(5) }

data class MatchOptions(
    val seed: Long,
    val opponents: Int = 1,
    val size: MapSize = MapSize.MEDIUM,
    val difficulty: Difficulty = Difficulty.NORMAL
) {
    init { require(opponents in 1..3) }
}

enum class Power { BLITZ, SHIELD, SABOTAGE, OVERCHARGE }

data class TimedDefense(
    val power: Power,
    val caster: Owner,
    val target: HexCoordinate,
    val expiresOnTurn: Int
)

data class TurnTactics(
    val readyOnTurn: Map<Pair<Owner, Power>, Int> = emptyMap(),
    val effects: List<TimedDefense> = emptyList(),
    val spentPower: Boolean = false,
    val capturesLeft: Int? = null
) {
    fun cooldown(owner: Owner, power: Power, turn: Int): Int =
        ((readyOnTurn[owner to power] ?: turn) - turn).coerceAtLeast(0)
}

data class PowerEvent(val power: Power, val owner: Owner, val target: HexCoordinate?)
