package com.hexdominion.game.core.model

import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.hex.HexGrid
import com.hexdominion.game.core.engine.SupplyLines
import com.hexdominion.game.core.campaign.CampaignRun

enum class Terrain { PLAIN, FOREST, MOUNTAIN, CASTLE, CAPITAL, ENERGY }
enum class Owner { NEUTRAL, PLAYER, ENEMY_RED, ENEMY_YELLOW, ENEMY_PURPLE }
enum class Difficulty { EASY, NORMAL, HARD }
enum class Outcome { WIN, LOSS, DRAW }

data class HexCell(
    val coordinate: HexCoordinate,
    val terrain: Terrain,
    val owner: Owner,
    val defense: Int,
    val captureCost: Int,
    val energyProduction: Int,
    val level: Int = 1
)

data class GameStats(val moves: Int = 0, val captured: Int = 0, val besieged: Int = 0)
data class DuelCapture(val coordinate: HexCoordinate, val turn: Int)

data class GameState(
    val grid: HexGrid,
    val cells: Map<HexCoordinate, HexCell>,
    val turnOrder: List<Owner>,
    val capitals: Map<Owner, HexCoordinate>,
    val energy: Map<Owner, Int>,
    val turn: Int = 1,
    val actor: Owner = Owner.PLAYER,
    val stats: GameStats = GameStats(),
    val outcome: Outcome? = null,
    val options: MatchOptions? = null,
    val tactics: TurnTactics = TurnTactics(),
    val winner: Owner? = null,
    val campaign: CampaignRun? = null,
    val duelCaptures: List<DuelCapture> = emptyList(),
    val survival: Boolean = false
) {
    private val supply by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (options == null) cells.values.groupBy({ it.owner }, { it.coordinate }).mapValues { it.value.toSet() }
        else turnOrder.associateWith { SupplyLines.connected(this, it) }
    }

    fun supplied(owner: Owner): Set<HexCoordinate> = supply[owner].orEmpty()
    fun territory(owner: Owner): Int = cells.values.count { it.owner == owner && it.terrain != Terrain.MOUNTAIN }
    fun energyOf(owner: Owner): Int = energy.getValue(owner)
    fun alive(owner: Owner): Boolean = capitals[owner]?.let { cells[it]?.owner == owner } == true
}

sealed interface GameAction {
    data class Capture(val coordinate: HexCoordinate) : GameAction
    data class Upgrade(val coordinate: HexCoordinate) : GameAction
    data class Activate(val power: Power, val target: HexCoordinate? = null) : GameAction
    data object Pass : GameAction
}

enum class MoveError {
    FINISHED, WRONG_TURN, OUTSIDE, OWNED, MOUNTAIN, NOT_ADJACENT, LOW_ENERGY,
    CLASSIC_RULES, LEVEL_RESTRICTION, INVALID_TARGET, MAX_LEVEL, POWER_USED, COOLDOWN, FULL_ENERGY, BLITZ_ACTIVE
}

data class MoveCheck(val cost: Int?, val error: MoveError? = null)

data class CaptureEvent(val before: HexCell, val owner: Owner, val wave: Int = 0)

data class MoveResult(
    val state: GameState,
    val captures: List<CaptureEvent> = emptyList(),
    val bonusEnergy: Int = 0,
    val error: MoveError? = null,
    val power: PowerEvent? = null,
    val upgrade: HexCoordinate? = null,
    val eliminated: Owner? = null,
    val spentEnergy: Int = 0
)
