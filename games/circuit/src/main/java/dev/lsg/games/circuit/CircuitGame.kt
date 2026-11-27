package dev.lsg.games.circuit

import dev.lsg.engine.*
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * CIRCUIT — rotation logic puzzle against the clock. Tap a tile to turn it a quarter clockwise.
 * Connect every tile to the power source (gold) so all lamps light up. Each solved board adds time
 * and the next board is bigger. The clock running out ends the round.
 * Boards are random spanning trees, so there is always a solution; any arrangement that powers every
 * tile counts.
 */
class CircuitGame : Game {
    override var score = 0; private set
    override var status = Status.PLAYING; private set
    override var fx: Fx = Fx.NONE

    private var rng = Random(0)
    var level = 0; private set
    var timeLeft = 0f; private set
    var cols = 0; private set
    var rows = 0; private set
    /** The intended solution and the current tile connections, as N/E/S/W bitmasks. */
    var sol = IntArray(0); private set
    var mask = IntArray(0); private set
    var source = 0; private set
    var powered = BooleanArray(0); private set
    private var anim = FloatArray(0)
    var solvedT = 0f; private set
    private var flash = 0f
    private var litBefore = 0
    private var juice = Juice()

    override fun reset(seed: Long) {
        rng = Random(seed)
        level = 0; score = 0; timeLeft = TIME0
        status = Status.PLAYING; juice = Juice(); solvedT = 0f; flash = 0f
        newBoard()
    }

    private fun newBoard() {
        level++
        // Aim for a cell count that grows with the level, shaped to the screen's free area.
        val target = min(12 + level * 4, 42)
        val aw = Screen.W - 16
        val ah = Screen.H - 120
        cols = clamp(sqrt(target * aw / ah).roundToInt(), 3, 9)
        rows = clamp((target.toFloat() / cols).roundToInt(), 3, 11)
        val n = cols * rows

        // Random Prim's: spanning tree from the source, which favours branchy (more interesting) tiles.
        sol = IntArray(n)
        source = (rows / 2) * cols + cols / 2
        val inTree = BooleanArray(n)
        val frontier = ArrayList<IntArray>() // [from, to, dir]
        fun addEdges(i: Int) {
            val x = i % cols
            val y = i / cols
            for ((d, dx, dy) in DIRS) {
                val nx = x + dx
                val ny = y + dy
                if (nx in 0 until cols && ny in 0 until rows) frontier += intArrayOf(i, ny * cols + nx, d)
            }
        }
        inTree[source] = true; addEdges(source)
        while (frontier.isNotEmpty()) {
            val (a, b, d) = frontier.removeAt(rng.nextInt(frontier.size))
            if (inTree[b]) continue
            inTree[b] = true; sol[a] = sol[a] or d; sol[b] = sol[b] or opp(d); addEdges(b)
        }

        // Scramble rotations (and make sure it isn't already solved).
        mask = IntArray(n) { i -> var v = sol[i]; repeat(rng.nextInt(4)) { v = rotCW(v) }; v }
        anim = FloatArray(n)
        updatePower()
        var guard = 0
        while (powered.all { it } && guard++ < 50) {
            val i = rng.nextInt(n)
            if (mask[i] != 15 && mask[i] != 5 && mask[i] != 10) mask[i] = rotCW(mask[i])
            updatePower()
        }
        litBefore = powered.count { it }
    }

    private fun updatePower() {
        val n = cols * rows
        val on = BooleanArray(n)
        val stack = ArrayDeque<Int>()
        on[source] = true; stack.addLast(source)
        while (stack.isNotEmpty()) {
            val i = stack.removeLast()
            val x = i % cols
            val y = i / cols
            for ((d, dx, dy) in DIRS) {
                val nx = x + dx
                val ny = y + dy
                if (nx !in 0 until cols || ny !in 0 until rows) continue
                val j = ny * cols + nx
                if (on[j]) continue
                if ((mask[i] and d) != 0 && (mask[j] and opp(d)) != 0) { on[j] = true; stack.addLast(j) }
            }
        }
        powered = on
    }

    class Layout(val cs: Float, val ox: Float, val oy: Float)

    /** Board geometry for the current screen. */
    fun layout(): Layout {
        val top = 84f
        val cs = minOf((Screen.W - 16) / cols, (Screen.H - top - 24) / rows, 58f)
        return Layout(cs, (Screen.W - cs * cols) / 2, top + (Screen.H - top - 24 - cs * rows) / 2)
    }

    /** Turns tile [i] a quarter clockwise, as a tap would. */
    fun rotate(i: Int) {
        mask[i] = rotCW(mask[i])
        anim[i] -= (Math.PI / 2).toFloat()
        updatePower()
        val lit = powered.count { it }
        fx.vibrate(if (lit > litBefore) 12 else 4)
        litBefore = lit
        if (powered.all { it }) solved()
    }

    override fun step(dt: Float, input: InputState) {
        if (solvedT > 0f) {
            solvedT -= dt
            if (solvedT <= 0f) newBoard()
            return
        }
        timeLeft -= dt
        if (timeLeft <= 0f) {
            timeLeft = 0f; status = Status.OVER
            fx.vibrate(80); fx.shake(3f)
            return
        }
        if (!input.tapped) return
        val l = layout()
        val cx = kotlin.math.floor((input.x - l.ox) / l.cs).toInt()
        val cy = kotlin.math.floor((input.y - l.oy) / l.cs).toInt()
        if (cx !in 0 until cols || cy !in 0 until rows) return
        rotate(cy * cols + cx)
    }

