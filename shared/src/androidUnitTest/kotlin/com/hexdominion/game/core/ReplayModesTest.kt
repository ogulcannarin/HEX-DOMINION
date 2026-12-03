package com.hexdominion.game.core

import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.model.*
import com.hexdominion.game.core.replay.*
import org.junit.Assert.*
import org.junit.Test
import kotlinx.datetime.LocalDate

class ReplayModesTest {
    private val engine = GameEngine()
    private val modes = ReplayModes(engine)
    private val codec = ReplayCodec(engine, modes)
    private val today = LocalDate(2026, 12, 3)

    // --- Endless Conquest ---

    @Test fun winningAMapMovesTheRunToAFreshMap() {
        val start = modes.new(ReplayMode.ENDLESS, 77, today)
        val won = start.copy(game = start.game.copy(outcome = Outcome.WIN, winner = Owner.PLAYER),
            run = start.run.copy(completed = 1))
        val next = modes.next(won)
        assertEquals(2, next.run.stage)
        assertEquals(1, next.run.completed)
        assertNull(next.game.outcome)
        assertEquals(1, next.game.turn)
        assertNotEquals(start.game.cells, next.game.cells)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aLostMapCannotContinueTheRun() {
        val start = modes.new(ReplayMode.ENDLESS, 77, today)
        modes.next(start.copy(game = start.game.copy(outcome = Outcome.LOSS)))
    }

    @Test fun difficultyNeverDropsAndKeepsRisingPastTheLastTier() {
        for (seed in listOf(1L, 42L, 9001L)) {
            var previousDifficulty = Difficulty.EASY
            for (stage in 1..30) {
                val definition = checkNotNull(modes.endless(seed, stage).campaign).definition
                assertTrue("seed $seed stage $stage", definition.difficulty >= previousDifficulty)
                previousDifficulty = definition.difficulty
            }
        }
        val base = checkNotNull(modes.endless(5, 1).campaign).definition.copy(enemyEnergy = 5, startingEnergy = 6)
        val pressure = (14..60).map { modes.escalate(base, it) }
        // Rivals gain energy one step at a time, then the player's start shrinks, never below 3.
        pressure.zipWithNext().forEach { (a, b) ->
            assertTrue(b.enemyEnergy >= a.enemyEnergy && b.enemyEnergy - a.enemyEnergy <= 1)
            assertTrue(b.startingEnergy <= a.startingEnergy && a.startingEnergy - b.startingEnergy <= 1)
        }
        assertEquals(base, pressure.first())
        assertEquals(engine.balance.maxEnergy, pressure.last().enemyEnergy)
        assertTrue(pressure.last().startingEnergy in 3 until base.startingEnergy)
    }

    @Test fun lateEndlessMapsStillStartPlayable() {
        for (stage in listOf(15, 25, 40, 80)) {
            val game = modes.endless(31, stage)
            assertNull(game.outcome)
            assertTrue("stage $stage", engine.candidates(game).values.any { it <= game.energyOf(Owner.PLAYER) })
        }
    }

    @Test fun lateEndlessSavesSurviveARestart() {
        val checkpoint = ReplayCheckpoint(ReplayRun(ReplayMode.ENDLESS, 31, stage = 22, completed = 21, score = 900),
            modes.endless(31, 22))
        val restored = checkNotNull(codec.decode(codec.encode(checkpoint), ReplayMode.ENDLESS))
        assertEquals(checkpoint.run, restored.run)
        assertEquals(checkpoint.game.cells, restored.game.cells)
        assertEquals(checkpoint.game.energy, restored.game.energy)
    }

    // --- Daily Challenge ---

    @Test fun theSameDayAlwaysBuildsTheSameChallenge() {
        val a = modes.daily(today)
        val b = ReplayModes(GameEngine()).daily(today)
        assertEquals(ReplayModes.dailySeed(today), ReplayModes.dailySeed(LocalDate.parse("2026-12-03")))
        assertEquals(a.kind, b.kind)
        assertEquals(a.game.cells, b.game.cells)
        assertEquals(a.game.energy, b.game.energy)
    }

    @Test fun aNewDayBringsANewChallenge() {
        val tomorrow = modes.daily(today.plusDays(1))
        assertNotEquals(ReplayModes.dailySeed(today), ReplayModes.dailySeed(today.plusDays(1)))
        assertNotEquals(modes.daily(today).game.cells, tomorrow.game.cells)
    }

    @Test fun everyDailyKindIncludingDefenseStartsPlayable() {
        val days = (0L until 40L).map { today.plusDays(it) }
        val missions = days.map(modes::daily)
        assertEquals(DailyKind.entries.toSet(), missions.map { it.kind }.toSet())
        for (mission in missions) assertTrue("${mission.day} ${mission.kind}", modes.validStart(mission.game))
        val defense = missions.first { it.kind == DailyKind.DEFENSE }
        assertTrue(checkNotNull(defense.game.campaign).definition.mainGoals.any { it.type == com.hexdominion.game.core.campaign.GoalType.HOLD })
    }

    @Test fun replayingADayKeepsTheEarlierResult() {
        val history = DailyHistory().finish(today, won = true, score = 1400).finish(today, won = false, score = 300)
        assertEquals(DailyRecord(won = true, bestScore = 1400), history.record(today))
        val streak = history.finish(today.minusDays(1), true, 900).finish(today.minusDays(3), true, 2000).streak(today)
        assertEquals(2, streak.current)
        assertEquals(2, streak.longest)
        assertEquals(3, streak.completed)
        assertEquals(2000, history.finish(today.minusDays(3), true, 2000).bestScore())
    }

    // --- Survival ---

    @Test fun wavesArriveOnScheduleAndGrowStronger() {
        var checkpoint = modes.new(ReplayMode.SURVIVAL, 12, today)
        assertTrue(checkpoint.game.survival)
        val waves = mutableListOf<Pair<Int, GameState>>()
        while (checkpoint.game.turn < ReplayModes.nextWaveTurn(2) && checkpoint.game.outcome == null) {
            val before = checkpoint.game
            val move = engine.play(before, before.actor, GameAction.Pass)
            checkpoint = modes.advance(checkpoint.run, before, move)
            if (checkpoint.run.stage != waves.lastOrNull()?.first ?: 1) waves.add(checkpoint.run.stage to checkpoint.game)
        }
        assertEquals(listOf(2, 3), waves.map { it.first })
        assertEquals(ReplayModes.nextWaveTurn(1), waves[0].second.turn)
        assertEquals(ReplayModes.nextWaveTurn(2), waves[1].second.turn)
        // Each wave adds an empire that starts armed with the wave's surge.
        assertTrue(waves[0].second.alive(Owner.ENEMY_YELLOW))
        assertTrue(waves[1].second.alive(Owner.ENEMY_PURPLE))
        assertEquals(4 + ReplayModes.waveSurge(3), waves[1].second.energyOf(Owner.ENEMY_PURPLE))
        assertTrue((1..40).zipWithNext().all { (a, b) -> ReplayModes.waveSurge(b) >= ReplayModes.waveSurge(a) })
        // The codec ties the wave to the turn, so a mid-run save reloads.
        assertNotNull(codec.decode(codec.encode(checkpoint), ReplayMode.SURVIVAL))
    }

    @Test fun losingTheCapitalEndsSurvival() {
        val start = modes.new(ReplayMode.SURVIVAL, 12, today).game
        val home = start.capitals.getValue(Owner.PLAYER)
        val attacker = start.grid.neighborsOf(home).first { start.cells.getValue(it).owner == Owner.NEUTRAL &&
            start.cells.getValue(it).terrain != Terrain.MOUNTAIN }
        val staged = start.copy(actor = Owner.ENEMY_RED, turn = 9,
            cells = start.cells + (attacker to start.cells.getValue(attacker).copy(owner = Owner.ENEMY_RED)),
            energy = start.energy + (Owner.ENEMY_RED to engine.balance.maxEnergy))
        val fall = engine.play(staged, Owner.ENEMY_RED, GameAction.Capture(home))
        assertNull(fall.error)
        assertEquals(Outcome.LOSS, fall.state.outcome)
        assertNotNull(engine.play(fall.state, Owner.PLAYER, GameAction.Pass).error)
    }

    // --- Personal records ---

    @Test fun endlessRecordsCountMapsStreaksAndRunsOnce() {
        val game = modes.endless(3)
        var records = PersonalRecords()
        val run = ReplayRun(ReplayMode.ENDLESS, 3, stage = 1, completed = 1)
        val won = game.copy(outcome = Outcome.WIN)
        records = records.update(run, won).update(run, won)        // reported twice by the view model
        records = records.update(run.copy(stage = 2, completed = 2), won)
        val lost = run.copy(stage = 3, completed = 2)
        records = records.update(lost, game.copy(outcome = Outcome.LOSS)).update(lost, game.copy(outcome = Outcome.LOSS))
        assertEquals(EndlessRecords(totalMaps = 2, bestStreak = 2, runs = 1), records.endless)
        // A shorter later run keeps the best streak.
        val second = ReplayRun(ReplayMode.ENDLESS, 4, stage = 1, completed = 0)
        records = records.update(second, game.copy(outcome = Outcome.LOSS))
        assertEquals(EndlessRecords(totalMaps = 2, bestStreak = 2, runs = 2), records.endless)
        assertSame(records, records.update(second, game))          // unfinished games change nothing
    }

    @Test fun survivalRecordsKeepTheBestWaveAndLongestStand() {
        val game = modes.new(ReplayMode.SURVIVAL, 8, today).game
        val long = PersonalRecords().update(ReplayRun(ReplayMode.SURVIVAL, 8, stage = 4),
            game.copy(turn = 22, outcome = Outcome.LOSS))
        val short = long.update(ReplayRun(ReplayMode.SURVIVAL, 9, stage = 2), game.copy(turn = 9, outcome = Outcome.LOSS))
        assertEquals(SurvivalRecords(bestWave = 4, longestTurns = 21, runs = 2), short.survival)
        assertSame(short, short.update(ReplayRun(ReplayMode.SURVIVAL, 9, stage = 2), game.copy(turn = 9, outcome = Outcome.LOSS)))
    }

    @Test fun recordsRoundTripThroughStorageAndIgnoreDamage() {
        val records = PersonalRecords(EndlessRecords(14, 6, 3), SurvivalRecords(7, 40, 5), "1:7:end", "9:40")
        assertEquals(records, PersonalRecords.decode(records.encode()))
        val damaged = PersonalRecords.decode(mapOf("endless.maps" to "x", "survival.wave" to "-4", "endless.streak" to null))
        assertEquals(PersonalRecords(), damaged)
    }
}
