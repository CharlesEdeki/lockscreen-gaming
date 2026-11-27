package dev.lsg.games.dash

import dev.lsg.engine.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DashGameTest {
    private val dt = GameRunner.STEP

    private fun run(seed: Long, seconds: Int, strike: Boolean): Pair<Float, Int> {
        val g = DashGame().also { it.reset(seed) }
        val i = InputState()
        var t = 0f
        var next = 0f
        while (g.status == Status.PLAYING && t < seconds) {
            if (strike && !g.dashing && t >= next) {
                val e = g.enemies.minByOrNull { hypot(it.x - g.px, it.y - g.py) }
                if (e != null && hypot(e.x - g.px, e.y - g.py) < 55f) {
                    i.tapped = true; i.x = e.x; i.y = e.y; next = t + 0.3f
                }
            }
            g.animate(dt); g.step(dt, i); i.consumeEvents(); t += dt
        }
        return t to g.score
    }

    @Test fun standingStillGetsCaught() {
        val (t, score) = run(1, 60, strike = false)
        assertTrue(t < 30f, "survived $t s without moving")
        assertEquals(0, score)
    }

    @Test fun strikingEnemiesScoresAndSurvivesLonger() {
        val idle = (1L..5L).map { run(it, 60, false).first }.average()
        val active = (1L..5L).map { run(it, 60, true) }
        assertTrue(active.map { it.first }.average() > idle * 2, "idle avg $idle s, active $active")
        assertTrue(active.all { it.second > 0 } && active.map { it.second }.average() > 10, "idle avg $idle s, active $active")
    }

    @Test fun sameSeedSameGame() = assertEquals(run(9, 30, true), run(9, 30, true))
}
