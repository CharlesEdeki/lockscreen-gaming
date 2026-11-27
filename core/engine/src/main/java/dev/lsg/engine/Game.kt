package dev.lsg.engine

/**
 * The game area adapts to the device: it is always at least [MIN_W] x [MIN_H] units and stretches
 * along whichever side has room (taller on tall phones, wider on tablets and in landscape).
 * Games must read [W] / [H] every frame rather than caching them: they change when the device rotates.
 */
object Screen {
    const val MIN_W = 180f
    const val MIN_H = 320f
    var W = MIN_W; private set
    var H = MIN_H; private set

    /** Sizes the game area for a surface of [pxW] x [pxH] pixels; returns pixels per unit. */
    fun fit(pxW: Float, pxH: Float): Float {
        val scale = minOf(pxW / MIN_W, pxH / MIN_H)
        W = pxW / scale; H = pxH / scale
        return scale
    }
}

enum class Align { LEFT, CENTER, RIGHT }

/**
 * Platform-agnostic drawing surface. Games never touch Android types, so they unit-test on the JVM.
 * Colours are ARGB ints; [alpha] multiplies the colour's own alpha.
 */
interface Canvas2D {
    fun clear(color: Int)
    fun rect(x: Float, y: Float, w: Float, h: Float, color: Int, alpha: Float = 1f)
    fun circle(x: Float, y: Float, r: Float, color: Int, alpha: Float = 1f)
    fun ring(x: Float, y: Float, r: Float, color: Int, alpha: Float = 1f, width: Float = 1f)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, alpha: Float = 1f, width: Float = 1f)
    /** Filled polygon from a flat [x0, y0, x1, y1, ...] array. */
    fun poly(pts: FloatArray, color: Int, alpha: Float = 1f)
    /** Bold monospace text, vertically centred on [y]. */
    fun text(s: String, x: Float, y: Float, size: Float, color: Int, align: Align = Align.CENTER, alpha: Float = 1f)
    /** Draw in a local frame: origin at (x, y), rotated by [angle] radians, scaled by [scale]. Pair with [pop]. */
    fun push(x: Float, y: Float, angle: Float = 0f, scale: Float = 1f)
    fun pop()
}

/** Game feel hooks the host provides: screen shake and haptics. */
interface Fx {
    fun shake(px: Float)
    fun vibrate(ms: Int)

    companion object {
        val NONE: Fx = object : Fx {
            override fun shake(px: Float) {}
            override fun vibrate(ms: Int) {}
        }
    }
}

enum class Status { PLAYING, OVER }

/** One-shot events (tap/swipe) are cleared by [GameRunner] after every fixed step. */
class InputState {
    var touching = false
    var x = Screen.W / 2
    var y = Screen.H / 2
    var tapped = false
    var swipeX = 0 // -1, 0, 1
    var swipeY = 0 // -1 (up), 0, 1 (down)

    fun consumeEvents() {
        tapped = false; swipeX = 0; swipeY = 0
    }
}

/** A game is a deterministic state machine: same seed + same inputs => same result (cosmetics aside). */
interface Game {
    val score: Int
    val status: Status
    /** Set by [GameRunner]; games call it for shake and haptics. */
    var fx: Fx
    fun reset(seed: Long)
    fun step(dt: Float, input: InputState)
    fun render(c: Canvas2D)
    /** Runs every fixed step, even before the start and after game over: particles, cameras, debris. */
    fun animate(dt: Float) {}
    /** The game area changed size (device rotated). Re-centre layouts here if needed. */
    fun resize() {}
}

object Palette {
    const val BG = 0xFF0B0F1A.toInt()
    const val FG = 0xFFE8EEF9.toInt()
    const val ACCENT = 0xFF39D98A.toInt()
    const val WARN = 0xFFFF5C7A.toInt()
    const val GOLD = 0xFFFFC857.toInt()
    const val DIM = 0xFF2A3350.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()
    const val BLACK = 0xFF000000.toInt()
}
