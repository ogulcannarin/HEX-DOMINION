package com.hexdominion.game.core.replay

import com.hexdominion.game.core.model.*

internal object ReplayScoring {
    private data class Rates(val tile: Int, val fort: Int, val siege: Int, val capital: Int, val empire: Int)
    private val conquest = Rates(10, 14, 9, 42, 65)
    private val survival = Rates(4, 9, 6, 20, 28)

    fun move(run: ReplayRun, actor: Owner, move: MoveResult): ReplayRun {
        val won = move.state.outcome == Outcome.WIN
        if (actor != Owner.PLAYER && !won) return run
        val fresh = move.captures.filter { it.owner == Owner.PLAYER && it.before.coordinate !in run.scoredCells }
        val empire = move.eliminated?.takeIf { actor == Owner.PLAYER && it !in run.scoredEmpires }
        val rates = if (run.mode == ReplayMode.SURVIVAL) survival else conquest
        val points = fresh.sumOf { capture ->
            rates.tile + (if (capture.before.terrain == Terrain.CASTLE) rates.fort else 0) +
                (if (capture.before.terrain == Terrain.CAPITAL) rates.capital else 0) +
                (if (capture.wave > 0) rates.siege else 0)
        } + (if (empire != null) rates.empire else 0)
        val completion = if (won) when (run.mode) {
            ReplayMode.ENDLESS -> 150 + run.stage.coerceAtMost(40) * 12 + (45 - move.state.turn).coerceAtLeast(0) * 2
            ReplayMode.DAILY -> dailyBonus(checkNotNull(run.dailyKind), move.state)
            ReplayMode.SURVIVAL -> 0
        } else 0
        return run.copy(
            score = run.score + points + completion,
            captured = run.captured + fresh.size,
            sieges = run.sieges + if (fresh.any { it.wave > 0 }) 1 else 0,
            eliminated = run.eliminated + if (empire != null) 1 else 0,
            scoredCells = run.scoredCells + fresh.map { it.before.coordinate },
            scoredEmpires = run.scoredEmpires + listOfNotNull(empire),
            completed = run.completed + if (won) 1 else 0
        )
    }

    fun wave(run: ReplayRun, contested: Boolean): ReplayRun = if (!contested) run else
        run.copy(score = run.score + 80 + run.stage.coerceAtMost(30) * 8, completed = run.completed + 1)

    private fun dailyBonus(kind: DailyKind, game: GameState): Int {
        val speed = (checkNotNull(game.campaign).definition.maxTurns - game.turn).coerceAtLeast(0)
        val reserve = game.energyOf(Owner.PLAYER)
        val emphasis = when (kind) {
            DailyKind.CAPITAL -> speed * 14
            DailyKind.LAND -> game.territory(Owner.PLAYER) * 10 + speed * 5
            DailyKind.SIEGE -> game.stats.besieged * 38
            DailyKind.ENERGY -> reserve * 24 + speed * 3
            DailyKind.FORTS -> game.campaign.forts.count { game.cells[it]?.owner == Owner.PLAYER } * 60
            DailyKind.RIVALS -> speed * 12
            DailyKind.SUPPLY -> game.campaign.peakCut * 45
            DailyKind.POWERS -> reserve * 12 + speed * 10
            DailyKind.DEFENSE -> game.territory(Owner.PLAYER) * 12 + reserve * 15
        }
        return 1000 + emphasis
    }
}
