package com.hexdominion.game.ui.screens

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hexdominion.game.audio.FeedbackOutput
import com.hexdominion.game.core.campaign.World
import com.hexdominion.game.ui.theme.DominionTheme
import com.hexdominion.game.ui.components.dominionBackdrop
import com.hexdominion.game.viewmodel.GameViewModel
import com.hexdominion.game.viewmodel.Screen

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun HexDominion(model: GameViewModel, audio: FeedbackOutput) {
    val ui by model.state.collectAsStateWithLifecycle()
    val progress by model.campaignProgress.collectAsStateWithLifecycle()
    val replay by model.replayInfo.collectAsStateWithLifecycle()
    LaunchedEffect(ui.preferences) { audio.configure(ui.preferences) }
    LaunchedEffect(model, audio) { model.feedback.collect(audio::play) }
    BackHandler(ui.screen != Screen.MENU) { model.back() }
    DominionTheme {
        Box(Modifier.fillMaxSize().dominionBackdrop().safeDrawingPadding()) {
            val duration = if (ui.preferences.reducedMotion) 0 else 175
            AnimatedContent(ui.screen, modifier = Modifier.fillMaxSize(),
                transitionSpec = { fadeIn(tween(duration)) togetherWith fadeOut(tween(duration)) },
                label = "screen") { screen ->
                when (screen) {
                    Screen.MENU -> MenuScreen(ui.preferences.reducedMotion, model::show)
                    Screen.MODES -> ModesScreen(model, replay, ui.busy, ui.replayMessage)
                    Screen.REPLAY_DETAIL -> ui.replayDetail?.let { ReplayDetailScreen(it, model, replay, ui.busy, ui.replayMessage) }
                    Screen.CAMPAIGN -> CampaignScreen(model.levels, progress,
                        ui.campaignWorld ?: model.levels[progress.currentLevel]?.world ?: World.FIRST,
                        ui.preferences.reducedMotion, model::selectWorld, model::selectLevel) { model.show(Screen.MODES) }
                    Screen.LEVEL_DETAIL -> ui.levelDetail?.let { level ->
                        LevelDetailScreen(level, progress, { model.startLevel(level.id) }) { model.show(Screen.CAMPAIGN) }
                    }
                    Screen.QUICK_MATCH -> QuickMatchScreen({ model.start(options = it) }) { model.show(Screen.MODES) }
                    Screen.GAME -> ui.game?.let { GameScreen(ui, it, model) }
                    Screen.TUTORIAL -> TutorialScreen(ui.preferences.reducedMotion, model::finishTutorial)
                    Screen.GUIDE -> GuideScreen { model.show(Screen.MENU) }
                    Screen.SETTINGS -> SettingsScreen(ui.preferences, model::changePreferences) { model.show(Screen.MENU) }
                    Screen.RESULT -> ui.game?.let {
                        val run = it.campaign
                        val replayRun = ui.replay
                        if (replayRun != null) {
                            ReplayResult(replayRun, it, replay, ui.replayRecord, ui.preferences.reducedMotion,
                                ui.busy, ui.replayMessage, model)
                        } else if (run == null) {
                            ResultScreen(it, ui.elapsedSeconds, ui.preferences.reducedMotion,
                                { model.start(replay = true) }, { model.show(Screen.MENU) })
                        } else CampaignResult(it, progress, ui.campaignRecord, ui.preferences.reducedMotion,
                            model::startLevel, { model.startLevel(run.definition.id) }, { model.show(Screen.CAMPAIGN) })
                    }
                }
            }
        }
    }
}
