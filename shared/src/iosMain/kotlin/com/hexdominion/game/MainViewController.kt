package com.hexdominion.game

import androidx.compose.ui.window.ComposeUIViewController
import com.hexdominion.game.audio.IosAudio
import com.hexdominion.game.data.preferences.IosPlatform
import com.hexdominion.game.ui.screens.HexDominion
import com.hexdominion.game.viewmodel.GameViewModel
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.UIKit.UIViewController

/** The iOS entry point, called from Swift as MainViewControllerKt.MainViewController(). */
fun MainViewController(): UIViewController {
    val model = GameViewModel(IosPlatform())
    val audio = IosAudio()
    val center = NSNotificationCenter.defaultCenter
    // Mirror Android's onPause/onResume: silence the game and pause the match when the app leaves.
    center.addObserverForName(UIApplicationWillResignActiveNotification, null, NSOperationQueue.mainQueue) { _ ->
        audio.setForeground(false)
        model.pause()
    }
    center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) { _ ->
        audio.setForeground(true)
    }
    return ComposeUIViewController { HexDominion(model, audio) }
}
