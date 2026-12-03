package com.hexdominion.game.core.campaign

data class LevelRecord(val stars: Int = 0, val bestTurns: Int = 0, val attempts: Int = 0) {
    init {
        require(stars in 0..3 && bestTurns >= 0 && attempts >= 0)
        require((stars == 0) == (bestTurns == 0))
    }

    fun encode(): String = "$stars,$bestTurns,$attempts"

    companion object {
        fun decode(text: String?): LevelRecord? {
            val parts = text?.split(',') ?: return null
            if (parts.size != 3) return null
            val stars = parts[0].toIntOrNull() ?: return null
            val turns = parts[1].toIntOrNull() ?: return null
            val attempts = parts[2].toIntOrNull() ?: return null
            return runCatching { LevelRecord(stars, turns, attempts) }.getOrNull()
        }
    }
}

data class CampaignProgress(val records: Map<Int, LevelRecord> = emptyMap()) {
    fun record(id: Int): LevelRecord = records[id] ?: LevelRecord()

    fun unlocked(id: Int): Boolean =
        id in 1..200 && (id == 1 || record(id).stars > 0 || record(id - 1).stars > 0)

    val currentLevel: Int get() = (1..200).firstOrNull { record(it).stars == 0 && unlocked(it) } ?: 200
    val totalStars: Int get() = (1..200).sumOf { record(it).stars }

    fun completed(world: World): Int = world.levels.count { record(it).stars > 0 }

    fun begin(id: Int): CampaignProgress {
        require(unlocked(id))
        val previous = record(id)
        val next = previous.copy(attempts = if (previous.attempts == Int.MAX_VALUE) Int.MAX_VALUE else previous.attempts + 1)
        return copy(records = records + (id to next))
    }

    fun finish(id: Int, stars: Int, turns: Int): CampaignProgress {
        require(unlocked(id) && stars in 0..3 && turns > 0)
        if (stars == 0) return this
        val previous = record(id)
        val next = previous.copy(stars = maxOf(previous.stars, stars), bestTurns =
            if (previous.bestTurns == 0) turns else minOf(previous.bestTurns, turns))
        return copy(records = records + (id to next))
    }
}
