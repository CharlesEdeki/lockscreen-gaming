package dev.lsg.games.circuit

import dev.lsg.engine.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CircuitGameTest {
    private val dt = GameRunner.STEP

    /** Rotates every tile into its intended orientation, as a perfect player would. */
    private fun solve(g: CircuitGame) {
        for (i in g.mask.indices) {
            var guard = 0
            while (g.mask[i] != g.sol[i] && guard++ < 4 && g.solvedT <= 0f) g.rotate(i)
        }
    }

    @Test fun boardsStartUnsolvedAndAreSolvable() {
        for (seed in 1L..30L) {
            val g = CircuitGame().also { it.reset(seed) }
            assertFalse(g.powered.all { it }, "seed $seed starts solved")
            // The generated solution powers every tile: it's a spanning tree from the source.
            assertEquals(g.cols * g.rows - 1, g.sol.sumOf { Integer.bitCount(it) } / 2, "not a tree")
            solve(g)
            assertTrue(g.solvedT > 0f, "seed $seed: solving didn't register")
        }
    }

    @Test fun solvingScoresAddsTimeAndGrowsTheBoard() {
        val g = CircuitGame().also { it.reset(5) }
        val cells = g.cols * g.rows
        val t0 = g.timeLeft
        solve(g)
        assertEquals(10 + cells / 2, g.score)
        assertTrue(g.timeLeft > t0)
        repeat(60) { g.step(dt, InputState()) }
        assertEquals(2, g.level)
        assertTrue(g.cols * g.rows > cells)
    }

    @Test fun tappingATileRotatesIt() {
        val g = CircuitGame().also { it.reset(6) }
        val l = g.layout()
        val before = g.mask[0]
        val i = InputState().also { it.tapped = true; it.x = l.ox + l.cs / 2; it.y = l.oy + l.cs / 2 }
        g.step(dt, i)
        assertEquals(CircuitGame.rotCW(before), g.mask[0])
    }

    @Test fun clockRunsOut() {
        val g = CircuitGame().also { it.reset(7) }
        repeat((CircuitGame.TIME0 * 60).toInt() + 5) { g.step(dt, InputState()) }
        assertEquals(Status.OVER, g.status)
    }
}
