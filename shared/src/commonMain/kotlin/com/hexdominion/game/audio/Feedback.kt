package com.hexdominion.game.audio

import com.hexdominion.game.core.model.*
import com.hexdominion.game.data.preferences.Preferences
import kotlin.math.pow

/** Plays sounds and haptics for the game; one implementation per platform. */
interface FeedbackOutput {
    fun configure(value: Preferences)
    fun setForeground(value: Boolean)
    fun play(cue: FeedbackCue)
}

enum class FeedbackCue {
    MENU, SELECT, INVALID, CAPTURE,
    RIVAL, CASTLE, SIEGE, BLITZ,
    SHIELD, SABOTAGE, OVERCHARGE,
    UPGRADE, CAPITAL, VICTORY, DEFEAT,
    /** One rising note per siege wave, timed by the board animation. */
    WAVE,
    /** Control returns to the player. */
    TURN,
    /** Control returns while a rival can take the player's capital. */
    THREAT,
    /** A survival wave lands. */
    ALARM;

    /** File name of the cue's sound, without extension. */
    val sound: String get() = name.lowercase()

    /** Small cues heard dozens of times a match get slight pitch and level drift. */
    val varied: Boolean get() = this in setOf(SELECT, CAPTURE, RIVAL, CASTLE, UPGRADE, INVALID, TURN)

    /** Big moments pull the music down so they can land. */
    val ducksMusic: Boolean get() = this in setOf(SIEGE, CAPITAL, VICTORY, DEFEAT, ALARM)

    companion object {
        fun move(result: MoveResult): FeedbackCue? {
            return when {
                result.captures.any { it.before.terrain == Terrain.CAPITAL } ->
                    if (result.captures.first().owner == Owner.PLAYER) CAPITAL else RIVAL
                result.captures.firstOrNull()?.owner?.let { it != Owner.PLAYER } == true -> RIVAL
                result.captures.any { it.wave > 0 } -> SIEGE
                result.captures.any { it.before.terrain == Terrain.CASTLE } -> CASTLE
                result.captures.isNotEmpty() -> CAPTURE
                result.power != null -> when (result.power.power) {
                    Power.BLITZ -> BLITZ
                    Power.SHIELD -> SHIELD
                    Power.SABOTAGE -> SABOTAGE
                    Power.OVERCHARGE -> OVERCHARGE
                }
                result.upgrade != null -> UPGRADE
                else -> null
            }
        }
    }
}

data class Pulse(val timings: LongArray, val amplitudes: IntArray)

fun FeedbackCue.pulse(preferences: Preferences): Pulse? {
    if (!preferences.haptics) return null
    return when (this) {
        FeedbackCue.SELECT -> Pulse(longArrayOf(0, 9), intArrayOf(0, 28))
        FeedbackCue.INVALID -> Pulse(longArrayOf(0, 19), intArrayOf(0, 72))
        FeedbackCue.CAPTURE -> Pulse(longArrayOf(0, 21), intArrayOf(0, 73))
        FeedbackCue.CASTLE -> Pulse(longArrayOf(0, 32), intArrayOf(0, 114))
        FeedbackCue.SIEGE -> Pulse(longArrayOf(0, 28, 42, 24, 38, 25), intArrayOf(0, 108, 0, 82, 0, 66))
        FeedbackCue.CAPITAL -> Pulse(longArrayOf(0, 50, 40, 27), intArrayOf(0, 157, 0, 92))
        FeedbackCue.BLITZ -> Pulse(longArrayOf(0, 12, 30, 12), intArrayOf(0, 120, 0, 120))
        FeedbackCue.SHIELD -> Pulse(longArrayOf(0, 60), intArrayOf(0, 60))
        FeedbackCue.SABOTAGE -> Pulse(longArrayOf(0, 14, 20, 14, 20, 14), intArrayOf(0, 90, 0, 70, 0, 50))
        FeedbackCue.OVERCHARGE -> Pulse(longArrayOf(0, 20, 25, 30), intArrayOf(0, 50, 0, 110))
        FeedbackCue.WAVE -> Pulse(longArrayOf(0, 10), intArrayOf(0, 45))
        FeedbackCue.THREAT -> Pulse(longArrayOf(0, 90, 120, 90), intArrayOf(0, 70, 0, 55))
        FeedbackCue.ALARM -> Pulse(longArrayOf(0, 120, 210, 140), intArrayOf(0, 140, 0, 140))
        FeedbackCue.VICTORY -> Pulse(longArrayOf(0, 40, 60, 40, 60, 90), intArrayOf(0, 90, 0, 120, 0, 170))
        FeedbackCue.DEFEAT -> Pulse(longArrayOf(0, 180), intArrayOf(0, 90))
        else -> null
    }
}

const val WAVE_CHAIN_MILLIS = 450L
const val DUCK_MILLIS = 1300L
private val pentatonic = intArrayOf(0, 2, 4, 7, 9, 12)

/** Playback rate for the [step]th note of a siege run; SoundPool allows at most 2x. */
fun waveRate(step: Int): Float =
    2.0.pow(pentatonic[step.coerceIn(0, pentatonic.lastIndex)] / 12.0).toFloat()
