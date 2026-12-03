@file:OptIn(ExperimentalForeignApi::class)

package com.hexdominion.game.audio

import com.hexdominion.game.data.preferences.Preferences
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryAmbient
import platform.Foundation.NSBundle
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import kotlin.random.Random
import kotlin.time.TimeSource

/**
 * iOS sounds and haptics. Everything runs on the main thread, which AVAudioPlayer and
 * UIFeedbackGenerator both expect. The ambient session respects the silent switch.
 */
class IosAudio : FeedbackOutput {
    private val scope = MainScope()
    private var preferences = Preferences(sound = false)
    private var foreground = true
    private val voices = mutableMapOf<FeedbackCue, List<AVAudioPlayer>>()
    private val nextVoice = mutableMapOf<FeedbackCue, Int>()
    private var music: AVAudioPlayer? = null
    private val haptics = UIImpactFeedbackGenerator(style = UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium)
    private val drift = Random.Default
    private val clock = TimeSource.Monotonic
    private var lastWave = clock.markNow()
    private var waveStep = -1
    private var restore: Job? = null
    private var ducked = false

    init {
        AVAudioSession.sharedInstance().setCategory(AVAudioSessionCategoryAmbient, error = null)
    }

    private fun load(name: String): AVAudioPlayer? {
        val url = NSBundle.mainBundle.URLForResource(name, withExtension = "wav") ?: return null
        return AVAudioPlayer(contentsOfURL = url, error = null).apply {
            enableRate = true
            prepareToPlay()
        }
    }

    /** Three voices per cue let quick repeats (siege notes, captures) overlap instead of cutting off. */
    private fun voice(cue: FeedbackCue): AVAudioPlayer? {
        val pool = voices.getOrPut(cue) { List(3) { load(cue.sound) }.filterNotNull() }
        if (pool.isEmpty()) return null
        val index = (nextVoice[cue] ?: 0) % pool.size
        nextVoice[cue] = index + 1
        return pool[index]
    }

    override fun configure(value: Preferences) {
        preferences = value
        updateMusic()
    }

    override fun setForeground(value: Boolean) {
        foreground = value
        updateMusic()
    }

    override fun play(cue: FeedbackCue) {
        if (!foreground) return
        var gain = preferences.effectGain
        var rate = 1f
        if (cue.varied) {
            rate = 1f + (drift.nextFloat() * 2f - 1f) * 0.05f
            gain *= 0.9f + drift.nextFloat() * 0.1f
        }
        if (cue == FeedbackCue.WAVE) {
            waveStep = if (lastWave.elapsedNow().inWholeMilliseconds < WAVE_CHAIN_MILLIS) waveStep + 1 else 0
            lastWave = clock.markNow()
            rate = waveRate(waveStep)
        }
        if (cue.ducksMusic) duck()
        if (gain > 0f) voice(cue)?.let { player ->
            player.stop()
            player.currentTime = 0.0
            player.volume = gain
            player.rate = rate
            player.play()
        }
        cue.pulse(preferences)?.let(::vibrate)
    }

    private fun vibrate(pulse: Pulse) {
        haptics.prepare()
        scope.launch {
            // Pulse timings alternate off/on like Android waveforms; each "on" becomes one tap.
            for (index in pulse.timings.indices) {
                val strength = pulse.amplitudes[index]
                if (strength > 0) haptics.impactOccurredWithIntensity(strength / 255.0)
                delay(pulse.timings[index])
            }
        }
    }

    private fun duck() {
        ducked = true
        updateMusic()
        restore?.cancel()
        restore = scope.launch {
            delay(DUCK_MILLIS)
            ducked = false
            updateMusic()
        }
    }

    private fun updateMusic() {
        val gain = preferences.musicGain
        if (!foreground || gain == 0f) {
            music?.pause()
            return
        }
        val player = music ?: load("ambient")?.also {
            it.numberOfLoops = -1
            music = it
        } ?: return
        player.volume = if (ducked) gain * 0.3f else gain
        if (!player.playing) player.play()
    }
}
