package com.hexdominion.game

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.hexdominion.game.audio.FeedbackCue
import com.hexdominion.game.audio.FeedbackOutput
import com.hexdominion.game.core.model.Difficulty
import com.hexdominion.game.core.model.MapSize
import com.hexdominion.game.core.model.MatchOptions
import com.hexdominion.game.data.preferences.BlobStore
import com.hexdominion.game.data.preferences.GamePlatform
import com.hexdominion.game.data.preferences.KeyValueStore
import com.hexdominion.game.data.preferences.Preferences
import com.hexdominion.game.ui.screens.HexDominion
import com.hexdominion.game.viewmodel.GameViewModel
import com.hexdominion.game.viewmodel.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Test
import java.io.File

/**
 * Renders each screen at phone size into shared/build/screens so designs can be checked on a PC.
 * Run: ./gradlew :shared:desktopTest
 */
class ScreenPreviews {
    private val out = File("build/screens").apply { mkdirs() }

    @Test fun renderScreens() {
        val model = runOnMain { GameViewModel(MemoryPlatform()) }
        runOnMain { model.finishTutorial(Screen.MENU) }
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        }
        // 1080×2400 at density 3: a 360×800 dp phone.
        val scene = runOnMain {
            ImageComposeScene(1080, 2400, Density(3f)) {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) { HexDominion(model, Silent) }
            }
        }
        var clock = 0L
        fun shot(name: String, settleMillis: Long = 1500) {
            Thread.sleep(150)
            val image = runOnMain {
                repeat(30) { clock += settleMillis * 1_000_000 / 30; scene.render(clock) }
                scene.render(clock)
            }
            File(out, "$name.png").writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
        val screens = System.getProperty("hex.screens")?.split(',')?.toSet()
        fun wanted(name: String) = screens == null || name in screens

        if (wanted("menu")) shot("menu")
        if (wanted("modes")) { runOnMain { model.show(Screen.MODES) }; shot("modes") }
        if (wanted("campaign")) { runOnMain { model.show(Screen.CAMPAIGN) }; shot("campaign") }
        if (wanted("level")) { runOnMain { model.selectLevel(1) }; shot("level") }
        if (wanted("quick")) { runOnMain { model.show(Screen.QUICK_MATCH) }; shot("quick") }
        if (wanted("settings")) { runOnMain { model.show(Screen.SETTINGS) }; shot("settings") }
        if (wanted("guide")) { runOnMain { model.show(Screen.GUIDE) }; shot("guide") }
        if (wanted("tutorial")) { runOnMain { model.show(Screen.TUTORIAL) }; shot("tutorial", 2500) }
        if (wanted("game")) { runOnMain { model.show(Screen.CAMPAIGN); model.selectLevel(1); model.startLevel(1) }; shot("game", 2500) }
        if (wanted("match")) {
            runOnMain { model.show(Screen.QUICK_MATCH); model.start(options = MatchOptions(7L, 2, MapSize.MEDIUM, Difficulty.NORMAL)) }
            shot("match", 2500)
            if (wanted("pause")) { runOnMain { model.pause() }; shot("pause") }
        }
        runOnMain { scene.close() }
    }

    private fun <T> runOnMain(block: () -> T): T = runBlocking { withContext(Dispatchers.Main) { block() } }

    private object Silent : FeedbackOutput {
        override fun configure(value: Preferences) {}
        override fun setForeground(value: Boolean) {}
        override fun play(cue: FeedbackCue) {}
    }
}

private class MemoryPlatform : GamePlatform {
    private val stores = mutableMapOf<String, MemoryStore>()
    override fun store(name: String): KeyValueStore = stores.getOrPut(name, ::MemoryStore)
    override val blobs = object : BlobStore {
        val files = mutableMapOf<String, ByteArray>()
        override fun exists(name: String) = name in files
        override fun read(name: String) = files[name]
        override fun write(name: String, bytes: ByteArray): Boolean { files[name] = bytes; return true }
        override fun delete(name: String) { files.remove(name) }
    }
}

private class MemoryStore : KeyValueStore {
    private val values = mutableMapOf<String, Any>()
    override fun keys() = values.keys.toSet()
    override fun getString(key: String) = values[key] as? String
    override fun getLong(key: String) = values[key] as? Long
    override fun getBoolean(key: String, default: Boolean) = values[key] as? Boolean ?: default
    override fun getFloat(key: String, default: Float) = values[key] as? Float ?: default
    override fun edit(block: KeyValueStore.Editor.() -> Unit) {
        object : KeyValueStore.Editor {
            override fun putString(key: String, value: String) { values[key] = value }
            override fun putLong(key: String, value: Long) { values[key] = value }
            override fun putBoolean(key: String, value: Boolean) { values[key] = value }
            override fun putFloat(key: String, value: Float) { values[key] = value }
        }.block()
    }
}
