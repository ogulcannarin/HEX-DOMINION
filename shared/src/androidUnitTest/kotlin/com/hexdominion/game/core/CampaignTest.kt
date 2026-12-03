package com.hexdominion.game.core

import com.hexdominion.game.core.campaign.*
import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.model.*
import org.junit.Assert.*
import org.junit.Test

class CampaignTest {
    private val engine = GameEngine()
    private val catalog = CampaignCatalog.builtIn

    @Test fun loadsAllWorldsAndTheirAuthoredObjectives() {
        assertEquals((1..200).toList(), catalog.levels.map { it.id })
        assertEquals(listOf(20, 30, 40, 50, 60), World.entries.map { world ->
            catalog.levels.count { it.world == world }
        })
        assertEquals(20, catalog.levels.count { it.special })
        assertEquals(10, catalog.levels.map { it.layout }.toSet().size)
        assertEquals(200, catalog.levels.map { it.name }.toSet().size)
        val goals = catalog.levels.flatMap { it.mainGoals }
        assertTrue(goals.map { it.type }.containsAll(listOf(GoalType.CAPITAL, GoalType.LAND,
            GoalType.ENERGY, GoalType.SIEGE, GoalType.HOLD, GoalType.CUT, GoalType.ELIMINATE, GoalType.FORTS, GoalType.TIME)))
        assertTrue(catalog.levels.take(20).all { !it.upgrades && it.powers.isEmpty() })
    }

    @Test fun all200LayoutsHaveLegalStartsReachableCapitalsAndSufficientObjectiveTerrain() {
        val signatures = mutableSetOf<List<Any>>()
        for (level in catalog.levels) {
            val game = engine.newGame(level)
            val label = "Level ${level.id}"
            assertEquals(label, level.opponents + 1, game.turnOrder.size)
            assertEquals(label, game.grid.coordinates, game.cells.keys)
            assertEquals(label, level.startingEnergy, game.energyOf(Owner.PLAYER))
            assertTrue(label, game.turnOrder.all { game.alive(it) && game.territory(it) >= 2 })
            assertTrue(label, game.cells.values.none { it.terrain == Terrain.MOUNTAIN && it.owner != Owner.NEUTRAL })
            assertTrue(label, engine.candidates(game).isNotEmpty())
            assertTrue(label, engine.candidates(game).values.any { it <= level.startingEnergy })
            val connected = reachable(game, game.capitals.getValue(Owner.PLAYER))
            assertTrue(label, connected.containsAll(game.capitals.values))
            assertEquals(label, game.cells.values.count { it.terrain != Terrain.MOUNTAIN }, connected.size)
            val run = checkNotNull(game.campaign)
            assertTrue(label, run.forts.all { game.cells[it]?.terrain == Terrain.CASTLE })
            assertTrue(label, run.marked.all { it in connected })
            assertFalse(label, level.mainGoals.all { run.met(game, it) })
            for (goal in level.mainGoals + level.stars.second + level.stars.third) {
                assertTrue(label, when (goal.type) {
                    GoalType.ENERGY -> goal.amount <= game.cells.values.count { it.terrain == Terrain.ENERGY }
                    GoalType.FORTS -> goal.amount <= run.forts.size
                    GoalType.LAND, GoalType.SIEGE, GoalType.CUT -> goal.amount <= connected.size
                    GoalType.TIME, GoalType.HOLD -> goal.amount <= level.maxTurns
                    GoalType.UPGRADE -> level.upgrades
                    GoalType.RESERVE -> goal.amount <= engine.balance.maxEnergy
                    GoalType.CAPITAL, GoalType.ELIMINATE -> true
                })
            }
            signatures.add(game.cells.values.sortedWith(compareBy({ it.coordinate.q }, { it.coordinate.r }))
                .flatMap { listOf(it.terrain, it.owner) })
        }
        assertEquals(200, signatures.size)
    }

    @Test fun earnsStarsFirstMissionAndReplaysTheExactMap() {
        val level = checkNotNull(catalog[1])
        val game = engine.newGame(level)
        val target = engine.candidates(game).keys.first { game.cells.getValue(it).terrain == Terrain.ENERGY }
        val won = engine.play(game, Owner.PLAYER, GameAction.Capture(target)).state
        assertEquals(Outcome.WIN, won.outcome)
        assertEquals(3, won.campaign?.starsEarned(won))
        val replay = engine.newGame(level)
        assertEquals(game.cells, replay.cells)
        assertEquals(game.energy, replay.energy)
        assertEquals(1, replay.turn)
    }

