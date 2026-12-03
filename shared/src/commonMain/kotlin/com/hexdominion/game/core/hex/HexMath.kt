package com.hexdominion.game.core.hex

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class HexCoordinate(val q: Int, val r: Int) {
    val s: Int get() = -q - r

    fun neighbors(): List<HexCoordinate> = directions.map { HexCoordinate(q + it.q, r + it.r) }

    fun distance(other: HexCoordinate): Int =
        maxOf(abs(q - other.q), abs(r - other.r), abs(s - other.s))

    private companion object {
        val directions = listOf(
            HexCoordinate(1, 0), HexCoordinate(1, -1), HexCoordinate(0, -1),
            HexCoordinate(-1, 0), HexCoordinate(-1, 1), HexCoordinate(0, 1)
        )
    }
}

data class HexPoint(val x: Double, val y: Double)

object HexMath {
    private val rootThree = sqrt(3.0)

    fun toPixel(hex: HexCoordinate): HexPoint =
        HexPoint(rootThree * (hex.q + hex.r / 2.0), 1.5 * hex.r)

    fun fromPixel(x: Double, y: Double): HexCoordinate =
        cubeRound(x / rootThree - y / 3.0, 2.0 * y / 3.0)

    fun cubeRound(q: Double, r: Double): HexCoordinate {
        val s = -q - r
        var roundedQ = q.roundToInt()
        var roundedR = r.roundToInt()
        val roundedS = s.roundToInt()
        val qError = abs(roundedQ - q)
        val rError = abs(roundedR - r)
        val sError = abs(roundedS - s)
        if (qError > rError && qError > sError) roundedQ = -roundedR - roundedS
        else if (rError > sError) roundedR = -roundedQ - roundedS
        return HexCoordinate(roundedQ, roundedR)
    }
}

data class HexLayout(val size: Double, val origin: HexPoint) {
    fun center(hex: HexCoordinate): HexPoint {
        val point = HexMath.toPixel(hex)
        return HexPoint(origin.x + point.x * size, origin.y + point.y * size)
    }

    fun hit(x: Double, y: Double, grid: HexGrid): HexCoordinate? =
        HexMath.fromPixel((x - origin.x) / size, (y - origin.y) / size)
            .takeIf { it in grid.coordinates }

    companion object {
        fun fit(grid: HexGrid, width: Double, height: Double): HexLayout {
            val centers = grid.coordinates.map(HexMath::toPixel)
            val halfWidth = sqrt(3.0) * 0.5
            val left = centers.minOf { it.x } - halfWidth
            val right = centers.maxOf { it.x } + halfWidth
            val top = centers.minOf { it.y } - 1.0
            val bottom = centers.maxOf { it.y } + 1.0
            val size = min(width / (right - left), height / (bottom - top)).coerceAtLeast(0.001)
            return HexLayout(size, HexPoint(
                width / 2 - (left + right) / 2 * size,
                height / 2 - (top + bottom) / 2 * size
            ))
        }
    }
}

class HexGrid(coordinates: Collection<HexCoordinate>) {
    val coordinates: Set<HexCoordinate> = coordinates.toSet()
    private val neighbors = this.coordinates.associateWith { it.neighbors().filter(this.coordinates::contains) }

    init { require(this.coordinates.isNotEmpty()) }

    fun neighborsOf(hex: HexCoordinate): List<HexCoordinate> = neighbors[hex].orEmpty()
    fun isBorder(hex: HexCoordinate): Boolean = hex in coordinates && neighborsOf(hex).size < 6

    companion object {
        fun radius(radius: Int): HexGrid {
            require(radius >= 0)
            val coordinates = buildList {
                for (q in -radius..radius) {
                    for (r in maxOf(-radius, -q - radius)..minOf(radius, -q + radius)) {
                        add(HexCoordinate(q, r))
                    }
                }
            }
            return HexGrid(coordinates)
        }
    }
}
