package com.hexdominion.game.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import com.hexdominion.game.R
import com.hexdominion.game.data.preferences.Preferences

/** Owns Android media and vibration resources on a single worker. */
class GameAudio(context: Context) : FeedbackOutput, AutoCloseable {
    private val app = context.applicationContext
    private val thread = HandlerThread("DominionFeedback").apply { start() }
    private val worker = Handler(thread.looper)
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    private var preferences = Preferences(sound = false)
    private var foreground = false
    private var pool: SoundPool? = null
    private var music: MediaPlayer? = null
    private val samples = mutableMapOf<FeedbackCue, Int>()
    private val loaded = mutableSetOf<Int>()
    private val streams = ArrayDeque<Int>()
    private val drift = kotlin.random.Random(System.nanoTime())
    private var waveStep = 0
    private var lastWave = 0L
    private var duckedUntil = 0L
    private val restoreMusic = Runnable { updateMusic() }

    @Suppress("DEPRECATION")
    private val vibrator by lazy {
        if (Build.VERSION.SDK_INT >= 31) app.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else app.getSystemService(Vibrator::class.java)
    }

    init {
        worker.post {
            runCatching {
                val sounds = SoundPool.Builder().setMaxStreams(5).setAudioAttributes(attributes).build()
                pool = sounds
                sounds.setOnLoadCompleteListener { _, sampleId, status ->
                    if (status == 0) loaded.add(sampleId)
                }
                for (cue in FeedbackCue.entries) samples[cue] = sounds.load(app, rawResource(cue), 1)
            }
        }
    }

    override fun configure(value: Preferences) {
        worker.post {
            val wasHaptic = preferences.haptics
            preferences = value
            if (value.effectGain == 0f) stopEffects()
            if (wasHaptic && !value.haptics) vibrator?.cancel()
            updateMusic()
        }
    }

    override fun setForeground(value: Boolean) {
        worker.post {
            foreground = value
            if (!value) {
                stopEffects()
                vibrator?.cancel()
            }
            updateMusic()
        }
    }

    override fun play(cue: FeedbackCue) {
        worker.post {
            if (!foreground) return@post
            val now = android.os.SystemClock.uptimeMillis()
            var gain = preferences.effectGain
            var rate = 1f
            if (cue.varied) {
                rate = 1f + (drift.nextFloat() * 2f - 1f) * 0.05f
                gain *= 0.9f + drift.nextFloat() * 0.1f
            }
            if (cue == FeedbackCue.WAVE) {
                // Notes close together form one run up a pentatonic scale.
                waveStep = if (now - lastWave < WAVE_CHAIN_MILLIS) waveStep + 1 else 0
                lastWave = now
                rate = waveRate(waveStep)
            }
            if (cue.ducksMusic) duck(now)
            val sample = samples[cue]
            if (gain > 0f && sample != null && sample in loaded) {
                val stream = pool?.play(sample, gain, gain, 1, 0, rate) ?: 0
                if (stream != 0) {
                    if (streams.size >= 10) pool?.stop(streams.removeFirst())
                    streams.addLast(stream)
                }
            }
            val pulse = cue.pulse(preferences) ?: return@post
            val motor = vibrator?.takeIf { it.hasVibrator() } ?: return@post
            if (Settings.System.getInt(app.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) return@post
            runCatching {
                val effect = if (motor.hasAmplitudeControl()) {
                    VibrationEffect.createWaveform(pulse.timings, pulse.amplitudes, -1)
                } else VibrationEffect.createWaveform(pulse.timings, -1)
                @Suppress("DEPRECATION")
                motor.vibrate(effect, attributes)
            }
        }
    }

    private fun duck(now: Long) {
        val player = music ?: return
        duckedUntil = now + DUCK_MILLIS
        runCatching { player.setVolume(preferences.musicGain * 0.3f, preferences.musicGain * 0.3f) }
        worker.removeCallbacks(restoreMusic)
        worker.postAtTime(restoreMusic, duckedUntil)
    }

    private fun stopEffects() {
        while (streams.isNotEmpty()) pool?.stop(streams.removeFirst())
    }

    private fun updateMusic() {
        val gain = preferences.musicGain
        runCatching {
            if (!foreground || gain == 0f) {
                music?.takeIf { it.isPlaying }?.pause()
            } else {
                val player = music ?: MediaPlayer.create(app, R.raw.ambient,
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(), 0)
                    ?.apply { isLooping = true; music = this } ?: return
                val level = if (android.os.SystemClock.uptimeMillis() < duckedUntil) gain * 0.3f else gain
                player.setVolume(level, level)
                if (!player.isPlaying) player.start()
            }
        }
    }

    override fun close() {
        worker.post {
            stopEffects()
            pool?.release()
            music?.release()
            vibrator?.cancel()
            thread.quitSafely()
        }
    }
}

/** The cue's sound in res/raw; listed explicitly so resource shrinking keeps every file. */
private fun rawResource(cue: FeedbackCue): Int = when (cue) {
    FeedbackCue.MENU -> R.raw.menu
    FeedbackCue.SELECT -> R.raw.select
    FeedbackCue.INVALID -> R.raw.invalid
    FeedbackCue.CAPTURE -> R.raw.capture
    FeedbackCue.RIVAL -> R.raw.rival
    FeedbackCue.CASTLE -> R.raw.castle
    FeedbackCue.SIEGE -> R.raw.siege
    FeedbackCue.BLITZ -> R.raw.blitz
    FeedbackCue.SHIELD -> R.raw.shield
    FeedbackCue.SABOTAGE -> R.raw.sabotage
    FeedbackCue.OVERCHARGE -> R.raw.overcharge
    FeedbackCue.UPGRADE -> R.raw.upgrade
    FeedbackCue.CAPITAL -> R.raw.capital
    FeedbackCue.VICTORY -> R.raw.victory
    FeedbackCue.DEFEAT -> R.raw.defeat
    FeedbackCue.WAVE -> R.raw.wave
    FeedbackCue.TURN -> R.raw.turn
    FeedbackCue.THREAT -> R.raw.threat
    FeedbackCue.ALARM -> R.raw.alarm
}
