package com.hexdominion.game.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hexdominion.game.core.ai.EnemyAI
import com.hexdominion.game.core.campaign.CampaignCatalog
import com.hexdominion.game.core.campaign.LevelDefinition
import com.hexdominion.game.core.campaign.World
import com.hexdominion.game.core.engine.Foresight
import com.hexdominion.game.core.engine.GameEngine
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.model.*
import com.hexdominion.game.core.replay.*
import com.hexdominion.game.audio.FeedbackCue
import com.hexdominion.game.data.preferences.GamePlatform
import com.hexdominion.game.data.preferences.PreferenceStore
import com.hexdominion.game.data.preferences.CampaignStore
import com.hexdominion.game.data.preferences.Preferences
import com.hexdominion.game.data.preferences.ReplayStore
import com.hexdominion.game.ui.animation.Motion
import com.hexdominion.game.ui.animation.MoveAnimation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.IO
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlin.random.Random

enum class Screen { MENU, TUTORIAL, MODES, REPLAY_DETAIL, CAMPAIGN, LEVEL_DETAIL, QUICK_MATCH, GAME, GUIDE, SETTINGS, RESULT }

data class ReplayMenuState(
    val saves: Set<ReplayMode>,
    val records: Map<ReplayMode, Long>,
    val daily: DailyHistory,
    val personal: PersonalRecords = PersonalRecords()
)

data class GameUiState(
    val screen: Screen = Screen.MENU,
    val game: GameState? = null,
    val selected: HexCoordinate? = null,
    val busy: Boolean = false,
    val paused: Boolean = false,
    val error: MoveError? = null,
    val animation: MoveAnimation? = null,
    val preferences: Preferences = Preferences(),
    val elapsedSeconds: Long = 0,
    val targeting: Power? = null,
    val revision: Long = 0,
    val levelDetail: LevelDefinition? = null,
    val campaignRecord: Boolean = false,
    val campaignWorld: World? = null,
    val replay: ReplayRun? = null,
    val replayRecord: Boolean = false,
    val replayMessage: String? = null,
    val replayDetail: ReplayMode? = null
) {
    fun acceptsInput(expectedRevision: Long = revision): Boolean =
        expectedRevision == revision && screen == Screen.GAME && !paused && !busy &&
            game?.actor == Owner.PLAYER && game.outcome == null

    fun ownsTurn(expectedRevision: Long): Boolean =
        screen == Screen.GAME && revision == expectedRevision && busy
}

class GameViewModel(platform: GamePlatform) : ViewModel() {
    val engine = GameEngine()
    private val ai = EnemyAI(engine)
    private val foresight = Foresight(engine)
    val replayModes = ReplayModes(engine)
    private val replayStore = ReplayStore(platform.store("replay_records"), platform.blobs, ReplayCodec(engine, replayModes))
    private val replayMenu = MutableStateFlow(ReplayMenuState(replayStore.available(),
        ReplayMode.entries.filter(ReplayMode::persistent).associateWith(replayStore::best), replayStore.daily(),
        replayStore.personal()))
    val replayInfo = replayMenu.asStateFlow()
    private val settings = PreferenceStore(platform.store("settings"))
    private val campaignStore = CampaignStore(platform.store("campaign_progress"))
    private val progress = MutableStateFlow(campaignStore.read())
    val campaignProgress = progress.asStateFlow()
    val levels: CampaignCatalog get() = CampaignCatalog.builtIn
    private val mutable = MutableStateFlow(settings.read().let {
        // First launch opens the animated tutorial before the menu.
        GameUiState(screen = if (it.tutorialSeen) Screen.MENU else Screen.TUTORIAL, preferences = it)
    })
    val state = mutable.asStateFlow()
    private val cues = MutableSharedFlow<FeedbackCue>(extraBufferCapacity = 24)
    val feedback = cues.asSharedFlow()

    private var round: Job? = null
    private var matchSeed: Long? = null
    private var matchOptions: MatchOptions? = null
    private var segmentStart = 0L
    private var activeMillis = 0L
    private var animationId = 0L
    private var inputRevision = 0L

