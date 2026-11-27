package dev.lsg.engine

import kotlin.math.max

/**
 * Fixed-timestep driver: render rate can vary, simulation always advances in [STEP] slices.
 *
 * - A new runner starts [waiting]: the game is frozen until the first touch, tap or swipe, so a game
 *   shown on screen wake never runs (and ends) before the player has their thumb on it. A starting
 *   swipe reaches the game (Snake turns on it), but the tap that ends the starting touch does not, so
 *   one-tap games don't fire on the start tap.
 * - After game over, taps are ignored for [RETRY_DELAY] so frantic tapping doesn't skip the result.
 * - [Game.animate] runs every step, even while waiting or over.
 * - Games' [Fx] calls land here: shake is exposed as [shake] for the host to apply; haptics go to [haptics].
 */
class GameRunner(
    val game: Game,
    val input: InputState = InputState(),
    private val seedSource: () -> Long = { System.nanoTime() },
    private val haptics: (Int) -> Unit = {},
) {
    private var accumulator = 0f
    private var startTouch = false

    /** True until the player first touches the screen; the game does not step while waiting. */
    var waiting = true
        private set
    /** Seconds since the game ended (0 while playing). */
    var overTime = 0f
        private set
    /** Current screen-shake amplitude in game units; decays every step. */
    var shake = 0f
        private set
    var seed = 0L
        private set

    val retryReady get() = game.status == Status.OVER && overTime >= RETRY_DELAY

    init {
        game.fx = object : Fx {
            override fun shake(px: Float) { shake = max(shake, px) }
            override fun vibrate(ms: Int) = haptics(ms)
        }
        reset()
    }

    private fun reset() {
        seed = seedSource()
        game.reset(seed)
        overTime = 0f
    }

    fun advance(frameSeconds: Float) {
        accumulator += frameSeconds.coerceIn(0f, MAX_FRAME)
        var steps = 0
        while (accumulator >= STEP && steps < MAX_STEPS) {
            if (waiting && (input.touching || input.tapped || input.swipeX != 0 || input.swipeY != 0)) {
                waiting = false
                startTouch = input.touching
                input.tapped = false
            }
            if (startTouch) {
                input.tapped = false
                if (!input.touching) startTouch = false
            }

            game.animate(STEP)
            if (waiting) {
                // Frozen: drop the step so no backlog builds up behind the start screen.
            } else if (game.status == Status.OVER) {
                overTime += STEP
                if (input.tapped && overTime >= RETRY_DELAY) reset()
            } else {
                game.step(STEP, input)
            }

            shake *= 0.86f
            input.consumeEvents()
            accumulator -= STEP
            steps++
        }
        if (steps == MAX_STEPS) accumulator = 0f // drop backlog instead of spiralling
    }

    fun render(c: Canvas2D) = game.render(c)

    companion object {
        const val STEP = 1f / 60f
        const val MAX_FRAME = 0.1f
        const val MAX_STEPS = 6
        const val RETRY_DELAY = 0.6f
    }
}
