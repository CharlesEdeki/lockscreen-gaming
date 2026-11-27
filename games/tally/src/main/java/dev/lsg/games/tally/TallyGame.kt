package dev.lsg.games.tally

import dev.lsg.engine.*
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * TALLY — number-path logic against the clock. Build a chain of neighbouring tiles (up/down/left/right)
 * whose digits add up to exactly the TARGET. Drag through tiles, or tap them one by one; drag back or
 * tap an earlier tile to shorten the chain. Hitting the target clears the chain (longer chains score
 * n squared) and adds time; going over costs a second. New tiles fall in from above. The clock speeds up as you go.
 */
class TallyGame : Game {
    override var score = 0; private set
    override var status = Status.PLAYING; private set
    override var fx: Fx = Fx.NONE

    class Tile(val v: Int) { var dy = 0f }

    private var rng = Random(0)
    var cols = 5; private set
    var rows = 6; private set
    var tiles = arrayOfNulls<Tile>(0); private set
    val sel = ArrayList<Int>()
    var target = 10; private set
    var timeLeft = 0f; private set
    var cleared = 0; private set
    private var wasTouching = false
    private var bust = 0f
    private var hitFlash = 0f
    private var juice = Juice()

    override fun reset(seed: Long) {
        rng = Random(seed)
        // Grid shape follows the screen at the start of a round.
        cols = clamp(((Screen.W - 16) / 34).roundToInt(), 5, 9)
        rows = clamp(((Screen.H - 130) / 34).toInt(), 5, 10)
        tiles = Array(cols * rows) { Tile(digit()) }
        sel.clear(); score = 0; cleared = 0; timeLeft = TIME0
        status = Status.PLAYING; juice = Juice(); wasTouching = false; bust = 0f; hitFlash = 0f
        newTarget()
    }

    private fun digit(): Int {
        var x = rng.nextFloat() * WEIGHTS.sum()
        for (d in 1..9) { x -= WEIGHTS[d]; if (x < 0) return d }
        return 9
    }

    private fun newTarget() {
        while (true) {
            repeat(40) {
                val hi = 12 + min(cleared, 10)
                val t = 10 + rng.nextInt(hi - 9)
                if (solvable(t)) { target = t; return }
            }
            // Nothing fits: reshuffle the board and try again.
            tiles = Array(cols * rows) { Tile(digit()) }
        }
    }

    fun value(i: Int) = tiles[i]?.v ?: 0

    /** Is there any chain of 2..7 neighbouring tiles summing to t? */
    fun solvable(t: Int): Boolean {
        val used = BooleanArray(tiles.size)
        fun dfs(i: Int, sum: Int, len: Int): Boolean {
            if (sum == t && len >= 2) return true
            if (sum >= t || len >= 7) return false
            used[i] = true
            for (j in neighbours(i)) if (!used[j] && dfs(j, sum + value(j), len + 1)) { used[i] = false; return true }
            used[i] = false
            return false
        }
        for (i in tiles.indices) if (dfs(i, value(i), 1)) return true
        return false
    }

    fun neighbours(i: Int): List<Int> {
        val x = i % cols
        val y = i / cols
        val out = ArrayList<Int>(4)
        if (x > 0) out += i - 1
        if (x < cols - 1) out += i + 1
        if (y > 0) out += i - cols
        if (y < rows - 1) out += i + cols
        return out
    }

    private fun adjacent(a: Int, b: Int) = b in neighbours(a)
    val sum get() = sel.sumOf { value(it) }

    class Layout(val cs: Float, val ox: Float, val oy: Float)
    fun layout(): Layout {
        val top = 100f
        val cs = minOf((Screen.W - 16) / cols, (Screen.H - top - 20) / rows, 42f)
        return Layout(cs, (Screen.W - cs * cols) / 2, top + (Screen.H - top - 20 - cs * rows) / 2)
    }

    /** Tile under (x, y); [inner] < 1 shrinks the hit area so diagonal drags don't clip corners. */
    private fun cellAt(x: Float, y: Float, inner: Float): Int {
        val l = layout()
        val fx = (x - l.ox) / l.cs
        val fy = (y - l.oy) / l.cs
        val cx = floor(fx).toInt()
        val cy = floor(fy).toInt()
        if (cx !in 0 until cols || cy !in 0 until rows) return -1
        val m = (1 - inner) / 2
        if (fx - cx < m || fx - cx > 1 - m || fy - cy < m || fy - cy > 1 - m) return -1
        return cy * cols + cx
    }

    override fun step(dt: Float, input: InputState) {
        timeLeft -= dt * (1 + cleared * 0.025f) // the clock speeds up as you progress
        if (timeLeft <= 0f) { timeLeft = 0f; status = Status.OVER; fx.vibrate(80); fx.shake(3f); return }

        val down = input.touching && !wasTouching
        val held = input.touching && wasTouching
        wasTouching = input.touching
        if (down) {
            val t = cellAt(input.x, input.y, 1f)
            if (t < 0) return
            press(t)
        } else if (held) {
            val t = cellAt(input.x, input.y, 0.72f)
            val last = sel.lastOrNull() ?: return
            if (t < 0 || t == last) return
            if (sel.size >= 2 && t == sel[sel.size - 2]) sel.removeAt(sel.size - 1) // dragged back
            else if (t !in sel && adjacent(last, t)) sel += t
            else return
            changed()
        }
    }

    /** A touch landing on tile [t] (also used by tests). */
    fun press(t: Int) {
        val at = sel.indexOf(t)
        val last = sel.lastOrNull()
        when {
            at >= 0 -> while (sel.size > at + 1) sel.removeAt(sel.size - 1) // shorten back to that tile
            last != null && adjacent(last, t) -> sel += t
            else -> { sel.clear(); sel += t }
        }
        changed()
    }

