package dev.lsg.engine

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private class CountingGame : Game {
    var steps = 0
    var animates = 0
    var taps = 0
    override val score = 0
    override var status = Status.PLAYING
    override var fx: Fx = Fx.NONE
    override fun reset(seed: Long) { steps = 0; status = Status.PLAYING }
    override fun step(dt: Float, input: InputState) { steps++; if (input.tapped) taps++ }
    override fun render(c: Canvas2D) {}
    override fun animate(dt: Float) { animates++ }
}

/** A runner whose player already has a finger down, so it is past the start screen. */
private fun started(g: Game) = GameRunner(g, seedSource = { 1L }).also { it.input.touching = true }

class EngineTest {
    @Test fun runnerUsesFixedSteps() {
        val g = CountingGame()
        started(g).advance(1f / 30f)
        assertEquals(2, g.steps)
    }

    @Test fun runnerCapsCatchUp() {
        val g = CountingGame()
        started(g).advance(5f)
        assertTrue(g.steps <= GameRunner.MAX_STEPS)
    }

    @Test fun gameWaitsForFirstInputButStillAnimates() {
        val g = CountingGame()
        val r = GameRunner(g, seedSource = { 1L })
        repeat(60 * 5) { r.advance(GameRunner.STEP) }
        assertEquals(0, g.steps)
        assertEquals(60 * 5, g.animates)
        assertTrue(r.waiting)
    }

    @Test fun startingSwipeReachesTheGame() {
        var swipe = 0
        val g = object : Game by CountingGame() {
            override fun step(dt: Float, input: InputState) { swipe = input.swipeY }
        }
        val r = GameRunner(g, seedSource = { 1L })
        r.input.touching = true; r.input.swipeY = -1
        r.advance(GameRunner.STEP)
        assertFalse(r.waiting)
        assertEquals(-1, swipe)
    }

    @Test fun startingTapIsSwallowed() {
        val g = CountingGame()
        val r = GameRunner(g, seedSource = { 1L })
        val gestures = GestureTracker(r.input)
        gestures.down(90f, 160f)
        r.advance(GameRunner.STEP)               // the touch starts the game
        gestures.up(90f, 160f)                   // ...and its release is a tap
        r.advance(GameRunner.STEP)
        assertEquals(0, g.taps)
        gestures.down(90f, 160f); gestures.up(90f, 160f) // the next tap counts
        r.advance(GameRunner.STEP)
        assertEquals(1, g.taps)
    }

    @Test fun waitingBuildsNoBacklog() {
        val g = CountingGame()
        val r = GameRunner(g, seedSource = { 1L })
        repeat(10) { r.advance(GameRunner.MAX_FRAME) }
        r.input.touching = true
        r.advance(GameRunner.STEP)
        assertEquals(1, g.steps)
    }

    @Test fun retryNeedsTheDelay() {
        val g = CountingGame()
        val r = started(g)
        r.advance(GameRunner.STEP); assertEquals(1, g.steps)
        r.input.touching = false                 // lift the starting finger
        g.status = Status.OVER
        r.input.tapped = true
        r.advance(GameRunner.STEP)               // too soon: ignored
        assertEquals(Status.OVER, g.status)
        repeat((GameRunner.RETRY_DELAY / GameRunner.STEP).toInt() + 1) { r.advance(GameRunner.STEP) }
        assertTrue(r.retryReady)
        r.input.tapped = true
        r.advance(GameRunner.STEP)
        assertEquals(Status.PLAYING, g.status)
        assertEquals(0, g.steps)
    }

    @Test fun fxReachesHostAndShakeDecays() {
        val buzzes = mutableListOf<Int>()
        val g = CountingGame()
        val r = GameRunner(g, seedSource = { 1L }, haptics = { buzzes += it })
        g.fx.vibrate(30); g.fx.shake(5f)
        assertEquals(listOf(30), buzzes)
        assertEquals(5f, r.shake)
        repeat(60) { r.advance(GameRunner.STEP) }
        assertTrue(r.shake < 0.1f)
    }

    @Test fun gestureDetectsSwipeAndTap() {
        val i = InputState(); val t = GestureTracker(i)
        t.down(50f, 50f); t.move(80f, 52f); t.up(80f, 52f)
        assertEquals(1, i.swipeX); assertEquals(false, i.tapped)
        i.consumeEvents()
        t.down(50f, 50f); t.up(51f, 50f)
        assertTrue(i.tapped)
    }

    @Test fun catalogAvoidsImmediateRepeatAndSkipsClassics() {
        val c = GameCatalog(
            listOf("a", "b", "c").map { id -> GameInfo(id, id) { CountingGame() } } +
                GameInfo("old", "old", classic = true) { CountingGame() }
        )
        val rnd = Random(7)
        repeat(200) {
            val pick = c.pickRandom(rnd, excludeId = "b").id
            assertNotEquals("b", pick); assertNotEquals("old", pick)
        }
    }

    @Test fun screenStretchesAlongTheLongSide() {
        try {
            Screen.fit(1080f, 2340f) // 19.5:9 phone
            assertEquals(180f, Screen.W, 0.01f); assertEquals(390f, Screen.H, 0.01f)
            Screen.fit(2340f, 1080f) // the same phone in landscape
            assertEquals(320f, Screen.H, 0.01f); assertTrue(Screen.W > 690f)
        } finally {
            Screen.fit(Screen.MIN_W, Screen.MIN_H)
        }
    }

    @Test fun hslMatchesKnownColours() {
        assertEquals(0xFFFF0000.toInt(), hsl(0f, 100f, 50f))
        assertEquals(0xFF00FF00.toInt(), hsl(120f, 100f, 50f))
        assertEquals(0xFF0000FF.toInt(), hsl(-120f, 100f, 50f))
        assertEquals(0xFF808080.toInt(), hsl(200f, 0f, 50f))
    }

    @Test fun juiceParticlesExpire() {
        val j = Juice()
        j.burst(10f, 10f, Palette.GOLD, n = 20)
        assertEquals(20, j.particleCount)
        repeat(120) { j.animate(GameRunner.STEP) }
        assertEquals(0, j.particleCount)
    }
}