    fun start(replay: Boolean = false, options: MatchOptions? = null) {
        val ui = mutable.value
        val screen = ui.screen
        if (screen != Screen.MENU && screen != Screen.MODES && screen != Screen.RESULT && screen != Screen.QUICK_MATCH) return
        if (replay && ui.game?.campaign != null) {
            startLevel(ui.game.campaign.definition.id)
            return
        }
        val advanced = if (replay) matchOptions else options
        val seed = advanced?.seed ?: if (replay) matchSeed ?: Random.nextLong() else Random.nextLong()
        matchSeed = seed
        matchOptions = advanced
        openGame(if (advanced == null) engine.newGame(seed) else engine.newGame(advanced))
    }

    fun selectLevel(id: Int) {
        if (mutable.value.screen != Screen.CAMPAIGN) return
        val level = levels[id] ?: return
        cues.tryEmit(FeedbackCue.MENU)
        mutable.update { it.copy(screen = Screen.LEVEL_DETAIL, levelDetail = level) }
    }

    fun selectWorld(world: World) {
        if (mutable.value.screen == Screen.CAMPAIGN) mutable.update { it.copy(campaignWorld = world) }
    }

    fun startLevel(id: Int) {
        val ui = mutable.value
        val endedLevel = ui.game?.campaign?.definition?.id
        val allowed = when (ui.screen) {
            Screen.LEVEL_DETAIL -> ui.levelDetail?.id == id
            Screen.RESULT -> endedLevel == id || (endedLevel != null && endedLevel + 1 == id && ui.game?.outcome == Outcome.WIN)
            else -> false
        }
        if (!allowed || !progress.value.unlocked(id)) return
        val level = levels[id] ?: return
        val game = engine.newGame(level)
        progress.value = progress.value.begin(id)
        campaignStore.save(id, progress.value.record(id))
        openGame(game)
    }

    /** Opens the introduction and records page of a replay mode. */
    fun openReplayMode(mode: ReplayMode) {
        val ui = mutable.value
        if (ui.busy || ui.screen != Screen.MODES) return
        cues.tryEmit(FeedbackCue.MENU)
        mutable.update { it.copy(screen = Screen.REPLAY_DETAIL, replayDetail = mode, replayMessage = null) }
    }

    fun startReplay(mode: ReplayMode, load: Boolean = false, retryDay: LocalDate? = null) {
        val ui = mutable.value
        if (ui.busy || ui.screen !in setOf(Screen.MODES, Screen.REPLAY_DETAIL, Screen.RESULT)) return
        if (load && (!mode.persistent || mode !in replayMenu.value.saves)) return
        loadReplay(invalidMode = mode.takeIf { load }) {
            if (load) replayStore.read(mode)
            else replayModes.new(mode, Random.nextLong(), retryDay ?: UtcChallengeClock.day(Clock.System.now()))
        }
    }

    fun nextReplay() {
        val ui = mutable.value
        val run = ui.replay ?: return
        val game = ui.game ?: return
        if (ui.busy || ui.screen != Screen.RESULT || run.mode != ReplayMode.ENDLESS || game.outcome != Outcome.WIN) return
        loadReplay { replayModes.next(ReplayCheckpoint(run, game)) }
    }

    fun leaveReplayResult() {
        val ui = mutable.value
        val mode = ui.replay?.mode ?: return
        if (ui.screen != Screen.RESULT || ui.busy) return
        if (mode.persistent && (mode != ReplayMode.ENDLESS || ui.game?.outcome != Outcome.WIN)) {
            mutable.update { it.copy(busy = true) }
            round = viewModelScope.launch {
                withContext(Dispatchers.IO) { replayStore.clear(mode) }
                replayMenu.update { it.copy(saves = it.saves - mode) }
                round = null
                show(Screen.MODES)
            }
        } else show(Screen.MODES)
    }