    private fun changed() {
        val s = sum
        if (s == target && sel.size >= 2) return clearChain()
        if (s > target) {
            val l = layout()
            val last = sel.last()
            juice.float("TOO MUCH  -1s", l.ox + (last % cols + 0.5f) * l.cs, l.oy + (last / cols) * l.cs, Palette.WARN, 9f)
            sel.clear(); timeLeft -= 1f; bust = 1f
            fx.vibrate(35); fx.shake(2f)
            return
        }
        fx.vibrate(4)
    }

    private fun clearChain() {
        val l = layout()
        val n = sel.size
        val pts = n * n
        score += pts; timeLeft += 0.8f + n * 0.5f; cleared++; hitFlash = 1f
        for (i in sel) {
            juice.burst(l.ox + (i % cols + 0.5f) * l.cs, l.oy + (i / cols + 0.5f) * l.cs, hsl(40f + value(i) * 25f, 85f, 65f), 8, 70f, 2.5f)
            tiles[i] = null
        }
        val last = sel[n - 1]
        juice.float(if (n >= 4) "$n CHAIN +$pts" else "+$pts", l.ox + (last % cols + 0.5f) * l.cs, l.oy + (last / cols) * l.cs - 4, Palette.GOLD, 10f + min(n, 5))
        sel.clear()
        // Gravity: compact each column downward, refill from the top.
        for (x in 0 until cols) {
            val col = ArrayList<Pair<Tile, Int>>()
            for (y in rows - 1 downTo 0) tiles[y * cols + x]?.let { col += it to y }
            var k = 0
            for (y in rows - 1 downTo 0) {
                if (k < col.size) {
                    val (t, from) = col[k]
                    t.dy -= (y - from).toFloat()
                    tiles[y * cols + x] = t
                } else {
                    tiles[y * cols + x] = Tile(digit()).also { it.dy = -(rows - col.size) - 0.5f } // falls in from above
                }
                k++
            }
        }
        fx.vibrate(15 + n * 5); fx.shake(1 + n * 0.4f)
        newTarget()
    }

    override fun animate(dt: Float) {
        juice.animate(dt)
        bust = max(0f, bust - dt * 3)
        hitFlash = max(0f, hitFlash - dt * 3)
        for (t in tiles) if (t != null && t.dy < 0f) t.dy = min(0f, t.dy + dt * 9)
    }

    override fun render(c: Canvas2D) {
        c.clear(0xFF120E1C.toInt())
        val l = layout()
        val cs = l.cs
        val s = sum

        // Target and running sum.
        c.text("TARGET", Screen.W / 2 - 30, 70f, 7f, Palette.FG, Align.CENTER, 0.6f)
        c.text(target.toString(), Screen.W / 2 - 30, 84f, 18f, Palette.GOLD)
        c.text("CHAIN", Screen.W / 2 + 30, 70f, 7f, Palette.FG, Align.CENTER, 0.6f)
        c.text(if (sel.isNotEmpty()) s.toString() else "-", Screen.W / 2 + 30 + (if (bust > 0f) sin(bust * 40) * 3 else 0f), 84f, 18f,
            when { bust > 0f -> Palette.WARN; s == 0 -> 0xFF555A70.toInt(); else -> Palette.FG })

        // Clock bar.
        val frac = clamp(timeLeft / CLOCK_MAX, 0f, 1f)
        val low = timeLeft < 6f
        c.rect(12f, 56f, Screen.W - 24, 3f, Palette.DIM)
        c.rect(12f, 56f, (Screen.W - 24) * frac, 3f, if (low) Palette.WARN else Palette.ACCENT, if (low) 0.6f + 0.4f * sin(timeLeft * 12) else 1f)

        // Chain line under the tiles.
        for (k in 1 until sel.size) {
            val a = sel[k - 1]
            val b = sel[k]
            c.line(l.ox + (a % cols + 0.5f) * cs, l.oy + (a / cols + 0.5f) * cs, l.ox + (b % cols + 0.5f) * cs, l.oy + (b / cols + 0.5f) * cs, Palette.GOLD, 0.5f, cs * 0.3f)
        }

        for (i in tiles.indices) {
            val t = tiles[i] ?: continue
            val x = l.ox + (i % cols) * cs
            val y = l.oy + (i / cols + t.dy) * cs
            if (y + cs < l.oy - 2) continue
            val on = i in sel
            val pad = cs * 0.08f
            val hue = 200f + t.v * 18f
            c.rect(x + pad, y + pad, cs - pad * 2, cs - pad * 2, if (on) Palette.GOLD else hsl(hue, 35f, 22f + t.v * 1.5f))
            c.rect(x + pad, y + cs - pad - 2, cs - pad * 2, 2f, Palette.BLACK, if (on) 0.15f else 0.3f)
            c.text(t.v.toString(), x + cs / 2, y + cs / 2 + 0.5f, cs * 0.5f, if (on) 0xFF1A1200.toInt() else hsl(hue, 70f, 85f))
        }
        if (hitFlash > 0f) c.rect(l.ox, l.oy, cs * cols, cs * rows, Palette.GOLD, hitFlash * 0.12f)
        juice.render(c)
    }

    companion object {
        const val TIME0 = 45f
        const val CLOCK_MAX = 60f
        /** How common each digit is (small ones more so). Index 0 unused. */
        private val WEIGHTS = intArrayOf(0, 14, 14, 13, 12, 12, 10, 9, 8, 8)
        val info = GameInfo("tally", "Tally", "Chain neighbours that add up to the target.") { TallyGame() }
    }
}
