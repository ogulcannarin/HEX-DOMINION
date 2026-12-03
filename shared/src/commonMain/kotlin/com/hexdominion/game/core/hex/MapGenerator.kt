package com.hexdominion.game.core.hex

import com.hexdominion.game.core.balance.GameBalanceConfig
import com.hexdominion.game.core.model.GameState
import com.hexdominion.game.core.model.MatchOptions
import com.hexdominion.game.core.model.Owner
import com.hexdominion.game.core.model.Terrain
import kotlin.random.Random

class MapGenerator(private val balance: GameBalanceConfig) {
    fun generate(seed: Long, radius: Int = balance.startingRadius, options: MatchOptions? = null): GameState {
        require(radius >= 1)
        val grid = HexGrid.radius(radius)
        val random = Random(seed)
        val home = HexCoordinate(-radius, radius)
        val foothold = HexCoordinate(-radius, radius - 1)
        val firstEnergy = HexCoordinate(1 - radius, radius - 1)
        val corners = when (options?.opponents) {
            2 -> listOf(0, 2, 4)
            3 -> listOf(0, 1, 3, 4)
            else -> listOf(0, 3)
        }
        val owners = Owner.entries.drop(1).take(corners.size)
        val capitalByOwner = owners.zip(corners.map { home.transform(it, corners.size) }).toMap()
        val starts = corners.map { foothold.transform(it, corners.size) }.zip(owners).toMap()
        val energyStarts = corners.map { firstEnergy.transform(it, corners.size) }
        val terrain = grid.coordinates.associateWith { Terrain.PLAIN }.toMutableMap()
        val protected = (capitalByOwner.values + starts.keys + energyStarts +
            HexCoordinate(0, 0)).toSet()
        val visited = mutableSetOf<HexCoordinate>()

        for (coordinate in grid.coordinates) {
            if (!visited.add(coordinate)) continue
            val orbit = corners.map { coordinate.transform(it, corners.size) }
            visited.addAll(orbit)
            if (orbit.any { it in protected }) continue
            val type = when (random.nextInt(100)) {
                in 0..10 -> Terrain.MOUNTAIN
                in 11..35 -> Terrain.FOREST
                in 36..43 -> Terrain.ENERGY
                in 44..50 -> Terrain.CASTLE
                else -> Terrain.PLAIN
            }
            orbit.forEach { terrain[it] = type }
            if (type == Terrain.MOUNTAIN && !connected(grid, terrain, home)) {
                orbit.forEach { terrain[it] = Terrain.FOREST }
            }
        }
        energyStarts.forEach { terrain[it] = Terrain.ENERGY }
        if (radius >= 2) terrain[HexCoordinate(0, 0)] = Terrain.CASTLE
        val capitalOwners = capitalByOwner.entries.associate { (owner, coordinate) -> coordinate to owner }
        val cells = terrain.mapValues { (coordinate, type) ->
            val capital = capitalOwners[coordinate]
            balance.cell(coordinate, if (capital == null) type else Terrain.CAPITAL,
                capital ?: starts[coordinate] ?: Owner.NEUTRAL)
        }
        return GameState(grid, cells, capitalByOwner.keys.toList(), capitalByOwner,
            capitalByOwner.keys.associateWith { balance.startingEnergy }, options = options)
    }

    private fun connected(grid: HexGrid, terrain: Map<HexCoordinate, Terrain>, origin: HexCoordinate): Boolean {
        val visited = mutableSetOf(origin)
        val remaining = ArrayDeque(listOf(origin))
        while (remaining.isNotEmpty()) {
            grid.neighborsOf(remaining.removeFirst()).forEach {
                if (terrain[it] != Terrain.MOUNTAIN && visited.add(it)) remaining.addLast(it)
            }
        }
        return visited.size == terrain.count { it.value != Terrain.MOUNTAIN }
    }

    private fun HexCoordinate.rotate(steps: Int): HexCoordinate {
        var result = this
        repeat(steps) { result = HexCoordinate(-result.r, result.q + result.r) }
        return result
    }

    private fun HexCoordinate.transform(corner: Int, count: Int): HexCoordinate {
        if (count != 4) return rotate(corner)
        val point = if (corner % 3 == 1) HexCoordinate(q, s) else this
        return if (corner >= 3) point.rotate(3) else point
    }
}
