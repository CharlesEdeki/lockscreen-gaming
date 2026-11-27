package dev.lsg.games.stack

import dev.lsg.engine.*
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StackGameTest {
    private val dt = GameRunner.STEP

    /** Steps until the sliding slab is within [tol] of the tower top, then taps. */
    private fun dropWithin(g: StackGame, tol: Float) {
        val i = InputState()
        repeat(60 * 10) {
            if (abs(g.curX - g.tower.last().x) <= tol) { i.tapped = true; g.step(dt, i); return }
            g.step(dt, i)
        }
        error("slab never lined up")
    }

    @Test fun waitsForever() {
        val g = StackGame().also { it.reset(1) }
        repeat(60 * 60) { g.step(dt, InputState()) }
        assertEquals(Status.PLAYING, g.status)
        assertEquals(0, g.score)
    }

    @Test fun perfectDropsScoreDoubleAndKeepWidth() {
        val g = StackGame().also { it.reset(2) }
        repeat(3) { dropWithin(g, StackGame.PERFECT) }
        assertEquals(6, g.score)
        assertEquals(3, g.combo)
        assertEquals(StackGame.START_W, g.tower.last().w)
    }

    @Test fun sloppyDropSlicesTheSlab() {
        val g = StackGame().also { it.reset(3) }
        val i = InputState()
        while (abs(g.curX - g.tower.last().x) < 20f) g.step(dt, i)
        while (abs(g.curX - g.tower.last().x) > 25f) g.step(dt, i)
        i.tapped = true; g.step(dt, i)
        assertEquals(1, g.score)
        assertTrue(g.tower.last().w < StackGame.START_W - 15f)
    }

    @Test fun tappingAtTheEdgesEventuallyMisses() {
        val g = StackGame().also { it.reset(4) }
        val i = InputState()
        var steps = 0
        while (g.status == Status.PLAYING && steps++ < 60 * 120) {
            i.tapped = abs(g.curX - g.tower.last().x) >= 60f // each drop loses 60 units, so the tower soon runs out
            g.step(dt, i); i.consumeEvents()
        }
        assertEquals(Status.OVER, g.status)
    }
}