    @Test fun campaignTimeoutIsDefeatWhileCompletedDefenseWinsOnFinalRound() {
        val first = checkNotNull(catalog[1])
        val impossibleOnPass = engine.newGame(first.copy(maxTurns = 3,
            stars = first.stars.copy(third = Goal(GoalType.TIME, 3))))
        fun playPass(initial: GameState): GameState {
            var game = initial
            repeat(6) {
                if (game.outcome == null) game = engine.play(game, game.actor, GameAction.Pass).state
            }
            return game
        }
        val loss = playPass(impossibleOnPass)
        assertEquals(Outcome.LOSS, loss.outcome)
        assertEquals(3, loss.turn)
        val survival = first.copy(mainGoals = listOf(Goal(GoalType.HOLD, 3)), maxTurns = 3)
        val defended = playPass(engine.newGame(survival))
        assertEquals(Outcome.WIN, defended.outcome)
        assertEquals(3, defended.campaign?.survivedRounds)
    }

    @Test fun captureOfCapitalAloneDoesNotFinishACompositeMission() {
        val level = checkNotNull(catalog[10]).copy(mainGoals = listOf(Goal(GoalType.CAPITAL), Goal(GoalType.ENERGY)))
        val game = engine.newGame(level)
        val capital = game.capitals.getValue(Owner.ENEMY_RED)
        val neighbor = game.grid.neighborsOf(capital).first { it !in game.capitals.values }
        val prepared = game.copy(cells = game.cells + (neighbor to engine.balance.cell(neighbor, Terrain.PLAIN, Owner.PLAYER)))
        val result = engine.play(prepared, Owner.PLAYER, GameAction.Capture(capital)).state
        assertNull(result.outcome)
        assertEquals(Owner.PLAYER, result.actor)
        assertFalse(result.alive(Owner.ENEMY_RED))
    }

    @Test fun capturesCampaignProgressWithoutOverwritingABetterResult() {
        val empty = CampaignProgress()
        assertTrue(empty.unlocked(1))
        assertFalse(empty.unlocked(2))
        assertFalse(empty.unlocked(201))
        val failed = empty.begin(1).finish(1, 0, 7)
        assertEquals(LevelRecord(0, 0, 1), failed.record(1))
        assertFalse(failed.unlocked(2))
        val won = failed.begin(1).finish(1, 2, 9).begin(1).finish(1, 1, 7)
        assertEquals(LevelRecord(2, 7, 3), won.record(1))
        val improved = won.begin(1).finish(1, 3, 10)
        assertEquals(LevelRecord(3, 7, 4), improved.record(1))
        assertTrue(improved.unlocked(2))
        assertEquals(2, improved.currentLevel)
        assertEquals(1, improved.completed(World.FIRST))
        val final = (1..200).fold(empty) { progress, id -> progress.begin(id).finish(id, 3, 3) }
        assertEquals(600, final.totalStars)
    }

    @Test fun recordEncodingIgnoresMalformedAndFutureRecords() {
        val record = LevelRecord(3, 6, 9)
        assertEquals(record, LevelRecord.decode(record.encode()))
        for (invalid in listOf(null, "", "4,6,9", "0,6,9", "3,0,9", "3,6,-1", "3,6,9,1")) {
            assertNull(LevelRecord.decode(invalid))
        }
    }

    @Test fun unavailablePowerAndUpgradeDoNotChangeTheBoard() {
        val game = engine.newGame(checkNotNull(catalog[1]))
        val power = engine.play(game, Owner.PLAYER, GameAction.Activate(Power.BLITZ))
        assertEquals(MoveError.LEVEL_RESTRICTION, power.error)
        assertSame(game, power.state)
        val upgrade = engine.play(game, Owner.PLAYER, GameAction.Upgrade(game.capitals.getValue(Owner.PLAYER)))
        assertEquals(MoveError.LEVEL_RESTRICTION, upgrade.error)
        assertSame(game, upgrade.state)
    }

    private fun reachable(game: GameState, source: HexCoordinate): Set<HexCoordinate> {
        val visited = mutableSetOf(source)
        val frontier = ArrayDeque(visited)
        while (frontier.isNotEmpty()) {
            for (next in game.grid.neighborsOf(frontier.removeFirst())) {
                if (game.cells.getValue(next).terrain != Terrain.MOUNTAIN && visited.add(next)) frontier.addLast(next)
            }
        }
        return visited
    }
}
