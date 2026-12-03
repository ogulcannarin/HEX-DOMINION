package com.hexdominion.game.core

import com.hexdominion.game.core.ai.EnemyAI
import com.hexdominion.game.core.ai.Strategy
import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.model.*
import java.util.Locale
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class StrategySimulationTest {
    private val engine = GameEngine()
    private val ai = EnemyAI(engine)
    private val powers = mutableMapOf<Power, Int>()
    private val strategies = mutableMapOf<Strategy, Int>()
    private val winnerCounts = mutableMapOf<Owner?, Int>()
    private val standing = Difficulty.entries.associateWith { mutableListOf<Outcome>() }
    private val fieldWinsBySize = mutableMapOf<MapSize, Int>()
    private var actions = 0
    private var rounds = 0
    private var sampleCount = 0
    private var totalEnergy = 0
    private var fullEnergy = 0
    private var zeroEnergy = 0
    private var isolatedTurns = 0
    private var pairedFirstWins = 0
    private var pairedSecondWins = 0
    private var pairedDraws = 0
    private var pairedLimit = 0
    private var overallLimit = 0
    private var upgrades = 0

    @Test fun completes324DeterministicMatchesAndReportsBalance() {
        val started = System.nanoTime()

        // Mirror the first seat on each seed with identical difficulty for both bots.
        for (size in MapSize.entries) for (difficulty in Difficulty.entries) for (seed in 0L until 6L) {
            val initial = engine.newGame(MatchOptions(seed, 1, size, difficulty))
            for (first in initial.turnOrder) {
                val order = listOf(first) + initial.turnOrder.filter { it != first }
                val state = initial.copy(actor = first, turnOrder = order)
                val final = runMatch(state, initial.turnOrder.associateWith { difficulty })
                val winner = final.winner
                if (final.turn == engine.balance.maxTurns && final.turnOrder.count(final::alive) > 1) pairedLimit++
                when (winner) {
                    null -> pairedDraws++
                    first -> pairedFirstWins++
                    else -> pairedSecondWins++
                }
            }
        }

        // Compare each player difficulty across the same map and opponent seeds.
        for (size in MapSize.entries) for (opponents in 1..3) for (difficulty in Difficulty.entries) {
            for (variant in 0 until 8) {
                val state = engine.newGame(MatchOptions(100L + variant, opponents, size, difficulty))
                val levels = state.turnOrder.mapIndexed { index, owner ->
                    owner to if (owner == Owner.PLAYER) difficulty else Difficulty.entries[(variant + index - 1) % 3]
                }.toMap()
                val result = runMatch(state, levels)
                standing.getValue(difficulty).add(checkNotNull(result.outcome))
                if (result.winner == Owner.PLAYER) fieldWinsBySize.record(size)
            }
        }

        val matches = winnerCounts.values.sum()
        assertEquals(324, matches)
        assertEquals(108, pairedDraws + pairedFirstWins + pairedSecondWins)
        assertTrue("Powers used: $powers", Power.entries.all { powers.getOrDefault(it, 0) > 0 })
        assertTrue("Strategies used: $strategies", strategies.keys.containsAll(listOf(
            Strategy.DEFENSE, Strategy.SUPPLY_CUT, Strategy.SIEGE, Strategy.UPGRADE
        )))
        println("SIM matches=$matches actions=$actions averageRounds=${number(rounds.toDouble() / matches)} " +
            "averageActions=${number(actions.toDouble() / matches)} seconds=${number((System.nanoTime() - started) / 1e9)}")
        println("SIM winners=${winnerCounts.entries.sortedBy { it.key?.ordinal ?: -1 }.joinToString { "${it.key ?: "DRAW"}=${it.value}" }}")
        println("SIM paired first=$pairedFirstWins second=$pairedSecondWins draws=$pairedDraws roundLimit=$pairedLimit")
        println("SIM difficulty=${standing.entries.joinToString { (level, outcomes) ->
            "$level:${outcomes.count { it == Outcome.WIN }}/${outcomes.size} wins,${outcomes.count { it == Outcome.DRAW }} draws"
        }}")
        println("SIM fieldWinsBySize=$fieldWinsBySize")
        println("SIM powers=${Power.entries.joinToString { "$it=${powers.getOrDefault(it, 0)}" }}")
        println("SIM strategies=${Strategy.entries.joinToString { "$it=${strategies.getOrDefault(it, 0)}" }}")
        println("SIM roundLimit=$overallLimit upgrades=$upgrades")
        println("SIM economy turnSamples=$sampleCount meanEnergy=${number(totalEnergy.toDouble() / sampleCount)} " +
            "cap=$fullEnergy empty=$zeroEnergy withIsolation=$isolatedTurns")
    }

    private fun runMatch(initial: GameState, levels: Map<Owner, Difficulty>): GameState {
        val randomByOwner = initial.turnOrder.associateWith {
            Random(checkNotNull(initial.options).seed xor ((it.ordinal + 1) * 918_271L))
        }
        var state = initial
        var accepted = 0
        var previousSeat: Pair<Int, Owner>? = null
        while (state.outcome == null && accepted < engine.balance.maxTurns * initial.turnOrder.size * 3) {
            val actor = state.actor
            assertTrue("Eliminated faction took a turn", state.alive(actor))
            val currentSeat = state.turn to actor
            if (currentSeat != previousSeat) {
                previousSeat = currentSeat
                val energy = state.energyOf(actor)
                sampleCount++
                totalEnergy += energy
                if (energy == 0) zeroEnergy++
                if (energy == engine.balance.maxEnergy) fullEnergy++
                if (state.supplied(actor).size < state.territory(actor)) isolatedTurns++
            }
            val decision = ai.decide(state, levels.getValue(actor), randomByOwner.getValue(actor))
            val result = engine.play(state, actor, decision.action)
            assertNull("Seed ${initial.options?.seed}, round ${state.turn}, actor $actor, move ${decision.action}", result.error)
            assertTrue(result.state.energy.values.all { it in 0..engine.balance.maxEnergy })
            result.eliminated?.let { assertEquals(0, result.state.territory(it)) }
            result.power?.let { powers.record(it.power) }
            if (result.upgrade != null) upgrades++
            strategies.record(decision.strategy)
            state = result.state
            accepted++
        }
        assertNotNull("Match failed to finish for ${initial.options}", state.outcome)
        assertTrue(state.turn <= engine.balance.maxTurns)
        assertEquals(state.outcome == Outcome.DRAW, state.winner == null)
        state.winner?.let { assertTrue(state.alive(it)) }
        winnerCounts.record(state.winner)
        if (state.turn == engine.balance.maxTurns && state.turnOrder.count(state::alive) > 1) overallLimit++
        rounds += state.turn
        actions += accepted
        return state
    }

    private fun <K> MutableMap<K, Int>.record(key: K) {
        this[key] = getOrDefault(key, 0) + 1
    }

    private fun number(amount: Double): String = String.format(Locale.US, "%.2f", amount)
}
