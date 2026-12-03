package com.hexdominion.game.ui.animation

import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.model.*
import org.junit.Assert.*
import org.junit.Test

class MotionPolicyTest {
    @Test fun normalCaptureHasShortFeedbackAndReducedMotionStillHasACue() {
        val engine = GameEngine()
        val state = engine.newGame(12)
        val move = engine.play(state, state.actor, GameAction.Capture(engine.candidates(state).keys.first()))
        val cue = MoveAnimation(1, move.captures, move.bonusEnergy, spentEnergy = move.spentEnergy)
        assertTrue(cue.duration in 250..400)
        assertTrue(cue.visualDuration(true) in 1 until cue.duration)
        assertEquals(move.captures[0].before.captureCost, cue.spentEnergy)
    }

    @Test fun largeSiegeSpreadsInOrderAndFitsItsAnimationAndParticleBudget() {
        val source = GameEngine().newGame(MatchOptions(7, 3, MapSize.LARGE))
        val captures = source.cells.values.filter { it.owner == Owner.NEUTRAL }.take(36)
            .mapIndexed { index, cell -> CaptureEvent(cell, Owner.PLAYER, index / 2) }
        val large = MoveAnimation(1, captures, 0)
        val small = MoveAnimation(2, captures.take(4), 0)
        assertTrue(large.duration in 500..1000)
        assertTrue(small.duration in 500 until large.duration)
        assertTrue(large.waveStart(5) > large.waveStart(2))
        assertTrue(large.waveStart(captures.last().wave) + Motion.color < large.duration)
        assertEquals(24, Motion.particles)
    }
}
