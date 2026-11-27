package dev.lsg.games.putt

import dev.lsg.engine.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PuttGameTest {
    private val dt = GameRunner.STEP

    private fun rollToStop(g: PuttGame) {
        var n = 0
        do { g.animate(dt); g.step(dt, InputState()) } while ((g.moving || g.sinkT > 0f) && n++ < 60 * 20)
    }

    @Test fun idleNeverEnds() {
        val g = PuttGame().also { it.reset(1) }
        repeat(60 * 60) { g.step(dt, InputState()) }
        assertEquals(Status.PLAYING, g.status)
        assertEquals(PuttGame.START_STROKES, g.strokes)
    }

    @Test fun gentleShotWithNoWallsDropsIn() {
        val g = PuttGame().also { it.reset(2) }
        g.walls.clear(); g.sand.clear()
        val dx = g.cupX - g.ballX
        val dy = g.cupY - g.ballY
        val d = hypot(dx, dy)
        // Find the gentlest power that reaches the cup.
        var power = 60f
        while (true) {
            val trial = PuttGame().also { it.reset(2); it.walls.clear(); it.sand.clear() }
            trial.shoot(dx / d, dy / d, power)
            rollToStop(trial)
            if (trial.hole == 2) break
            power += 5f
            assertTrue(power < PuttGame.MAX_POWER, "never sank")
        }
        g.shoot(dx / d, dy / d, power)
        rollToStop(g)
        assertEquals(2, g.hole)                                 // moved on to hole 2
        assertEquals(3, g.score)                                // a hole in one
        assertEquals(PuttGame.START_STROKES - 1 + 3, g.strokes) // and its +3 strokes
    }

    @Test fun pullAndReleaseShootsTheOppositeWay() {
        val g = PuttGame().also { it.reset(3) }
        val i = InputState()
        i.touching = true; i.x = 90f; i.y = 200f; g.step(dt, i)
        i.y = 240f; g.step(dt, i)                       // pull down by 40
        i.touching = false; g.step(dt, i)               // let go
        assertTrue(g.vy < 0f, "ball should fly up")
        assertEquals(PuttGame.START_STROKES - 1, g.strokes)
    }

    @Test fun tinyDragIsACancel() {
        val g = PuttGame().also { it.reset(4) }
        val i = InputState()
        i.touching = true; i.x = 90f; i.y = 200f; g.step(dt, i)
        i.y = 203f; g.step(dt, i)
        i.touching = false; g.step(dt, i)
        assertEquals(PuttGame.START_STROKES, g.strokes)
    }

    @Test fun runningOutOfStrokesEndsTheGame() {
        val g = PuttGame().also { it.reset(5) }
        repeat(PuttGame.START_STROKES) {
            if (g.status == Status.PLAYING && g.sinkT <= 0f) { g.shoot(1f, 0f, 40f); rollToStop(g) } // weak shots sideways
        }
        g.step(dt, InputState())
        assertEquals(Status.OVER, g.status)
    }
}
