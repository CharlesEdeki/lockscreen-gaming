package dev.lsg.games.tally

import dev.lsg.engine.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TallyGameTest {
    private val dt = GameRunner.STEP

    /** Finds a chain of neighbouring tiles that sums to the target. */
    private fun findChain(g: TallyGame): List<Int>? {
        val used = BooleanArray(g.cols * g.rows)
        val path = ArrayList<Int>()
        fun dfs(i: Int, sum: Int): Boolean {
            path += i; used[i] = true
            if (sum == g.target && path.size >= 2) return true
            if (sum < g.target && path.size < 7) for (j in g.neighbours(i)) if (!used[j] && dfs(j, sum + g.value(j))) return true
            path.removeAt(path.size - 1); used[i] = false
            return false
        }
        for (i in 0 until g.cols * g.rows) if (dfs(i, g.value(i))) return path
        return null
    }

    @Test fun everyTargetHasAChain() {
        for (seed in 1L..20L) {
            val g = TallyGame().also { it.reset(seed) }
            repeat(15) {
                val chain = findChain(g) ?: error("seed $seed: no chain for target ${g.target}")
                chain.forEach { g.press(it) }
            }
        }
    }

    @Test fun clearingAChainScoresItsLengthSquaredAndAddsTime() {
        val g = TallyGame().also { it.reset(3) }
        val chain = findChain(g)!!
        val t0 = g.timeLeft
        chain.forEach { g.press(it) }
        assertEquals(chain.size * chain.size, g.score)
        assertTrue(g.timeLeft > t0)
        assertTrue(g.sel.isEmpty())
    }

    @Test fun goingOverCostsASecond() {
        val g = TallyGame().also { it.reset(4) }
        // Build a chain that overshoots: keep extending through unused neighbours until the sum passes the target.
        var cur = 0
        g.press(cur)
        val t0 = g.timeLeft
        while (g.sel.isNotEmpty()) {
            val next = g.neighbours(cur).first { it !in g.sel }
            val before = g.sum
            g.press(next); cur = next
            if (g.sel.isEmpty() && before + g.value(next) == g.target) return // happened to hit it exactly; fine
        }
        assertEquals(t0 - 1f, g.timeLeft, 0.001f)
    }

    @Test fun dragSelectsAndBacktracks() {
        val g = TallyGame().also { it.reset(5) }
        val l = g.layout()
        fun centre(i: Int) = (l.ox + (i % g.cols + 0.5f) * l.cs) to (l.oy + (i / g.cols + 0.5f) * l.cs)
        val i = InputState()
        val (x0, y0) = centre(0)
        i.touching = true; i.x = x0; i.y = y0; g.step(dt, i)
        if (g.value(0) + g.value(1) >= g.target) return // this seed's first pair would clear or bust; nothing to check
        val (x1, y1) = centre(1)
        i.x = x1; i.y = y1; g.step(dt, i)
        assertEquals(listOf(0, 1), g.sel.toList())
        i.x = x0; i.y = y0; g.step(dt, i)
        assertEquals(listOf(0), g.sel.toList())
    }

    @Test fun clockRunsOut() {
        val g = TallyGame().also { it.reset(6) }
        repeat((TallyGame.TIME0 * 60).toInt() + 5) { g.step(dt, InputState()) }
        assertEquals(Status.OVER, g.status)
    }
}
