package com.hexdominion.game.ui.tutorial

import com.hexdominion.game.core.model.Outcome
import com.hexdominion.game.core.model.Owner
import com.hexdominion.game.core.model.Power
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TutorialScriptTest {
    private val lessons = TutorialScript.lessons()

    @Test
    fun everyLessonPlaysThroughTheRealEngine() {
        assertEquals(8, lessons.size)
        for (lesson in lessons) {
            assertTrue(lesson.title, lesson.frames.size >= 4)
            assertTrue(lesson.title, lesson.frames.all { it.millis in 200..4000 && it.energy in 0..10 })
            assertTrue(lesson.title, lesson.frames.any { it.animation != null })
            // Every tap lands on a tile of the board it is shown on.
            assertTrue(lesson.title, lesson.frames.all { frame -> frame.pointer?.let { it in frame.game.cells } ?: true })
        }
    }

    @Test
    fun captureLessonSpendsEnergy() {
        val frames = lessons[0].frames
        assertEquals(6, frames.first().energy)
        assertEquals(3, frames.last().energy)
    }

    @Test
    fun siegeLessonEnclosesThePocket() {
        val siege = lessons[3].frames.mapNotNull { it.animation }.single()
        assertEquals(7, siege.siegeCount)
        assertTrue(siege.encirclingTiles.isNotEmpty())
    }

    @Test
    fun supplyLessonLeavesIsolatedRivalTiles() {
        val end = lessons[4].frames.last().game
        val rival = end.cells.values.filter { it.owner == Owner.ENEMY_RED }
        assertTrue(rival.any { it.coordinate !in end.supplied(Owner.ENEMY_RED) })
    }

    @Test
    fun capitalLessonEndsInVictory() {
        assertEquals(Outcome.WIN, lessons[5].frames.last().game.outcome)
        assertTrue(lessons[5].frames.mapNotNull { it.animation }.single().hasCapital)
    }

    @Test
    fun powerLessonsShowEveryPower() {
        val shown = (lessons[6].frames + lessons[7].frames).mapNotNull { it.animation?.power?.power }.toSet()
        assertEquals(Power.entries.toSet(), shown)
    }
}
