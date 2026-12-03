package com.hexdominion.game.qa

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.Recomposer
import androidx.lifecycle.ViewModelProvider
import com.hexdominion.game.MainActivity
import com.hexdominion.game.core.ai.EnemyAI
import com.hexdominion.game.core.campaign.LevelRecord
import com.hexdominion.game.core.campaign.World
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.model.*
import com.hexdominion.game.viewmodel.GameUiState
import com.hexdominion.game.viewmodel.GameViewModel
import com.hexdominion.game.viewmodel.Screen
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.util.Collections
import java.util.Locale

/**
 * Runs deterministic board fixtures through the normal ViewModel commands. This runner is only
 * packaged in the test APK. Captures and frame durations come from the target window.
 */
class VisualSmoke : Instrumentation() {
    private lateinit var model: GameViewModel
    private lateinit var state: MutableStateFlow<GameUiState>
    private lateinit var images: File
    private var compact = false
    private var exercises = false
    private var campaignMode: String? = null
    private var profile: String? = null

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        compact = arguments?.getString("compact") == "true"
        exercises = arguments?.getString("exercises") == "true"
        campaignMode = arguments?.getString("campaign")
        profile = arguments?.getString("profile")
        start()
    }

    override fun onStart() {
        val results = Bundle()
        val framesThread = HandlerThread("HexFrameMetrics").apply { start() }
        val storage = targetContext.getSharedPreferences("campaign_progress", android.content.Context.MODE_PRIVATE)
        val fixtureKeys = mutableListOf<String>()
        try {
            images = File(targetContext.filesDir, "phase3-qa").apply { mkdirs() }
            if (campaignMode == "world") {
                // Supply only the missing prerequisite records on the isolated test device.
                val editor = storage.edit()
                for (id in 3..19) {
                    val key = "v1.level.$id"
                    if (!storage.contains(key)) {
                        fixtureKeys.add(key)
                        editor.putString(key, LevelRecord(2, 9, 1).encode())
                    }
                }
                check(editor.commit())
            }
            val intent = Intent(Intent.ACTION_MAIN).setClass(targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val activity = startActivitySync(intent) as MainActivity
            runOnMainSync {
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                model = ViewModelProvider(activity)[GameViewModel::class.java]
                @Suppress("UNCHECKED_CAST")
                state = GameViewModel::class.java.getDeclaredField("mutable").apply { isAccessible = true }
                    .get(model) as MutableStateFlow<GameUiState>
            }
            // A fresh install opens the tutorial first.
            runOnMainSync { model.finishTutorial(Screen.MENU) }
            waitFor { state.value.screen == Screen.MENU }
            if (campaignMode != null) {
                if (campaignMode == "world") verifyWorldBoundary() else verifyCampaign()
                results.putString("stream", "\nCampaign ${campaignMode} check passed.\n")
                finish(Activity.RESULT_OK, results)
                return
            }
            if (exercises) {
                powerAndDefeat()
                results.putString("stream", "\nYıldırım, Kalkan, Sabotaj and defeat scenarios passed.\n")
                finish(Activity.RESULT_OK, results)
                return
            }
            if (compact) {
                val layout = activity.resources.configuration
                check(layout.screenWidthDp <= 330) { "Compact run needs a viewport at most 330 dp wide" }
                show(model.engine.newGame(MatchOptions(42, 3, MapSize.LARGE, Difficulty.HARD)))
                shot("compact-91")
                results.putString("stream", "\nCompact ${layout.screenWidthDp}×${layout.screenHeightDp} dp board captured.\n")
                finish(Activity.RESULT_OK, results)
                return
            }
            if (profile == null) {
                shot("menu")
                runOnMainSync { model.show(Screen.QUICK_MATCH) }
                settle()
                shot("quick-match")
            }

            val figures = MapSize.entries.map { size ->
                val samples = Collections.synchronizedList(mutableListOf<LongArray>())
                val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
                    val ns = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
                    if (ns > 0) samples.add(longArrayOf(ns, metrics.getMetric(FrameMetrics.DRAW_DURATION),
                        metrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION), metrics.getMetric(FrameMetrics.ANIMATION_DURATION),
                        if (Build.VERSION.SDK_INT >= 31) metrics.getMetric(FrameMetrics.GPU_DURATION) else -1))
                }
                val normal = model.engine.newGame(MatchOptions(42, 1, size, Difficulty.NORMAL))
                val target = model.engine.candidates(normal).keys.first { normal.cells.getValue(it).terrain == Terrain.ENERGY }
                show(normal)
                capture(target)
                waitFor { !state.value.busy }
                show(normal)
                if (profile == null) shot("board-${normal.cells.size}")
                val beforeCompositions = Recomposer.runningRecomposers.value.sumOf { it.changeCount }
                val beforeAllocation = Debug.getRuntimeStat("art.gc.bytes-allocated")?.toLongOrNull()
                activity.window.addOnFrameMetricsAvailableListener(listener, Handler(framesThread.looper))
                capture(target)
                waitFor { !state.value.busy }
                SystemClock.sleep(290)
                activity.window.removeOnFrameMetricsAvailableListener(listener)
                val measured = synchronized(samples) { samples.toList() }
                check(measured.isNotEmpty()) { "No frame metrics for $size" }
                val allocation = Debug.getRuntimeStat("art.gc.bytes-allocated")?.toLongOrNull()?.let { end ->
                    beforeAllocation?.let { ((end - it).coerceAtLeast(0) / 1024).toString() }
                } ?: "NA"
                val apply = Recomposer.runningRecomposers.value.sumOf { it.changeCount } - beforeCompositions
                val thinker = EnemyAI(model.engine)
                val opponent = model.engine.play(normal, Owner.PLAYER, GameAction.Pass).state
                repeat(3) { thinker.choose(opponent, Difficulty.HARD) }
                val ai = List(12) {
                    val started = SystemClock.elapsedRealtimeNanos()
                    thinker.choose(opponent, Difficulty.HARD)
                    SystemClock.elapsedRealtimeNanos() - started
                }
                if (size == MapSize.MEDIUM && profile == null) {
                    show(normal)
                    capture(target)
                    SystemClock.sleep(230)
                    shot("capture-motion")
                    waitFor { !state.value.busy }
                    settle()
                    shot("capture")
                }
                String.format(Locale.US,
                    "%d cells: %d frames, total p50 %.2f ms p95 %.2f ms, draw %.2f, layout %.2f, anim %.2f, gpu %.2f, hard AI %.2f ms, recomposer applies %d, allocated KiB %s",
                    normal.cells.size, measured.size, percentile(measured.map { it[0] }, .50),
                    percentile(measured.map { it[0] }, .95), percentile(measured.map { it[1] }, .50),
                    percentile(measured.map { it[2] }, .50), percentile(measured.map { it[3] }, .50),
                    percentile(measured.map { it[4] }, .50), percentile(ai, .50), apply, allocation)
            }
            File(images, "frames.txt").writeText(figures.joinToString("\n"))
            if (profile != null) {
                results.putString("stream", "\n$profile\n" + figures.joinToString("\n") + "\n")
                finish(Activity.RESULT_OK, results)
                return
            }

            val siege = fixture()
            val ring = siege.grid.coordinates.filter { it.distance(HexCoordinate(0, 0)) == 2 }
            val gate = HexCoordinate(2, 0)
            val defended = siege.copy(cells = siege.cells.mapValues { (hex, cell) ->
                if (hex != gate && hex in ring) cell.copy(owner = Owner.PLAYER) else cell
            })
            show(defended)
            capture(gate)
            check(state.value.animation?.siegeCount == 7) { "The seven-tile siege fixture did not trigger" }
            SystemClock.sleep(205)
            shot("siege")
            waitFor { !state.value.busy }

            val power = fixture()
            show(power)
            runOnMainSync { model.power(Power.OVERCHARGE, state.value.revision) }
            check(state.value.animation?.power?.power == Power.OVERCHARGE)
            SystemClock.sleep(125)
            shot("power")
            waitFor { !state.value.busy }

            val last = fixture()
            val capital = last.capitals.getValue(Owner.ENEMY_RED)
            val foothold = last.grid.neighborsOf(capital).first()
            show(last.copy(cells = last.cells + (foothold to last.cells.getValue(foothold).copy(owner = Owner.PLAYER)),
                energy = last.energy + (Owner.PLAYER to 10)))
            capture(capital)
            check(state.value.animation?.hasCapital == true)
            SystemClock.sleep(180)
            shot("capital")
            waitFor { state.value.screen == Screen.RESULT }
            settle()
            SystemClock.sleep(1000)
            shot("victory")
            runOnMainSync { model.start(replay = true) }
            waitFor { state.value.screen == Screen.GAME }
            check(state.value.game?.turn == 1 && state.value.game?.energyOf(Owner.PLAYER) == 6)
            results.putString("stream", "\n" + figures.joinToString("\n") + "\nVisual scenarios and replay passed.\n")
            finish(Activity.RESULT_OK, results)
        } catch (failure: Throwable) {
            results.putString("stream", "\n" + failure.stackTraceToString())
            finish(Activity.RESULT_CANCELED, results)
        } finally {
            if (fixtureKeys.isNotEmpty()) storage.edit().also { editor ->
                fixtureKeys.forEach(editor::remove)
            }.commit()
            framesThread.quitSafely()
        }
    }

    private fun percentile(values: List<Long>, part: Double): Double {
        val valid = values.filter { it >= 0 }.sorted()
        return if (valid.isEmpty()) -1.0 else valid[((valid.size - 1) * part).toInt()] / 1_000_000.0
    }

    private fun verifyCampaign() {
        val before = model.campaignProgress.value.record(1).attempts
        press("Kampanya")
        waitFor { state.value.screen == Screen.CAMPAIGN }
        settle()
        shot("campaign-map")
        press("Bölüm 1,", description = true)
        waitFor { state.value.screen == Screen.LEVEL_DETAIL }
        settle()
        shot("campaign-detail")
        press("Bölümü başlat")
        waitFor { state.value.game?.campaign?.definition?.id == 1 }
        settle()
        shot("campaign-level-1")
        val game = checkNotNull(state.value.game)
        val target = model.engine.candidates(game).keys.first { game.cells.getValue(it).terrain == Terrain.ENERGY }
        captureFromScreen(target)
        waitFor { state.value.screen == Screen.RESULT }
        check(model.campaignProgress.value.record(1).stars == 3)
        check(model.campaignProgress.value.record(1).attempts == before + 1)
        settle()
        SystemClock.sleep(650)
        shot("campaign-result")
        press("Tekrar oyna")
        waitFor { state.value.screen == Screen.GAME }
        val replay = checkNotNull(state.value.game)
        check(replay.cells == game.cells && replay.turn == 1 && replay.campaign?.definition?.id == 1)
        captureFromScreen(target)
        waitFor { state.value.screen == Screen.RESULT }
        press("Sonraki bölüm")
        waitFor { state.value.game?.campaign?.definition?.id == 2 }
        check(model.campaignProgress.value.record(1).attempts == before + 2)
        settle()
        shot("campaign-level-2")
    }

    private fun verifyWorldBoundary() {
        check(model.campaignProgress.value.record(1).stars == 3) { "Prior process did not persist its stars" }
        press("Kampanya")
        waitFor { state.value.screen == Screen.CAMPAIGN }
        press("Bölüm 20,", description = true)
        waitFor { state.value.levelDetail?.id == 20 }
        press("Bölümü başlat")
        waitFor { state.value.game?.campaign?.definition?.id == 20 }
        val game = checkNotNull(state.value.game)
        val target = game.capitals.getValue(Owner.ENEMY_RED)
        val foothold = game.grid.neighborsOf(target).first { it !in game.capitals.values }
        runOnMainSync {
            state.value = state.value.copy(game = game.copy(cells = game.cells +
                (foothold to model.engine.balance.cell(foothold, Terrain.PLAIN, Owner.PLAYER)),
                energy = game.energy + (Owner.PLAYER to 10)))
        }
        captureFromScreen(target)
        waitFor { state.value.screen == Screen.RESULT }
        check(model.campaignProgress.value.unlocked(21))
        press("Sonraki bölüm")
        waitFor { state.value.game?.campaign?.definition?.world == World.CASTLES }
        settle()
        shot("campaign-world-2-start")
        runOnMainSync { model.show(Screen.CAMPAIGN) }
        waitFor { state.value.campaignWorld == World.CASTLES }
        settle()
        shot("campaign-world-2")
    }

    private fun findNode(node: AccessibilityNodeInfo?, label: String, description: Boolean): AccessibilityNodeInfo? {
        if (node == null) return null
        val matches = if (description) node.contentDescription?.toString()?.startsWith(label) == true
            else node.text?.toString() == label
        if (matches) return node
        for (index in 0 until node.childCount) findNode(node.getChild(index), label, description)?.let { return it }
        return null
    }

    private fun press(label: String, description: Boolean = false) {
        val deadline = SystemClock.uptimeMillis() + 15_000
        do {
            var node = findNode(uiAutomation.rootInActiveWindow, label, description)
            while (node != null) {
                if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
                node = node.parent
            }
            SystemClock.sleep(160)
        } while (SystemClock.uptimeMillis() < deadline)
        error("Unable to activate ${label} on ${state.value.screen}")
    }

    private fun captureFromScreen(target: HexCoordinate) {
        runOnMainSync { model.select(target, state.value.revision) }
        waitFor { state.value.selected == target }
        press("Fethet")
    }

    private fun fixture(): GameState {
        val game = model.engine.newGame(MatchOptions(12, 1, MapSize.MEDIUM))
        return game.copy(cells = game.cells.mapValues { (hex, cell) ->
            if (hex in game.capitals.values) cell
            else model.engine.balance.cell(hex, Terrain.PLAIN)
        })
    }

    private fun powerAndDefeat() {
        val base = fixture()
        val home = base.capitals.getValue(Owner.PLAYER)
        val enemyApproach = base.grid.neighborsOf(home).first()
        val threatened = base.copy(cells = base.cells +
            (enemyApproach to model.engine.balance.cell(enemyApproach, Terrain.CASTLE, Owner.ENEMY_RED)))
        for ((power, target) in listOf(Power.BLITZ to null, Power.SHIELD to home, Power.SABOTAGE to enemyApproach)) {
            show(threatened)
            runOnMainSync {
                val revision = state.value.revision
                if (target != null) model.select(target, revision)
                model.power(power, revision)
            }
            check(state.value.animation?.power?.power == power)
            SystemClock.sleep(165)
            shot(power.name.lowercase(Locale.US))
            waitFor { !state.value.busy }
        }
        show(threatened)
        runOnMainSync { model.pass(state.value.revision) }
        waitFor { state.value.screen == Screen.RESULT }
        check(state.value.game?.outcome == Outcome.LOSS)
        settle()
        SystemClock.sleep(1000)
        shot("defeat")
    }

    private fun show(game: GameState) {
        runOnMainSync {
            model.show(Screen.MENU)
            model.start(options = game.options)
            state.value = state.value.copy(game = game, preferences = state.value.preferences.copy(reducedMotion = false))
        }
        settle()
    }

    private fun capture(target: HexCoordinate) {
        runOnMainSync {
            val revision = state.value.revision
            model.select(target, revision)
            model.capture(revision)
        }
    }

    private fun settle() {
        SystemClock.sleep(420)
        waitForIdleSync()
    }

    private fun waitFor(condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 12_000
        while (!condition()) {
            check(SystemClock.uptimeMillis() < deadline) { "Timed out on ${state.value.screen}, turn ${state.value.game?.turn}" }
            SystemClock.sleep(35)
        }
    }

    private fun shot(name: String) {
        val bitmap = checkNotNull(uiAutomation.takeScreenshot()) { "No Android screenshot for $name" }
        File(images, "$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
    }
}
