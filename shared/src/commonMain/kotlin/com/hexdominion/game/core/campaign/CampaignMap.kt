package com.hexdominion.game.core.campaign

import com.hexdominion.game.core.balance.GameBalanceConfig
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.hex.HexGrid
import com.hexdominion.game.core.model.*
import kotlin.random.Random

internal class CampaignMap(private val balance: GameBalanceConfig, private val level: LevelDefinition) {
    private val radius = level.size.radius
    private val grid = HexGrid.radius(radius)
    private val center = HexCoordinate(0, 0)
    private val player = Owner.PLAYER
    private val red = Owner.ENEMY_RED
    private val owners = Owner.entries.drop(1).take(level.opponents + 1)
    private val goals = level.mainGoals + level.stars.second
    private val cells = grid.coordinates.associateWith { balance.cell(it, Terrain.PLAIN) }.toMutableMap()
    private val reserved = mutableSetOf<HexCoordinate>()
    private val forts = linkedSetOf<HexCoordinate>()
    private val marks = linkedSetOf<HexCoordinate>()
    private val pocketCells = linkedSetOf<HexCoordinate>()
    private val homes = linkedMapOf<Owner, HexCoordinate>()
    private val lane = (-radius + 1 until radius).map { HexCoordinate(it, -it) }
    private val flank = (-radius until radius).map { HexCoordinate(it, -it - 1) }
    private val assault = level.mainGoals.any { it.type == GoalType.CAPITAL || it.type == GoalType.ELIMINATE }

    fun build(): GameState {
        deploy()
        shapeTerrain()
        missionResources()
        fillBackground()
        for (override in level.startingRegions) {
            require(override.hex in cells && override.hex !in homes.values)
            require(override.owner == Owner.NEUTRAL || override.owner in owners)
            require(override.level in 1..3 && (override.terrain != Terrain.MOUNTAIN || override.owner == Owner.NEUTRAL))
            require(override.terrain != Terrain.CAPITAL)
            cells[override.hex] = balance.cell(override.hex, override.terrain, override.owner).copy(level = override.level)
        }
        require(connected())
        val oriented = cells.values.associate { cell ->
            val hex = orient(cell.coordinate)
            hex to cell.copy(coordinate = hex)
        }
        val state = GameState(grid, oriented, owners, homes.mapValues { orient(it.value) },
            owners.associateWith { owner -> if (owner == player) level.startingEnergy else level.enemyEnergy },
            options = level.options)
        val run = CampaignRun(level, forts.mapTo(linkedSetOf(), ::orient), marks.mapTo(linkedSetOf(), ::orient),
            CampaignRun.isolatedRivals(state))
        return state.copy(campaign = run)
    }

    private fun deploy() {
        val redDistance = if (assault) radius - if (level.world.id >= 3) 2 else 1 else radius
        val anchors = listOf(
            HexCoordinate(-radius, radius), HexCoordinate(redDistance, -redDistance),
            HexCoordinate(0, -radius + if (assault) 1 else 0),
            HexCoordinate(radius, 0)
        )
        owners.zip(anchors).forEach { (owner, hex) ->
            homes[owner] = hex
            set(hex, Terrain.CAPITAL, owner)
        }
        for ((owner, home) in homes) {
            val candidate = grid.neighborsOf(home).filter { it !in reserved }.let { neighbors ->
                if (owner == player) flank.firstOrNull { it in neighbors } ?: neighbors.first()
                else neighbors.minBy { it.distance(center) }
            }
            set(candidate, Terrain.PLAIN, owner)
        }
        if (assault && level.world.id >= 2) {
            // Put the supplied frontier one move short of adjacency to the first capital.
            val approach = homes.getValue(red)
            lane.takeWhile { it.distance(approach) >= 2 && cells.getValue(it).owner == Owner.NEUTRAL }
                .forEachIndexed { index, hex ->
                    set(hex, if (index == 0 || index == 2) Terrain.ENERGY else Terrain.PLAIN, player)
                }
        }
        lane.filter { cells.getValue(it).terrain != Terrain.CAPITAL }.forEach(reserved::add)
        flank.forEach(reserved::add)
    }

