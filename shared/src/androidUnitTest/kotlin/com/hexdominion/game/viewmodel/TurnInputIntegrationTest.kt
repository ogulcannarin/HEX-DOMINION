package com.hexdominion.game.viewmodel

import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.model.GameAction
import com.hexdominion.game.core.model.MatchOptions
import com.hexdominion.game.core.model.Power
import com.hexdominion.game.ui.animation.MoveAnimation
import org.junit.Assert.*
import org.junit.Test

class TurnInputIntegrationTest {
    @Test fun blitzKeepsTheSameActorWithoutReopeningStaleInput() {
        val engine = GameEngine()
        val original = engine.newGame(MatchOptions(5))
        val activated = engine.play(original, original.actor, GameAction.Activate(Power.BLITZ))
        val ready = GameUiState(Screen.GAME, activated.state, revision = 12)
        assertTrue(ready.acceptsInput(12))

        val first = engine.candidates(activated.state).keys.first()
        val moved = engine.play(activated.state, original.actor, GameAction.Capture(first))
        val cue = MoveAnimation(1, moved.captures, moved.bonusEnergy)
        val animating = ready.copy(game = moved.state, busy = true, animation = cue, revision = 13)
        assertEquals(original.actor, moved.state.actor)
        assertTrue(cue.duration > 0)
        assertFalse(animating.acceptsInput(12))
        assertFalse(animating.acceptsInput(13))
        val animationFinished = animating.copy(busy = false)
        assertFalse(animationFinished.acceptsInput(12))
        assertTrue(animationFinished.acceptsInput(13))
        assertFalse(animationFinished.copy(paused = true).acceptsInput(13))
    }
}
