package dev.lsg.games.hop

import dev.lsg.engine.*
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HopGameTest {
    private val dt = GameRunner.STEP

    /** Taps when the aim line crosses the centre of the next planet up. */
    private fun aimBot(g: HopGame, seconds: Int): Int {
        val i = InputState()
        var prev: Float? = null
        repeat(60 * seconds) {
            if (g.status != Status.PLAYING) return g.score
            if (!g.flying) {
                val p = g.cur
                val dx = -sin(g.ang) * p.dir
                val dy = cos(g.ang) * p.dir
                val q = g.planets.filter { it.y < p.y }.maxByOrNull { it.y }
                if (q != null) {
                    val rx = q.x - g.px
                    val ry = q.y - g.py
                    val along = rx * dx + ry * dy
                    val perp = rx * dy - ry * dx
                    if (along > 0 && prev != null && sign(perp) != sign(prev!!)) { i.tapped = true; prev = null }
                    else prev = if (along > 0) perp else null
                }
            } else prev = null
            g.animate(dt); g.step(dt, i); i.consumeEvents()
        }
        return g.score
    }

    @Test fun orbitsForeverWithoutTaps() {
        val g = HopGame().also { it.reset(1) }
        repeat(60 * 30) { g.animate(dt); g.step(dt, InputState()) }
        assertEquals(Status.PLAYING, g.status)
    }

    @Test fun wellAimedJumpsClimb() {
        val scores = (1L..10L).map { aimBot(HopGame().also { g -> g.reset(it) }, 60) }
        assertTrue(scores.sorted()[5] >= 10, "median score too low: $scores")
    }

    @Test fun badJumpIsLost() {
        val g = HopGame().also { it.reset(5) }
        val i = InputState()
        // Wait until the tangent points straight down, then let go: nothing below catches us.
        var steps = 0
        while (steps++ < 600) {
            val vy = cos(g.ang) * g.cur.dir
            if (vy > 0.99f) break
            g.animate(dt); g.step(dt, i)
        }
        i.tapped = true
        repeat(60 * 4) { if (g.status == Status.PLAYING) { g.animate(dt); g.step(dt, i); i.consumeEvents() } }
        assertEquals(Status.OVER, g.status)
    }

    @Test fun sameSeedSameGame() {
        assertEquals(aimBot(HopGame().also { it.reset(42) }, 30), aimBot(HopGame().also { it.reset(42) }, 30))
    }
}