    private fun shapeTerrain() {
        when (level.layout) {
            LayoutPattern.PASS -> {
                val axis = level.variant % 2
                grid.coordinates.filter { it.r == axis && it.q + it.r !in -1..0 }
                    .forEach { if ((it.q + level.variant) % 3 != 0) mountain(it) }
            }
            LayoutPattern.CITADEL -> {
                clearNeutral(center, Terrain.CASTLE)
                grid.neighborsOf(center).filter { (it.q + it.r + level.variant) % 2 == 0 }
                    .forEach { clearNeutral(it, Terrain.FOREST) }
            }
            LayoutPattern.BARRIER -> {
                grid.coordinates.filter { it.q == 0 && it.r !in -1..1 }
                    .forEach(::mountain)
                val flankAngle = if (level.variant % 2 == 0) 1 else -1
                grid.coordinates.filter { it.q == flankAngle && it.r * flankAngle > 1 }
                    .forEach(::mountain)
            }
            LayoutPattern.ENERGY -> {
                flank.drop(1).filterIndexed { index, _ -> (index + level.variant) % 3 != 2 }
                    .take(5).forEach { clearNeutral(it, Terrain.ENERGY) }
                clearNeutral(center, Terrain.ENERGY)
            }
            LayoutPattern.RING -> {
                val home = homes.getValue(red)
                grid.neighborsOf(home).filter { it !in lane && it.q + it.r != -1 }
                    .take(3).forEach { if (level.variant % 2 == 0) mountain(it) else clearNeutral(it, Terrain.CASTLE) }
            }
            LayoutPattern.SPLIT -> cutLine()
            LayoutPattern.FRONTS -> {
                val left = HexCoordinate(-radius + 2, radius - 3)
                val right = HexCoordinate(-radius + 2, radius - 1)
                if (level.world.id >= 3 && !assault) {
                    if (cells.getValue(lane.first()).owner == Owner.NEUTRAL) set(lane.first(), Terrain.ENERGY, player)
                    val post = HexCoordinate(-radius + 1, radius)
                    if (cells[post]?.owner == Owner.NEUTRAL) set(post, Terrain.PLAIN, player)
                    listOf(left, right).filter { it in cells && cells[it]?.owner == Owner.NEUTRAL }
                        .forEach { clearNeutral(it, Terrain.ENERGY) }
                }
                clearNeutral(center, Terrain.CASTLE)
            }
            LayoutPattern.POCKET -> pocket()
            LayoutPattern.WALL -> {
                val wall = flank.drop(1).take(2)
                wall.forEach { clearNeutral(it, Terrain.CASTLE) }
                if (required(GoalType.HOLD) >= 8) {
                    val home = homes.getValue(player)
                    cells[home] = cells.getValue(home).copy(level = 2)
                    lane.first().takeIf { cells.getValue(it).owner == Owner.NEUTRAL }
                        ?.let { set(it, Terrain.CASTLE, player) }
                }
                // Leave a road through the middle while bordering the defense line.
                grid.coordinates.filter { it.q == 1 && it.r in 1..radius - 1 }.forEach(::mountain)
            }
            LayoutPattern.ASYMMETRY -> {
                val forward = lane.getOrNull(if (level.world.id >= 4) radius else radius - 1)
                forward?.let { if (cells.getValue(it).owner == Owner.NEUTRAL) set(it, Terrain.PLAIN, red) }
                clearNeutral(flank[1], Terrain.ENERGY)
                if (cells.getValue(lane.first()).owner == Owner.NEUTRAL) set(lane.first(), Terrain.ENERGY, player)
                val sidePost = HexCoordinate(-radius + 1, radius)
                if (cells[sidePost]?.owner == Owner.NEUTRAL) set(sidePost, Terrain.PLAIN, player)
                if (level.world.id >= 3) {
                    val foothold = HexCoordinate(-radius + 2, radius - 1)
                    if (cells[foothold]?.owner == Owner.NEUTRAL) set(foothold, Terrain.PLAIN, player)
                    if (required(GoalType.LAND) >= 10) {
                        val sanctuary = homes.getValue(player)
                        cells[sanctuary] = cells.getValue(sanctuary).copy(level = 2)
                        if (cells.getValue(lane[1]).owner == Owner.NEUTRAL) set(lane[1], Terrain.PLAIN, player)
                        if (cells.getValue(flank[1]).owner == Owner.NEUTRAL) set(flank[1], Terrain.ENERGY, player)
                    }
                }
                grid.coordinates.filter { it.q < 0 && it.q + it.r > 1 && (it.r + level.variant) % 2 == 0 }
                    .forEach(::mountain)
            }
        }
        if (goals.any { it.type == GoalType.CUT } && level.layout != LayoutPattern.SPLIT) cutLine()
        if (goals.any { it.type == GoalType.SIEGE } && level.layout != LayoutPattern.POCKET) pocket()
    }

    private fun cutLine() {
        val need = required(GoalType.CUT).coerceAtLeast(1)
        val home = homes.getValue(red)
        val road = generateSequence(home) { HexCoordinate(it.q - 1, it.r + 1) }
            .take(need + 3).drop(1).filter { it in cells && it !in homes.values }
            .takeWhile { cells.getValue(it).owner != player }.toList()
        if (road.size <= need) return
        for ((index, hex) in road.withIndex()) {
            set(hex, if (index == road.lastIndex) Terrain.ENERGY else Terrain.PLAIN, red)
        }
        val bridge = road[road.size - need - 1]
        val approach = grid.neighborsOf(bridge).filter { it.q + it.r == -1 && cells.getValue(it).owner == Owner.NEUTRAL }
        approach.minByOrNull { it.distance(homes.getValue(player)) }?.let { set(it, Terrain.PLAIN, player) }
        set(bridge, Terrain.FOREST, red)
        grid.neighborsOf(bridge).filter { it.q + it.r == 1 }.forEach(::mountain)
        marks.add(bridge)
    }

