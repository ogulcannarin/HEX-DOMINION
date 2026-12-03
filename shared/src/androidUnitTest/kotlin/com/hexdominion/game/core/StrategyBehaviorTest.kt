package com.hexdominion.game.core

import com.hexdominion.game.core.ai.EnemyAI
import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class StrategyBehaviorTest {
    @Test fun normalAndHardChooseDifferentlyOnTheSameLegalPositions() {
        val engine = GameEngine()
        val ai = EnemyAI(engine)
        var probes = 0
        var different = 0
        for (size in MapSize.entries) for (seed in 20L..23L) {
            var game = engine.newGame(MatchOptions(seed, 2, size))
            repeat(16) { step ->
                if (game.outcome != null) return@repeat
                val normal = ai.choose(game, Difficulty.NORMAL, Random(step))
                val hard = ai.choose(game, Difficulty.HARD, Random(step))
                assertNull(engine.play(game, game.actor, hard).error)
                val next = engine.play(game, game.actor, normal)
                assertNull(next.error)
                probes++
                if (normal != hard) different++
                game = next.state
            }
        }
        assertTrue(different > 0)
        println("BOT_DIFF positions=$probes different=$different")
    }
}
