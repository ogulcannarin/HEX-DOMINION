package com.hexdominion.game.core.replay

import com.hexdominion.game.core.model.GameState
import com.hexdominion.game.core.model.Outcome

data class EndlessRecords(val totalMaps: Long = 0, val bestStreak: Int = 0, val runs: Long = 0)
data class SurvivalRecords(val bestWave: Int = 0, val longestTurns: Int = 0, val runs: Long = 0)

/**
 * Lifetime records for the replay modes. Best scores and daily history keep their own
 * storage; these add the counters that a score alone cannot express.
 *
 * The view model reports a finished match more than once (when the move lands, when the result
 * screen opens, and when a finished save is reopened), so each update carries an event key and a
 * repeat of the last key is ignored.
 */
data class PersonalRecords(
    val endless: EndlessRecords = EndlessRecords(),
    val survival: SurvivalRecords = SurvivalRecords(),
    val lastEndlessEvent: String = "",
    val lastSurvivalEvent: String = ""
) {
    fun update(run: ReplayRun, game: GameState): PersonalRecords {
        val outcome = game.outcome ?: return this
        return when (run.mode) {
            ReplayMode.ENDLESS -> {
                // A won map extends the streak; any other outcome ends the run.
                val won = outcome == Outcome.WIN
                val event = "${run.seed}:${run.stage}:${if (won) "map" else "end"}"
                if (event == lastEndlessEvent) return this
                copy(lastEndlessEvent = event, endless = endless.copy(
                    totalMaps = endless.totalMaps + if (won) 1 else 0,
                    bestStreak = maxOf(endless.bestStreak, run.completed),
                    runs = endless.runs + if (won) 0 else 1
                ))
            }
            ReplayMode.SURVIVAL -> {
                val event = "${run.seed}:${game.turn}"
                if (event == lastSurvivalEvent) return this
                copy(lastSurvivalEvent = event, survival = SurvivalRecords(
                    bestWave = maxOf(survival.bestWave, run.stage),
                    longestTurns = maxOf(survival.longestTurns, survivedTurns(game)),
                    runs = survival.runs + 1
                ))
            }
            ReplayMode.DAILY -> this
        }
    }

    fun encode(): Map<String, String> = mapOf(
        "endless.maps" to endless.totalMaps.toString(),
        "endless.streak" to endless.bestStreak.toString(),
        "endless.runs" to endless.runs.toString(),
        "endless.event" to lastEndlessEvent,
        "survival.wave" to survival.bestWave.toString(),
        "survival.turns" to survival.longestTurns.toString(),
        "survival.runs" to survival.runs.toString(),
        "survival.event" to lastSurvivalEvent
    )

    companion object {
        /** The rounds the capital held: the round it fell does not count. */
        fun survivedTurns(game: GameState): Int = (game.turn - 1).coerceAtLeast(0)

        /** Reads stored values, treating anything missing or damaged as zero. */
        fun decode(values: Map<String, String?>): PersonalRecords {
            fun long(key: String) = values[key]?.toLongOrNull()?.coerceAtLeast(0) ?: 0
            fun int(key: String) = long(key).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            return PersonalRecords(
                EndlessRecords(long("endless.maps"), int("endless.streak"), long("endless.runs")),
                SurvivalRecords(int("survival.wave"), int("survival.turns"), long("survival.runs")),
                values["endless.event"].orEmpty(), values["survival.event"].orEmpty()
            )
        }
    }
}

/** All-time best daily score, derived from the per-day history that is already stored. */
fun DailyHistory.bestScore(): Long = allRecords().maxOfOrNull { it.bestScore } ?: 0
