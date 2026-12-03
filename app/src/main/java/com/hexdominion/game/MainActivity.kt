package com.hexdominion.game

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hexdominion.game.data.preferences.AndroidPlatform
import com.hexdominion.game.audio.GameAudio
import com.hexdominion.game.ui.screens.HexDominion
import com.hexdominion.game.viewmodel.GameViewModel

class MainActivity : ComponentActivity() {
    private lateinit var feedback: GameAudio
    private lateinit var model: GameViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        val factory = viewModelFactory { initializer { GameViewModel(AndroidPlatform(applicationContext)) } }
        model = ViewModelProvider(this, factory)[GameViewModel::class.java]
        feedback = GameAudio(this)
        setContent { HexDominion(model, feedback) }
    }

    override fun onResume() {
        super.onResume()
        feedback.setForeground(true)
    }

    override fun onPause() {
        feedback.setForeground(false)
        model.pause()
        super.onPause()
    }

    override fun onDestroy() {
        feedback.close()
        super.onDestroy()
    }
}