    private fun pocket() {
        val requested = required(GoalType.SIEGE).coerceIn(1, 5)
        val shape = listOf(HexCoordinate(-1, 1), HexCoordinate(0, 0), HexCoordinate(0, 1),
            HexCoordinate(1, 0), HexCoordinate(1, -1)).take(requested)
        pocketCells.addAll(shape)
        val shell = shape.flatMap(grid::neighborsOf).toSet() - shape.toSet()
        val perimeter = shell.filter { it !in homes.values }.sortedWith(
            compareByDescending<HexCoordinate> { it.q }.thenBy { if (level.variant % 2 == 0) it.r else -it.r }
        )
        val eastGate = perimeter.first()
        val twoGates = (required(GoalType.ENERGY) <= 2 && level.stars.second.any { it.type == GoalType.FORTS }) ||
            (level.world.id == 5 && requested > 1 && level.variant % 3 == 0)
        val gates = if (twoGates) setOf(eastGate, perimeter.maxBy { it.distance(eastGate) }) else setOf(eastGate)
        for (hex in shell) {
            if (hex !in homes.values) {
                set(hex, Terrain.PLAIN, if (hex in gates) Owner.NEUTRAL else player)
            }
        }
        for ((index, hex) in shape.withIndex()) {
            if (hex !in homes.values) set(hex, if (index < 2) Terrain.ENERGY else Terrain.PLAIN)
        }
        marks.addAll(gates)
    }

    private fun missionResources() {
        val home = homes.getValue(player)
        val requiredEnergy = maxOf(required(GoalType.ENERGY), if (level.world.id == 1) 2 else 3)
        val requiredForts = maxOf(required(GoalType.FORTS), if (level.layout == LayoutPattern.CITADEL) 2 else 0)
        val nearby = (flank + lane + grid.coordinates.sortedBy { it.distance(home) }).distinct()
            .filter { it in cells && it !in marks && it !in pocketCells && cells.getValue(it).owner == Owner.NEUTRAL &&
                cells.getValue(it).terrain != Terrain.MOUNTAIN }
        // The same route has alternate energy and fort objectives instead of a single fixed sequence.
        val startingEnergy = lane.first()
        if (startingEnergy in nearby && startingEnergy !in marks && level.layout != LayoutPattern.POCKET) {
            set(startingEnergy, Terrain.ENERGY)
        }
        val fortOrder = when {
            level.layout == LayoutPattern.CITADEL && center in nearby -> listOf(center) + nearby
            pocketCells.isNotEmpty() -> nearby.sortedWith(compareBy<HexCoordinate> {
                if (grid.neighborsOf(it).any { border -> cells.getValue(border).owner == player }) 0 else 1
            }.thenBy { it.distance(home) })
            else -> nearby
        }
        fortOrder.distinct().filter { cells.getValue(it).terrain != Terrain.ENERGY }.take(requiredForts).forEach {
            set(it, Terrain.CASTLE)
            forts.add(it)
        }
        val energyTiles = cells.values.count { it.terrain == Terrain.ENERGY && it.owner != red }
        nearby.asSequence().filter { it !in forts && cells.getValue(it).terrain != Terrain.ENERGY }
            .take((requiredEnergy - energyTiles).coerceAtLeast(0)).forEach { set(it, Terrain.ENERGY) }
        marks.addAll(forts)
    }

    private fun required(type: GoalType): Int = goals.filter { it.type == type }.maxOfOrNull { it.amount } ?: 0

    private fun fillBackground() {
        val random = Random(level.seed)
        for (hex in grid.coordinates) {
            if (hex in reserved) continue
            val terrain = level.terrain.sample(random.nextInt(100))
            if (terrain == Terrain.MOUNTAIN) mountain(hex) else set(hex, terrain)
        }
    }

    private fun clearNeutral(hex: HexCoordinate, terrain: Terrain) {
        if (cells[hex]?.owner == Owner.NEUTRAL) set(hex, terrain)
    }

    private fun set(hex: HexCoordinate, terrain: Terrain, owner: Owner = Owner.NEUTRAL) {
        require(hex in cells)
        cells[hex] = balance.cell(hex, terrain, owner)
        reserved.add(hex)
    }

    private fun mountain(hex: HexCoordinate) {
        if (hex in reserved || cells[hex]?.owner != Owner.NEUTRAL) return
        set(hex, Terrain.MOUNTAIN)
        if (!connected()) set(hex, Terrain.FOREST)
    }

    private fun connected(): Boolean {
        val frontier = ArrayDeque(listOf(homes.getValue(player)))
        val visited = frontier.toMutableSet()
        while (frontier.isNotEmpty()) {
            for (neighbor in grid.neighborsOf(frontier.removeFirst())) {
                if (cells.getValue(neighbor).terrain != Terrain.MOUNTAIN && visited.add(neighbor)) {
                    frontier.addLast(neighbor)
                }
            }
        }
        return visited.size == cells.values.count { it.terrain != Terrain.MOUNTAIN }
    }

    private fun orient(hex: HexCoordinate): HexCoordinate {
        var point = if (level.variant / 6 % 2 == 0) hex else HexCoordinate(hex.r, hex.q)
        repeat(level.variant % 6) { point = HexCoordinate(-point.r, point.q + point.r) }
        return point
    }
}
