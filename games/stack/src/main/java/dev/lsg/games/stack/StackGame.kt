package dev.lsg.games.stack

import dev.lsg.engine.*
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * STACK — one-tap timing. A slab slides back and forth over the tower; tap to drop it.
 * Whatever hangs over the edge is sliced off and falls, so the tower narrows.
 * Land within [PERFECT] units of the slab below for a perfect: no slice, bonus point, and from the
 * third perfect in a row the slab grows back a little. Miss the tower entirely and it's over.
 */
class StackGame : Game {
    override var score = 0; private set
    override var status = Status.PLAYING; private set
    override var fx: Fx = Fx.NONE

    class Slab(var x: Float, val w: Float)
    private class Debris(var x: Float, var y: Float, val w: Float, var vx: Float, var vy: Float, val hue: Float)

    val tower = ArrayList<Slab>()
    /** The slab sliding above the tower. */
    var curX = 0f; private set
    var curW = 0f; private set
    private var dir = 1
    private var lo = 0f
    private var hi = 0f
    private var cx = 0f
    var combo = 0; private set
    private var camY = 0f
    private var flash = 0f
    private var hue0 = 0f
    private val debris = ArrayList<Debris>()
    private var juice = Juice()

    val speed get() = min(70f + tower.size * 3.5f, 185f)
    private fun hue(i: Int) = hue0 + i * 9f
    private val baseY get() = Screen.H - 20f
    private fun topY(i: Int) = baseY - (i + 1) * H

    override fun reset(seed: Long) {
        val rng = Random(seed)
        hue0 = rng.nextInt(360).toFloat()
        cx = Screen.W / 2
        tower.clear(); tower += Slab(cx - START_W / 2, START_W)
        score = 0; combo = 0; camY = 0f; flash = 0f
        debris.clear(); juice = Juice()
        status = Status.PLAYING
        spawn()
    }

    /** Device rotated or resized: keep the tower centred. */
    override fun resize() {
        val dx = Screen.W / 2 - cx
        cx = Screen.W / 2
        for (t in tower) t.x += dx
        for (d in debris) d.x += dx
        curX += dx; lo += dx; hi += dx
    }

    private fun spawn() {
        val top = tower.last()
        val fromLeft = tower.size % 2 == 0
        // Slide across a 228-unit band centred on the screen (the full width on a 180-wide phone, plus overshoot).
        lo = cx - 114f; hi = cx + 114f - top.w
        curW = top.w
        curX = if (fromLeft) lo else hi
        dir = if (fromLeft) 1 else -1
    }

    override fun step(dt: Float, input: InputState) {
        curX += dir * speed * dt
        if (curX > hi) { curX = hi; dir = -1 }
        if (curX < lo) { curX = lo; dir = 1 }
        if (input.tapped) drop()
    }

    private fun drop() {
        val top = tower.last()
        val i = tower.size
        val y = topY(i)
        val left = max(curX, top.x)
        val right = min(curX + curW, top.x + top.w)
        val overlap = right - left

        if (overlap <= 0f) {
            debris += Debris(curX, y, curW, dir * 40f, -20f, hue(i))
            status = Status.OVER
            fx.shake(5f); fx.vibrate(70)
            return
        }

        if (abs(curX - top.x) <= PERFECT) {
            combo++
            var w = top.w
            var x = top.x
            if (combo >= 3) { w = min(START_W, w + GROW); x = top.x - (w - top.w) / 2 }
            tower += Slab(x, w)
            score += 2
            flash = 1f
            juice.burst(x + w / 2, y + H / 2, Palette.GOLD, 10 + combo * 4, 70f + combo * 10, 2.5f)
            juice.float(if (combo > 1) "PERFECT x$combo" else "PERFECT", Screen.W / 2, y - 10, Palette.GOLD, 11f)
            fx.vibrate(12 + min(combo, 5) * 4)
        } else {
            combo = 0
            tower += Slab(left, overlap)
            score += 1
            // The sliced-off part falls away.
            val fromLeft = curX < top.x
            debris += Debris(if (fromLeft) curX else right, y, curW - overlap, (if (fromLeft) -1 else 1) * 35f, -30f, hue(i))
            juice.burst(if (fromLeft) left else right, y + H / 2, hsl(hue(i), 70f, 75f), 6, 50f, 2f)
            fx.vibrate(8); fx.shake(1.2f)
        }
        spawn()
    }

    override fun animate(dt: Float) {
        juice.animate(dt)
        flash = max(0f, flash - dt * 3)
        for (d in debris) { d.vy += 700f * dt; d.x += d.vx * dt; d.y += d.vy * dt }
        debris.removeAll { it.y - camY > Screen.H + 80 }
        // Keep the slab being placed around 40% down the screen.
        val target = min(0f, topY(tower.size) - Screen.H * 0.38f)
        camY += (target - camY) * min(1f, dt * 5)
    }

    override fun render(c: Canvas2D) {
        val n = tower.size
        val oy = -camY
        c.clear(hsl(hue(n), 35f, 9f))
        // Soft glow band behind the top of the tower.
        for (k in 0 until 4) c.rect(0f, topY(n) + oy - 50 + k * 12, Screen.W, 140f - k * 24, hsl(hue(n), 50f, 20f), 0.1f)

        fun slab(x: Float, top: Float, w: Float, hue: Float, alpha: Float = 1f) {
            c.rect(x, top, w, H, hsl(hue, 65f, 60f), alpha)
            c.rect(x, top + H - 3, w, 3f, hsl(hue, 55f, 42f), alpha)
            c.rect(x, top, w, 1f, hsl(hue, 80f, 80f), alpha * 0.8f)
        }
        for (i in 0 until n) {
            val top = topY(i) + oy
            if (top > Screen.H) continue
            if (i == 0) c.rect(tower[0].x, top, tower[0].w, Screen.H, hsl(hue(0), 40f, 30f))
            slab(tower[i].x, top, tower[i].w, hue(i))
        }
        if (flash > 0f) {
            val t = tower[n - 1]
            c.rect(t.x - 2, topY(n - 1) + oy - 2, t.w + 4, H + 4, Palette.WHITE, flash * 0.6f)
        }
        if (status == Status.PLAYING) slab(curX, topY(n) + oy, curW, hue(n))
        for (d in debris) slab(d.x, d.y + oy, d.w, d.hue, 0.9f)
        juice.render(c, 0f, oy)
    }

    companion object {
        const val H = 14f          // slab height
        const val START_W = 96f
        const val PERFECT = 3f     // tolerance for a perfect drop
        const val GROW = 6f        // width regained per perfect from the 3rd in a row
        val info = GameInfo("stack", "Stack", "Tap to drop. Line it up perfectly.") { StackGame() }
    }
}