    private fun solved() {
        val l = layout()
        val n = cols * rows
        val gained = 10 + n / 2
        val bonus = 8 + n / 4
        score += gained; timeLeft += bonus
        solvedT = 0.9f; flash = 1f
        for (k in 0 until n) if (Integer.bitCount(sol[k]) == 1 && k != source) {
            juice.burst(l.ox + (k % cols + 0.5f) * l.cs, l.oy + (k / cols + 0.5f) * l.cs, Palette.GOLD, 8, 60f, 2f)
        }
        juice.float("SOLVED +$gained", Screen.W / 2, l.oy - 4, Palette.GOLD, 12f)
        juice.float("+${bonus}s", Screen.W / 2, l.oy + 12, Palette.ACCENT, 10f)
        fx.vibrate(40); fx.shake(2f)
    }

    override fun animate(dt: Float) {
        juice.animate(dt)
        flash = max(0f, flash - dt * 2)
        val k = min(1f, dt * 18)
        for (i in anim.indices) anim[i] *= (1 - k)
    }

    override fun render(c: Canvas2D) {
        c.clear(0xFF0A0F1E.toInt())
        val l = layout()
        val cs = l.cs

        // Clock bar.
        val frac = clamp(timeLeft / CLOCK_MAX, 0f, 1f)
        val low = timeLeft < 8f
        c.rect(12f, 66f, Screen.W - 24, 4f, Palette.DIM)
        c.rect(12f, 66f, (Screen.W - 24) * frac, 4f, if (low) Palette.WARN else Palette.ACCENT, if (low) 0.6f + 0.4f * sin(timeLeft * 12) else 1f)
        c.text("BOARD $level", 12f, 77f, 7f, Palette.FG, Align.LEFT, 0.6f)
        c.text("${ceil(timeLeft).toInt()}s", Screen.W - 12, 77f, 7f, Palette.FG, Align.RIGHT, 0.6f)

        val pipeW = max(3f, cs * 0.2f)
        for (i in mask.indices) {
            val x = l.ox + (i % cols) * cs
            val y = l.oy + (i / cols) * cs
            val on = powered[i]
            c.rect(x + 1, y + 1, cs - 2, cs - 2, if (on) 0xFF13233A.toInt() else 0xFF141A2E.toInt())
            c.push(x + cs / 2, y + cs / 2, anim[i])
            val col = if (on) Palette.ACCENT else PIPE_OFF
            val m = mask[i]
            if (m and N != 0) c.rect(-pipeW / 2, -cs / 2, pipeW, cs / 2 + pipeW / 2, col)
            if (m and S != 0) c.rect(-pipeW / 2, -pipeW / 2, pipeW, cs / 2 + pipeW / 2, col)
            if (m and E != 0) c.rect(-pipeW / 2, -pipeW / 2, cs / 2 + pipeW / 2, pipeW, col)
            if (m and W != 0) c.rect(-cs / 2, -pipeW / 2, cs / 2 + pipeW / 2, pipeW, col)
            if (on) { // glow along the pipes
                if (m and N != 0) c.rect(-pipeW, -cs / 2, pipeW * 2, cs / 2, col, 0.15f)
                if (m and S != 0) c.rect(-pipeW, 0f, pipeW * 2, cs / 2, col, 0.15f)
                if (m and E != 0) c.rect(0f, -pipeW, cs / 2, pipeW * 2, col, 0.15f)
                if (m and W != 0) c.rect(-cs / 2, -pipeW, cs / 2, pipeW * 2, col, 0.15f)
            }
            c.pop()
            val cxp = x + cs / 2
            val cyp = y + cs / 2
            when {
                i == source -> { c.circle(cxp, cyp, cs * 0.3f, Palette.GOLD, 0.25f); c.circle(cxp, cyp, cs * 0.22f, Palette.GOLD) }
                Integer.bitCount(sol[i]) == 1 -> {
                    if (on) c.circle(cxp, cyp, cs * 0.32f, Palette.GOLD, 0.25f)
                    c.circle(cxp, cyp, cs * 0.2f, if (on) LAMP_ON else LAMP_OFF)
                    c.ring(cxp, cyp, cs * 0.2f, if (on) Palette.GOLD else LAMP_RIM, 1f, 1f)
                }
                else -> c.circle(cxp, cyp, pipeW * 0.75f, if (on) Palette.ACCENT else PIPE_OFF)
            }
        }
        if (flash > 0f) c.rect(l.ox, l.oy, cs * cols, cs * rows, Palette.WHITE, flash * 0.25f)
        juice.render(c)
    }

    companion object {
        const val TIME0 = 60f     // seconds on the clock at the start
        const val CLOCK_MAX = 90f // the timer bar's full scale
        const val N = 1; const val E = 2; const val S = 4; const val W = 8
        private val DIRS = listOf(Triple(N, 0, -1), Triple(E, 1, 0), Triple(S, 0, 1), Triple(W, -1, 0))
        fun opp(d: Int) = when (d) { N -> S; E -> W; S -> N; else -> E }
        fun rotCW(m: Int) = ((m shl 1) or (m shr 3)) and 15
        private const val PIPE_OFF = 0xFF3A4563.toInt()
        private const val LAMP_ON = 0xFFFFE29A.toInt()
        private const val LAMP_OFF = 0xFF2B3350.toInt()
        private const val LAMP_RIM = 0xFF4A5578.toInt()
        val info = GameInfo("circuit", "Circuit", "Tap tiles to turn them. Light every lamp.") { CircuitGame() }
    }
}
