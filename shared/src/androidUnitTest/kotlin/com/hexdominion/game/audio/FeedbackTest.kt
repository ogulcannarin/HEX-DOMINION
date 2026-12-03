package com.hexdominion.game.audio

import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.model.*
import com.hexdominion.game.data.preferences.Preferences
import org.junit.Assert.*
import org.junit.Test

class FeedbackTest {
    @Test fun masterMuteAndIndependentLevelsHaveSeparateGains() {
        val values = Preferences(effectsVolume = 0.75f, musicVolume = 0.22f)
        assertEquals(0.75f, values.effectGain, 0f)
        assertEquals(0.22f, values.musicGain, 0f)
        assertEquals(0.22f, values.copy(effectsVolume = 0f).musicGain, 0f)
        assertEquals(0.75f, values.copy(musicVolume = 0f).effectGain, 0f)
        val muted = values.copy(sound = false)
        assertEquals(0f, muted.effectGain, 0f)
        assertEquals(0f, muted.musicGain, 0f)
    }

    @Test fun hapticDisableSuppressesEveryPatternAndCapitalIsStrongerThanSelection() {
        val values = Preferences()
        assertTrue(FeedbackCue.entries.all { it.pulse(values.copy(haptics = false)) == null })
        val select = checkNotNull(FeedbackCue.SELECT.pulse(values))
        val capital = checkNotNull(FeedbackCue.CAPITAL.pulse(values))
        val siege = checkNotNull(FeedbackCue.SIEGE.pulse(values))
        assertTrue(capital.amplitudes.max() > select.amplitudes.max())
        assertEquals(3, siege.amplitudes.count { it > 0 })
        assertEquals(siege.timings.size, siege.amplitudes.size)
    }

    @Test fun powersEachHaveTheirOwnCue() {
        val game = GameEngine().newGame(MatchOptions(42))
        val sounds = Power.entries.map { FeedbackCue.move(MoveResult(game, power = PowerEvent(it, game.actor, null))) }
        assertEquals(Power.entries.size, sounds.toSet().size)
        assertFalse(sounds.contains(null))
    }

    @Test fun siegeRunClimbsWithinSoundPoolLimits() {
        val rates = (0..9).map(::waveRate)
        assertEquals(1f, rates.first(), 0f)
        assertTrue(rates.zipWithNext().all { (a, b) -> b >= a })
        assertTrue(rates.all { it in 0.5f..2f })
        assertEquals(2f, rates.last(), 0.001f)
    }

    @Test fun everyPowerAndEndingHasAHapticPattern() {
        val values = Preferences()
        val expected = Power.entries.map { FeedbackCue.valueOf(it.name) } +
            listOf(FeedbackCue.VICTORY, FeedbackCue.DEFEAT, FeedbackCue.ALARM, FeedbackCue.THREAT)
        for (cue in expected) {
            val pulse = checkNotNull(cue.pulse(values)) { "$cue" }
            assertEquals(pulse.timings.size, pulse.amplitudes.size)
        }
        // Rare, large moments must not be blurred by random drift.
        assertFalse(FeedbackCue.CAPITAL.varied || FeedbackCue.VICTORY.varied || FeedbackCue.WAVE.varied)
        assertTrue(FeedbackCue.CAPITAL.ducksMusic && !FeedbackCue.SELECT.ducksMusic)
    }
}
