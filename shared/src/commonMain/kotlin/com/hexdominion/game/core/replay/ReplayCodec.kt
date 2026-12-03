package com.hexdominion.game.core.replay

import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.hex.HexGrid
import com.hexdominion.game.core.model.*

/** Bounded checkpoints for the two persistent modes. Daily results use date-keyed records. */
class ReplayCodec(private val engine: GameEngine, private val modes: ReplayModes) {
    fun encode(checkpoint: ReplayCheckpoint): ByteArray {
        val output = ByteWriter()
        run {
            val (run, game) = checkpoint
            require(run.mode.persistent)
            output.writeInt(MAGIC)
            output.writeByte(VERSION)
            output.writeByte(run.mode.ordinal)
            output.writeLong(run.seed)
            output.writeInt(run.stage)
            output.writeInt(run.completed)
            output.writeLong(run.score)
            output.writeLong(run.captured)
            output.writeLong(run.sieges)
            output.writeLong(run.eliminated)
            output.writeUTF(run.notice.orEmpty())
            output.writeCoordinates(run.scoredCells)
            output.writeByte(run.scoredEmpires.size)
            run.scoredEmpires.forEach { output.writeByte(it.ordinal) }
            output.writeGame(game)
        }
        val content = output.toByteArray()
        output.writeInt(checksum(content, content.size))
        return output.toByteArray().also { require(it.size <= MAX_BYTES) }
    }

