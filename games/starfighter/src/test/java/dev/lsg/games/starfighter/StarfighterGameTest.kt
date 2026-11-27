package dev.lsg.games.starfighter

import dev.lsg.engine.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StarfighterGameTest {
    private val dt = GameRunner.STEP

    /** Holds a finger down and drags the ship toward the nearest enemy above it. */
    private fun play(seed: Long, seconds: Int, chase: Boolean): Pair<Float, Int> {
        val g = StarfighterGame().also { it.reset(seed) }
        val i = InputState().also { it.touching = true; it.x = 90f; it.y = 300f }
        var t = 0f
        while (g.status == Status.PLAYING && t < seconds) {
            if (chase) {
                val f = g.foes.filter { it.y > 0 && it.y < g.shipY }.maxByOrNull { it.y }
                if (f != null) i.x += clamp(f.x - g.shipX, -2f, 2f) / 1.25f
            }
            g.animate(dt); g.step(dt, i); i.consumeEvents(); t += dt
        }
        return t to g.score
    }

    @Test fun gunsFireOnTheirOwnAndScore() {
        val (_, score) = play(1, 10, chase = true)
        assertTrue(score > 0)
    }

    @Test fun dragMovesTheShipRelatively() {
        val g = StarfighterGame().also { it.reset(2) }
        val i = InputState()
        val x0 = g.shipX
        i.touching = true; i.x = 20f; i.y = 300f; g.step(dt, i) // finger lands far left: ship must not jump there
        assertEquals(x0, g.shipX)
        i.x = 30f; g.step(dt, i)                                 // finger moves 10 right
        assertEquals(x0 + 12.5f, g.shipX, 0.01f)
    }

    @Test fun difficultyEventuallyWins() {
        val (t, _) = play(3, 600, chase = true)
        assertTrue(t < 600f, "never died")
    }

    @Test fun sameSeedSameGame() = assertEquals(play(7, 20, true), play(7, 20, true))
}