    private fun loadReplay(invalidMode: ReplayMode? = null, load: () -> ReplayCheckpoint?) {
        round?.cancel()
        mutable.update { it.copy(busy = true, replayMessage = null) }
        round = viewModelScope.launch {
            val checkpoint = withContext(Dispatchers.IO) { load() }
            if (checkpoint == null) {
                invalidMode?.let { mode -> replayMenu.update { it.copy(saves = it.saves - mode) } }
                mutable.update { it.copy(busy = false, replayMessage = "Kayıt okunamadı. Yeni bir oyun başlatabilirsin.") }
                return@launch
            }
            val saved = if (checkpoint.run.mode.persistent) {
                withContext(Dispatchers.IO) { replayStore.save(checkpoint) }
            } else true
            if (saved && checkpoint.run.mode.persistent) {
                replayMenu.update { it.copy(saves = it.saves + checkpoint.run.mode) }
            }
            round = null
            openGame(checkpoint.game, checkpoint.run)
            if (!saved) mutable.update { it.copy(replayMessage = SAVE_ERROR) }
            if (checkpoint.game.outcome != null) finishRound(checkpoint.game)
            else if (checkpoint.game.actor != Owner.PLAYER) {
                mutable.update { it.copy(busy = true) }
                launchRound(checkpoint.game, mutable.value.revision)
            }
        }
    }

    private fun openGame(game: GameState, replay: ReplayRun? = null) {
        cues.tryEmit(FeedbackCue.MENU)
        round?.cancel()
        activeMillis = 0
        segmentStart = elapsedMillis()
        mutable.value = GameUiState(screen = Screen.GAME, game = game,
            preferences = mutable.value.preferences, revision = ++inputRevision,
            campaignWorld = if (replay == null) game.campaign?.definition?.world ?: mutable.value.campaignWorld else null,
            replay = replay)
    }

    fun show(screen: Screen) {
        cues.tryEmit(FeedbackCue.MENU)
        round?.cancel()
        round = null
        val current = mutable.value
        mutable.value = GameUiState(screen = screen, preferences = current.preferences, campaignWorld =
            if (screen == Screen.MENU) null else current.campaignWorld)
    }

    /** Leaves the tutorial for [next] and remembers that it has been seen. */
    fun finishTutorial(next: Screen) {
        val ui = mutable.value
        if (ui.screen != Screen.TUTORIAL) return
        if (!ui.preferences.tutorialSeen) changePreferences(ui.preferences.copy(tutorialSeen = true))
        show(next)
    }

    fun changePreferences(preferences: Preferences) {
        settings.save(preferences)
        mutable.update { it.copy(preferences = preferences) }
    }

    fun select(coordinate: HexCoordinate, revision: Long) {
        val ui = mutable.value
        val game = ui.game ?: return
        if (!ui.acceptsInput(revision) || coordinate !in game.cells) return
        if (ui.targeting != null) {
            play(GameAction.Activate(ui.targeting, coordinate), revision)
            return
        }
        val error = engine.inspect(game, coordinate).error
        if (coordinate != ui.selected) {
            cues.tryEmit(if (error != null && error != MoveError.OWNED && error != MoveError.NOT_ADJACENT)
                FeedbackCue.INVALID else FeedbackCue.SELECT)
        }
        mutable.value = ui.copy(selected = coordinate, error = error?.takeIf { it == MoveError.LOW_ENERGY })
    }

    fun capture(revision: Long) {
        val coordinate = mutable.value.selected ?: return
        play(GameAction.Capture(coordinate), revision)
    }

    fun upgrade(revision: Long) {
        val coordinate = mutable.value.selected ?: return
        play(GameAction.Upgrade(coordinate), revision)
    }

    fun power(power: Power, revision: Long) {
        val ui = mutable.value
        val game = ui.game ?: return
        if (!ui.acceptsInput(revision) || engine.powerAvailability(game, power) != null) return
        if (power == Power.BLITZ || power == Power.OVERCHARGE) {
            play(GameAction.Activate(power), revision)
        } else if (ui.targeting == power) {
            mutable.value = ui.copy(targeting = null, error = null)
        } else {
            val selected = ui.selected
            val action = GameAction.Activate(power, selected)
            if (selected != null && engine.inspectPower(game, action) == null) play(action, revision)
            else mutable.value = ui.copy(targeting = power, selected = null, error = null)
        }
    }