    fun decode(bytes: ByteArray, expected: ReplayMode): ReplayCheckpoint? {
        if (bytes.size !in 16..MAX_BYTES || !expected.persistent) return null
        return try {
            val contentLength = bytes.size - Int.SIZE_BYTES
            val check = ByteReader(bytes, contentLength).readInt()
            require(check == checksum(bytes, contentLength))
            val input = ByteReader(bytes, 0, contentLength)
            require(input.readInt() == MAGIC && input.readUnsignedByte() == VERSION)
            require(input.readEnum<ReplayMode>() == expected)
            val seed = input.readLong()
            val stage = input.readInt().also { require(it in 1..MAX_STAGE) }
            val completed = input.readInt().also { require(it in 0..stage) }
            val score = input.readLong().also { require(it in 0..MAX_TOTAL) }
            val captured = input.readLong().also { require(it in 0..MAX_TOTAL) }
            val sieges = input.readLong().also { require(it in 0..captured) }
            val eliminated = input.readLong().also { require(it in 0..MAX_TOTAL) }
            val notice = input.readUTF().takeIf(String::isNotEmpty)
            val scored = input.readCoordinates()
            val empires = List(input.readCount(3)) { input.readEnum<Owner>().also { require(it.ordinal >= 2) } }.toSet()
            val run = ReplayRun(expected, seed, stage, completed, score, captured, sieges, eliminated, scored, empires,
                notice = notice)
            val game = input.readGame(run)
            require(input.available() == 0 && game.cells.keys.containsAll(scored))
            ReplayCheckpoint(run, game)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun ByteWriter.writeGame(game: GameState) {
        val options = checkNotNull(game.options)
        writeLong(options.seed)
        writeByte(options.size.ordinal)
        writeByte(options.difficulty.ordinal)
        writeByte(game.turnOrder.size)
        for (owner in game.turnOrder) {
            writeByte(owner.ordinal)
            writeCoordinate(game.capitals.getValue(owner))
            writeByte(game.energyOf(owner))
        }
        writeInt(game.turn)
        writeByte(game.actor.ordinal)
        writeInt(game.stats.moves)
        writeInt(game.stats.captured)
        writeInt(game.stats.besieged)
        writeByte(game.outcome?.ordinal ?: ABSENT)
        writeByte(game.winner?.ordinal ?: ABSENT)
        for (hex in game.grid.coordinates) {
            val tile = game.cells.getValue(hex)
            writeByte(tile.owner.ordinal)
            writeByte(tile.terrain.ordinal)
            writeByte(tile.level)
        }
        writeByte(game.tactics.readyOnTurn.size)
        for ((seat, ready) in game.tactics.readyOnTurn) {
            writeByte(seat.first.ordinal)
            writeByte(seat.second.ordinal)
            writeInt(ready)
        }
        writeByte(game.tactics.effects.size)
        game.tactics.effects.forEach {
            writeByte(it.power.ordinal)
            writeByte(it.caster.ordinal)
            writeCoordinate(it.target)
            writeInt(it.expiresOnTurn)
        }
        writeBoolean(game.tactics.spentPower)
        writeByte(game.tactics.capturesLeft ?: ABSENT)
        game.campaign?.let {
            writeInt(it.peakCut)
            writeInt(it.upgradesMade)
            writeInt(it.survivedRounds)
        }
    }

    private fun ByteReader.readGame(run: ReplayRun): GameState {
        val seed = readLong()
        val size = readEnum<MapSize>()
        val difficulty = readEnum<Difficulty>()
        val grid = HexGrid.radius(size.radius)
        val capitals = linkedMapOf<Owner, HexCoordinate>()
        val energy = mutableMapOf<Owner, Int>()
        repeat(readCount(4)) {
            val owner = readEnum<Owner>()
            require(owner != Owner.NEUTRAL && owner !in capitals)
            capitals[owner] = readCoordinate().also { require(it in grid.coordinates && it !in capitals.values) }
            energy[owner] = readCount(engine.balance.maxEnergy)
        }
        val seats = capitals.keys.toList()
        require(seats.size in 2..4 && seats.first() == Owner.PLAYER)
        val options = MatchOptions(seed, seats.size - 1, size, difficulty)
        val turn = readInt().also { require(it >= 1) }
        val actor = readEnum<Owner>().also { require(it in seats) }
        val stats = GameStats(readNonNegative(), readNonNegative(), readNonNegative())
        require(stats.besieged <= stats.captured)
        val outcome = readNullableEnum<Outcome>()
        val winner = readNullableEnum<Owner>().also { require(it == null || it in seats) }
        val cells = grid.coordinates.associateWith { hex ->
            val owner = readEnum<Owner>()
            val terrain = readEnum<Terrain>()
            val level = readUnsignedByte()
            require((owner == Owner.NEUTRAL || owner in seats) && level in 1..3)
            require(terrain != Terrain.MOUNTAIN || owner == Owner.NEUTRAL)
            engine.balance.cell(hex, terrain, owner).copy(level = level)
        }
        require(capitals.values.all { cells[it]?.terrain == Terrain.CAPITAL })
        if (outcome == null) require(cells[capitals.getValue(actor)]?.owner == actor)
        val cooldowns = buildMap {
            repeat(readCount(16)) {
                val owner = readEnum<Owner>().also { require(it in seats) }
                val power = readEnum<Power>()
                put(owner to power, readNonNegative())
            }
        }
        val effects = List(readCount(16)) {
            val power = readEnum<Power>().also { require(it == Power.SHIELD || it == Power.SABOTAGE) }
            val owner = readEnum<Owner>().also { require(it in seats) }
            val hex = readCoordinate().also { require(it in cells) }
            TimedDefense(power, owner, hex, readNonNegative())
        }
        val spent = readBoolean()
        val captures = readUnsignedByte().let {
            require(it == ABSENT || it in 0..2)
            if (it == ABSENT) null else it
        }
        val mission = if (run.mode == ReplayMode.ENDLESS) {
            val original = modes.endless(run.seed, run.stage)
            require(original.options == options && original.capitals == capitals)
            require(turn <= engine.turnLimit(original))
            requireNotNull(original.campaign).copy(peakCut = readNonNegative(), upgradesMade = readNonNegative(),
                survivedRounds = readNonNegative())
        } else {
            require(size == MapSize.LARGE && seed == run.seed && run.stage == (turn - 1) / 6 + 1)
            null
        }
        return GameState(grid, cells, seats, capitals, energy, turn, actor, stats, outcome, options,
            TurnTactics(cooldowns, effects, spent, captures), winner, mission, survival = run.mode == ReplayMode.SURVIVAL)
    }

    private fun ByteWriter.writeCoordinate(hex: HexCoordinate) {
        writeByte(hex.q)
        writeByte(hex.r)
    }

    private fun ByteWriter.writeCoordinates(coordinates: Set<HexCoordinate>) {
        writeByte(coordinates.size)
        coordinates.forEach { writeCoordinate(it) }
    }

    private fun ByteReader.readCoordinate() = HexCoordinate(readByte().toInt(), readByte().toInt())
    private fun ByteReader.readCoordinates() = List(readCount(91)) { readCoordinate() }.toSet()
    private fun ByteReader.readCount(max: Int) = readUnsignedByte().also { require(it <= max) }
    private fun ByteReader.readNonNegative() = readInt().also { require(it >= 0) }
    private inline fun <reified E : Enum<E>> ByteReader.readEnum(): E =
        requireNotNull(enumValues<E>().getOrNull(readUnsignedByte()))
    private inline fun <reified E : Enum<E>> ByteReader.readNullableEnum(): E? =
        readUnsignedByte().let { if (it == ABSENT) null else requireNotNull(enumValues<E>().getOrNull(it)) }

    private fun checksum(bytes: ByteArray, length: Int) = Crc32.of(bytes, length)

    companion object {
        const val MAX_BYTES = 8192
        private const val MAGIC = 0x48455852
        private const val VERSION = 1
        private const val ABSENT = 255
        private const val MAX_STAGE = Int.MAX_VALUE / 6
        private const val MAX_TOTAL = 1_000_000_000_000L
    }
}
