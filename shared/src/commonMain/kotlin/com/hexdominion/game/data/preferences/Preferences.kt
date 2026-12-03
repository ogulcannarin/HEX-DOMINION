package com.hexdominion.game.data.preferences

data class Preferences(
    val sound: Boolean = true,
    val haptics: Boolean = true,
    val reducedMotion: Boolean = false,
    val effectsVolume: Float = 0.65f,
    val musicVolume: Float = 0.24f,
    val tutorialSeen: Boolean = false
) {
    val effectGain: Float get() = if (sound) effectsVolume.coerceIn(0f, 1f) else 0f
    val musicGain: Float get() = if (sound) musicVolume.coerceIn(0f, 1f) else 0f
}

class PreferenceStore(private val storage: KeyValueStore) {
    fun read() = Preferences(
        sound = storage.getBoolean("sound", true),
        haptics = storage.getBoolean("haptics", true),
        reducedMotion = storage.getBoolean("reducedMotion", false),
        effectsVolume = storage.getFloat("effectsVolume", 0.65f),
        musicVolume = storage.getFloat("musicVolume", 0.24f),
        tutorialSeen = storage.getBoolean("tutorialSeen", false)
    )

    fun save(preferences: Preferences) = storage.edit {
        putBoolean("sound", preferences.sound)
        putBoolean("haptics", preferences.haptics)
        putBoolean("reducedMotion", preferences.reducedMotion)
        putFloat("effectsVolume", preferences.effectsVolume)
        putFloat("musicVolume", preferences.musicVolume)
        putBoolean("tutorialSeen", preferences.tutorialSeen)
    }
}