    fun pass(revision: Long) = play(GameAction.Pass, revision)

    fun pause() {
        val ui = mutable.value
        if (ui.screen != Screen.GAME || ui.paused || ui.game?.outcome != null) return
        cues.tryEmit(FeedbackCue.MENU)
        activeMillis += elapsedMillis() - segmentStart
        mutable.value = ui.copy(paused = true)
    }

    fun resume() {
        if (!mutable.value.paused) return
        cues.tryEmit(FeedbackCue.MENU)
        segmentStart = elapsedMillis()
        mutable.update { it.copy(paused = false) }
    }

    fun back() {
        when (mutable.value.screen) {
            Screen.MENU -> Unit
            Screen.TUTORIAL -> finishTutorial(Screen.MENU)
            Screen.MODES -> show(Screen.MENU)
            Screen.GAME -> if (mutable.value.paused) resume() else pause()
            Screen.LEVEL_DETAIL -> show(Screen.CAMPAIGN)
            Screen.RESULT -> if (mutable.value.replay != null) leaveReplayResult()
                else show(if (mutable.value.game?.campaign != null) Screen.CAMPAIGN else Screen.MENU)
            Screen.CAMPAIGN, Screen.QUICK_MATCH, Screen.REPLAY_DETAIL -> show(Screen.MODES)
            else -> show(Screen.MENU)
        }
    }

    private fun play(action: GameAction, revision: Long) {
        val ui = mutable.value
        val game = ui.game ?: return
        if (!ui.acceptsInput(revision)) return
        val moved = engine.play(game, Owner.PLAYER, action)
        if (moved.error != null) {
            cues.tryEmit(FeedbackCue.INVALID)
            mutable.value = ui.copy(error = moved.error)
            return
        }

        // Lock synchronously before a second input callback can enter.
        val activeRevision = ++inputRevision
        mutable.value = ui.copy(busy = true, selected = null, targeting = null, error = null,
            revision = activeRevision)
        launchRound(game, activeRevision, moved)
    }

    private fun launchRound(game: GameState, revision: Long, firstMove: MoveResult? = null) {
        round = viewModelScope.launch {
            var current = game
            if (firstMove != null) current = applyMove(current, firstMove, revision) ?: return@launch
            var rivalMoved = false
            while (current.outcome == null && current.actor != Owner.PLAYER) {
                rivalMoved = true
                val spectating = !current.alive(Owner.PLAYER)
                if (!spectating) delay(Motion.opponentThink.toLong())
                val snapshot = current
                val run = mutable.value.replay
                val enemy = withContext(Dispatchers.Default) {
                    val difficulty = snapshot.options?.difficulty ?: Difficulty.NORMAL
                    if (run == null) ai.choose(snapshot, difficulty)
                    else ai.choose(snapshot, difficulty, replayModes.opponentRandom(run, snapshot))
                }
                if (!state.awaitActiveTurn(revision)) return@launch
                val reply = engine.play(current, current.actor, enemy)
                current = applyMove(current, reply, revision, animate = !spectating) ?: return@launch
            }
            if (current.outcome == null) {
                mutable.update { it.copy(busy = false) }
                if (rivalMoved && current.alive(Owner.PLAYER)) {
                    val home = current.capitals[Owner.PLAYER]
                    cues.tryEmit(if (home in foresight.threats(current)) FeedbackCue.THREAT else FeedbackCue.TURN)
                }
            } else finishRound(current)
        }
    }

    private suspend fun applyMove(previous: GameState, move: MoveResult, revision: Long, animate: Boolean = true): GameState? {
        val run = mutable.value.replay
        if (run == null) return move.state.takeIf { present(move, revision, animate) }
        if (!state.awaitActiveTurn(revision)) return null
        val checkpoint = replayModes.advance(run, previous, move)
        val saved = if (run.mode.persistent) withContext(Dispatchers.IO) { replayStore.save(checkpoint) } else true
        if (!state.awaitActiveTurn(revision)) return null
        if (checkpoint.run.stage > run.stage && run.mode == ReplayMode.SURVIVAL) cues.tryEmit(FeedbackCue.ALARM)
        if (saved && run.mode.persistent && run.mode !in replayMenu.value.saves) {
            replayMenu.update { it.copy(saves = it.saves + run.mode) }
        }
        mutable.update { it.copy(replay = checkpoint.run, replayMessage = if (saved) null else SAVE_ERROR) }
        if (checkpoint.game.outcome != null) recordReplayResult(checkpoint.run, checkpoint.game)
        return checkpoint.game.takeIf { present(move.copy(state = it), revision, animate) }
    }

