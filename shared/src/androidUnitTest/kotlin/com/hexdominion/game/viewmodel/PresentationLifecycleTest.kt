package com.hexdominion.game.viewmodel

import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.model.*
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PresentationLifecycleTest {
    @Test fun pauseWaitsAndResumeAdmitsTheSamePendingDecision() = runBlocking {
        val state = MutableStateFlow(inGame().copy(paused = true))
        val candidate = async(start = CoroutineStart.UNDISPATCHED) { state.awaitActiveTurn(8) }
        assertFalse(candidate.isCompleted)
        assertFalse(state.value.acceptsInput(8))
        state.value = state.value.copy(paused = false)
        assertTrue(candidate.await())
    }

    @Test fun leavingTheScreenRejectsAResultEvenAfterTheOpponentHasCalculatedIt() = runBlocking {
        val state = MutableStateFlow(inGame().copy(paused = true))
        val candidate = async(start = CoroutineStart.UNDISPATCHED) { state.awaitActiveTurn(8) }
        state.value = GameUiState(screen = Screen.MENU)
        assertFalse(candidate.await())
        state.value = inGame().copy(revision = 9)
        assertFalse(state.awaitActiveTurn(8))
    }

    @Test fun cancellationWhilePausedDropsTheAnimationCompletion() = runBlocking {
        val state = MutableStateFlow(inGame().copy(paused = true))
        var delivered = false
        val candidate = async(start = CoroutineStart.UNDISPATCHED) { delivered = state.awaitActiveTurn(8) }
        candidate.cancelAndJoin()
        state.value = state.value.copy(paused = false)
        assertFalse(delivered)
        assertTrue(candidate.isCancelled)
    }

    @Test fun resultRejectsNewCommandsAndReplayRestoresSeededLargeBoard() {
        val engine = GameEngine()
        val options = MatchOptions(42, 3, MapSize.LARGE, Difficulty.HARD)
        val game = engine.newGame(options)
        val ended = GameUiState(Screen.RESULT, game.copy(outcome = Outcome.WIN), revision = 8)
        assertFalse(ended.acceptsInput(8))
        assertFalse(ended.ownsTurn(8))
        val replayGame = engine.newGame(checkNotNull(ended.game?.options))
        val replay = GameUiState(Screen.GAME, replayGame, revision = 9)
        assertEquals(91, replayGame.cells.size)
        assertEquals(game.cells, replayGame.cells)
        assertEquals(game.energy, replayGame.energy)
        assertFalse(replay.acceptsInput(8))
        assertTrue(replay.acceptsInput(9))
    }

    private fun inGame() = GameUiState(Screen.GAME, GameEngine().newGame(42), busy = true, revision = 8)
}
