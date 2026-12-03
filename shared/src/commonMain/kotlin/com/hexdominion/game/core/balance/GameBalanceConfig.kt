package com.hexdominion.game.core.balance

import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.model.HexCell
import com.hexdominion.game.core.model.Owner
import com.hexdominion.game.core.model.Power
import com.hexdominion.game.core.model.Terrain

data class TerrainRule(val cost: Int, val defense: Int = 0, val production: Int = 0)
data class PowerRule(val cooldown: Int, val amount: Int, val duration: Int = 0)

data class GameBalanceConfig(
    val startingEnergy: Int = 6,
    val maxEnergy: Int = 10,
    val turnRegeneration: Int = 2,
    val energyCaptureBonus: Int = 2,
    val maxTurns: Int = 50,
    val startingRadius: Int = 4,
    val terrain: Map<Terrain, TerrainRule> = mapOf(
        Terrain.PLAIN to TerrainRule(1, 1),
        Terrain.FOREST to TerrainRule(2, 1),
        Terrain.MOUNTAIN to TerrainRule(0),
        Terrain.CASTLE to TerrainRule(3, 3),
        Terrain.CAPITAL to TerrainRule(3, 3),
        Terrain.ENERGY to TerrainRule(2, 1, 1)
    ),
    val upgradeCosts: List<Int> = listOf(2, 3),
    val upgradeDefense: List<Int> = listOf(0, 1, 2),
    val unsuppliedPenalty: Int = 1,
    val advancedTurnRegeneration: Int = 1,
    val advancedProductionCap: Int = 2,
    val advancedEnergyCaptureBonus: Int = 1,
    val powers: Map<Power, PowerRule> = mapOf(
        Power.BLITZ to PowerRule(4, 2),
        Power.SHIELD to PowerRule(4, 2, 2),
        Power.SABOTAGE to PowerRule(5, 2, 1),
        Power.OVERCHARGE to PowerRule(5, 4)
    )
) {
    init {
        require(maxEnergy > 0 && startingEnergy in 0..maxEnergy)
        require(turnRegeneration >= 0 && energyCaptureBonus >= 0 && maxTurns > 0 && startingRadius >= 1)
        require(Terrain.entries.all { terrain[it]?.let { rule ->
            rule.cost >= 0 && rule.defense >= 0 && rule.production >= 0
        } == true })
        require(upgradeCosts.size == 2 && upgradeDefense.size == 3)
        require(upgradeCosts.all { it > 0 } && upgradeDefense.all { it >= 0 } && unsuppliedPenalty >= 0)
        require(advancedTurnRegeneration >= 0 && advancedProductionCap >= 0 && advancedEnergyCaptureBonus >= 0)
        require(Power.entries.all { powers[it]?.let { rule ->
            rule.cooldown > 0 && rule.amount > 0 && rule.duration >= 0
        } == true })
    }

    fun cell(coordinate: HexCoordinate, type: Terrain, owner: Owner = Owner.NEUTRAL): HexCell {
        val rule = terrain.getValue(type)
        return HexCell(coordinate, type, owner, rule.defense, rule.cost, rule.production)
    }
}