    private fun recordReplayResult(run: ReplayRun, game: GameState) {
        val lifetime = replayMenu.value.personal.update(run, game)
        if (lifetime != replayMenu.value.personal) {
            replayStore.savePersonal(lifetime)
            replayMenu.update { it.copy(personal = lifetime) }
        }
        val before = replayMenu.value
        val record = if (run.mode == ReplayMode.DAILY) {
            val date = checkNotNull(run.day)
            val updated = before.daily.finish(date, game.outcome == Outcome.WIN, run.score)
            if (updated !== before.daily) {
                replayStore.saveDaily(date, checkNotNull(updated.record(date)))
                replayMenu.value = before.copy(daily = updated)
            }
            run.score > (before.daily.record(date)?.bestScore ?: 0)
        } else {
            replayStore.record(run.mode, run.score).also { improved ->
                if (improved) replayMenu.value = before.copy(records = before.records + (run.mode to run.score))
            }
        }
        if (record) mutable.update { it.copy(replayRecord = true) }
    }

    private fun finishRound(current: GameState) {
        val duration = activeMillis + elapsedMillis() - segmentStart
        val replay = mutable.value.replay
        if (replay != null) recordReplayResult(replay, current)
        val record = if (replay != null) false else current.campaign?.let { run ->
            val level = run.definition.id
            val previous = progress.value.record(level)
            val updated = progress.value.finish(level, run.starsEarned(current), current.turn)
            val best = updated.record(level)
            progress.value = updated
            if (best != previous) campaignStore.save(level, best)
            best != previous
        } ?: false
        mutable.update { it.copy(screen = Screen.RESULT, busy = false, elapsedSeconds = duration / 1000,
            campaignRecord = record) }
        when (current.outcome) {
            Outcome.WIN -> cues.tryEmit(FeedbackCue.VICTORY)
            Outcome.LOSS -> cues.tryEmit(FeedbackCue.DEFEAT)
            else -> Unit
        }
    }

    private suspend fun present(move: MoveResult, revision: Long, animate: Boolean = true): Boolean {
        if (!state.awaitActiveTurn(revision)) return false
        val animation = if (animate) MoveAnimation.from(animationId + 1, mutable.value.game, move)
            ?.also { animationId = it.id } else null
        mutable.update { it.copy(game = move.state, animation = animation) }
        if (animate) FeedbackCue.move(move)?.let(cues::tryEmit)
        if (animation != null) {
            val reduced = mutable.value.preferences.reducedMotion
            val total = animation.visualDuration(reduced).toLong()
            var elapsed = 0L
            // Each siege wave sounds as it sweeps the board, climbing a note at a time.
            if (animate && !reduced) for (wave in animation.captures.map { it.wave }.filter { it > 0 }.distinct().sorted()) {
                val at = animation.waveStart(wave).toLong().coerceIn(elapsed, total)
                delay(at - elapsed)
                elapsed = at
                cues.tryEmit(FeedbackCue.WAVE)
            }
            delay(total - elapsed)
        }
        return state.awaitActiveTurn(revision)
    }

    private companion object { const val SAVE_ERROR = "Oyun kaydedilemedi. Önceki kayıt kullanılabilir." }
}

internal suspend fun StateFlow<GameUiState>.awaitActiveTurn(revision: Long): Boolean =
    first { !it.ownsTurn(revision) || !it.paused }.ownsTurn(revision)

private val launchMark = kotlin.time.TimeSource.Monotonic.markNow()

/** Milliseconds on a monotonic clock, for measuring play time across pauses. */
internal fun elapsedMillis(): Long = launchMark.elapsedNow().inWholeMilliseconds
