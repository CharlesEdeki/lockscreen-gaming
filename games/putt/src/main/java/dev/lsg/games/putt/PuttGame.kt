package dev.lsg.games.putt

import dev.lsg.engine.*
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * PUTT — slingshot mini-golf. Touch anywhere, pull back and let go: the ball flies the opposite way,
 * harder the further you pull (a dotted line previews it). Walls bounce, sand slows, and from hole 4 one
 * wall slides. Hit the cup gently or it lips out.
 * You start with 10 strokes. Sinking it earns strokes back: +3 for a hole in one, +2 in two, +1 in three.
 * Out of strokes = game over.
 */
class PuttGame : Game {
    override var score = 0; private set
    override var status = Status.PLAYING; private set
    override var fx: Fx = Fx.NONE

    class Wall(var x: Float, val y: Float, val w: Float, val h: Float, val moving: Boolean, val speed: Float, val phase: Float)
    class Sand(val x: Float, val y: Float, val w: Float, val h: Float)
    private class Aim(val sx: Float, val sy: Float, var x: Float, var y: Float)

    private var rng = Random(0)
    var hole = 0; private set
    var strokes = 0; private set
    var shots = 0; private set
    var ballX = 0f; private set
    var ballY = 0f; private set
    var vx = 0f; private set
    var vy = 0f; private set
    var cupX = 0f; private set
    var cupY = 0f; private set
    val walls = ArrayList<Wall>()
    val sand = ArrayList<Sand>()
    var sinkT = 0f; private set
    var sunk = false; private set
    private var lipped = false
    private var aim: Aim? = null
    private var wasTouching = false
    private var t = 0f
    private var juice = Juice()

    val moving get() = vx != 0f || vy != 0f

    override fun reset(seed: Long) {
        rng = Random(seed)
        score = 0; hole = 0; strokes = START_STROKES
        status = Status.PLAYING; juice = Juice(); aim = null; wasTouching = false; t = 0f
        newHole()
    }

    private fun newHole() {
        val w = Screen.W
        val h = Screen.H
        hole++; shots = 0; sinkT = 0f; sunk = false; lipped = false
        ballX = w / 2 + rng.range(-w * 0.25f, w * 0.25f); ballY = h - 45f; vx = 0f; vy = 0f
        cupX = rng.range(28f, w - 28f); cupY = rng.range(95f, max(110f, h * 0.38f))
        walls.clear(); sand.clear()
        val n = min(1 + (hole / 1.5f).toInt(), 4)
        val gapTop = cupY + 24
        val gapBot = ballY - 26
        for (k in 0 until n) {
            val y = gapTop + (gapBot - gapTop) * (k + 0.5f) / n + rng.range(-8f, 8f)
            val ww = rng.range(w * 0.3f, w * 0.6f)
            val x = if (rng.nextFloat() < 0.5f) rng.range(0f, w * 0.15f) else w - ww - rng.range(0f, w * 0.15f)
            walls += Wall(x, y, ww, 6f, hole >= 4 && k == 0, rng.range(0.8f, 1.4f), rng.range(0f, TAU))
        }
        if (hole >= 2 && rng.nextFloat() < 0.7f) {
            val sw = rng.range(30f, 60f)
            val sh = rng.range(18f, 34f)
            sand += Sand(rng.range(10f, w - sw - 10f), rng.range(gapTop, gapBot - sh), sw, sh)
        }
    }

    override fun step(dt: Float, input: InputState) {
        t += dt
        for (wl in walls) if (wl.moving) wl.x = (Screen.W - wl.w) / 2 + sin(t * wl.speed + wl.phase) * (Screen.W - wl.w) / 2

        if (sinkT > 0f) {
            sinkT -= dt
            if (sinkT <= 0f) newHole()
            wasTouching = input.touching
            return
        }

        if (moving) roll(dt) else handleAim(input)
        wasTouching = input.touching

        if (!moving && !sunk && strokes <= 0) {
            status = Status.OVER; fx.vibrate(80); fx.shake(3f)
        }
    }

    private fun handleAim(input: InputState) {
        if (input.touching && !wasTouching) aim = Aim(input.x, input.y, input.x, input.y)
        val a = aim ?: return
        if (input.touching) { a.x = input.x; a.y = input.y; return }
        aim = null
        val dx = a.sx - a.x
        val dy = a.sy - a.y
        val len = hypot(dx, dy)
        if (len < 8f) return // a tap or a tiny drag is a cancel, not a shot
        shoot(dx / len, dy / len, min(len * PULL, MAX_POWER))
    }

    /** Launch the ball along unit vector (ux, uy) at [power] units/s, as a release would. */
    fun shoot(ux: Float, uy: Float, power: Float) {
        vx = ux * power; vy = uy * power
        strokes--; shots++
        juice.burst(ballX, ballY, Palette.WHITE, 5, 40f, 1.5f, 0.3f)
        fx.vibrate(8 + (power / 40).roundToInt())
    }

    private fun roll(dt: Float) {
        val sub = 4
        val h = dt / sub
        repeat(sub) {
            ballX += vx * h; ballY += vy * h
            if (ballX < R) { ballX = R; vx = abs(vx) * 0.8f; tick() }
            if (ballX > Screen.W - R) { ballX = Screen.W - R; vx = -abs(vx) * 0.8f; tick() }
            if (ballY < R + 52) { ballY = R + 52; vy = abs(vy) * 0.8f; tick() }
            if (ballY > Screen.H - R) { ballY = Screen.H - R; vy = -abs(vy) * 0.8f; tick() }
            for (wl in walls) collide(wl)

            val d = hypot(ballX - cupX, ballY - cupY)
            val speed = hypot(vx, vy)
            if (d < CUP * 2.2f && speed < 140f) { // the cup's slope pulls slow balls in
                vx += (cupX - ballX) * 9 * h; vy += (cupY - ballY) * 9 * h
            }
            if (d < CUP - 1) {
                if (speed < MAX_SINK_SPEED) { sink(); return }
                // Too fast: lips out with a wobble.
                if (!lipped) {
                    lipped = true
                    val a = atan2(vy, vx) + (rng.nextFloat() - 0.5f) * 0.8f
                    vx = cos(a) * speed * 0.7f; vy = sin(a) * speed * 0.7f
                    fx.vibrate(10)
                }
            } else lipped = false
        }
        val inSand = sand.any { ballX > it.x && ballX < it.x + it.w && ballY > it.y && ballY < it.y + it.h }
        val decay = exp(-(if (inSand) 5.5f else 1.25f) * dt)
        vx *= decay; vy *= decay
        val speed = hypot(vx, vy)
        val slow = max(0f, speed - 25f * dt)
        if (slow < 5f) { vx = 0f; vy = 0f } else { vx *= slow / speed; vy *= slow / speed }
    }

    private fun collide(wl: Wall) {
        val nx = clamp(ballX, wl.x, wl.x + wl.w)
        val ny = clamp(ballY, wl.y, wl.y + wl.h)
        val dx = ballX - nx
        val dy = ballY - ny
        val d = hypot(dx, dy)
        if (d >= R) return
        if (d == 0f) { vy = -vy; ballY += if (vy > 0) R else -R; return }
        val ux = dx / d
        val uy = dy / d
        val dot = vx * ux + vy * uy
        ballX = nx + ux * R; ballY = ny + uy * R
        if (dot < 0) { vx -= 1.8f * dot * ux; vy -= 1.8f * dot * uy; tick() }
    }

    private fun tick() = fx.vibrate(4)

    private fun sink() {
        val pts = when (shots) { 1 -> 3; 2 -> 2; else -> 1 }
        val extra = max(0, 4 - shots)
        vx = 0f; vy = 0f; ballX = cupX; ballY = cupY
        sunk = true; sinkT = 1f
        score += pts; strokes += extra
        val label = when (shots) { 1 -> "HOLE IN ONE!"; 2 -> "NICE SHOT"; else -> "IN" }
        juice.float(label, cupX, cupY - 16, if (shots == 1) Palette.GOLD else Palette.FG, if (shots == 1) 13f else 10f)
        if (extra > 0) juice.float("+$extra stroke${if (extra > 1) "s" else ""}", cupX, cupY - 2, Palette.ACCENT, 9f)
        juice.burst(cupX, cupY, Palette.GOLD, if (shots == 1) 40 else 18, if (shots == 1) 130f else 80f, 2.5f)
        fx.vibrate(if (shots == 1) 80 else 30); fx.shake(if (shots == 1) 4f else 1.5f)
    }

    override fun animate(dt: Float) = juice.animate(dt)

    override fun render(c: Canvas2D) {
        val w = Screen.W
        val h = Screen.H
        c.clear(0xFF0E3B2C.toInt())
        var y = 52f
        while (y < h) { c.rect(0f, y, w, 12f, Palette.WHITE, 0.025f); y += 24f }
        c.rect(0f, 50f, w, 2f, Palette.WHITE, 0.15f)
        for (s in sand) { c.rect(s.x, s.y, s.w, s.h, SAND, 0.85f); c.rect(s.x + 2, s.y + 2, s.w - 4, s.h - 4, SAND_LIGHT, 0.6f) }

        // Cup and flag.
        c.circle(cupX, cupY + 1, CUP + 1.5f, Palette.BLACK, 0.25f)
        c.circle(cupX, cupY, CUP, 0xFF06140F.toInt())
        if (!sunk) {
            c.line(cupX, cupY, cupX, cupY - 22, Palette.FG, 1f, 1f)
            c.poly(floatArrayOf(cupX, cupY - 22, cupX + 11 + sin(t * 4), cupY - 18, cupX, cupY - 14), Palette.WARN)
        }

        for (wl in walls) {
            c.rect(wl.x, wl.y + 2, wl.w, wl.h, Palette.BLACK, 0.25f)
            c.rect(wl.x, wl.y, wl.w, wl.h, if (wl.moving) 0xFF9FD3FF.toInt() else 0xFFE6D8B5.toInt())
            c.rect(wl.x, wl.y, wl.w, 1.5f, Palette.WHITE, 0.5f)
        }

        aim?.let { a ->
            val dx = a.sx - a.x
            val dy = a.sy - a.y
            val len = hypot(dx, dy)
            if (len >= 8f) {
                val power = min(len * PULL, MAX_POWER) / MAX_POWER
                val ux = dx / len
                val uy = dy / len
                val col = hsl(120f - power * 120f, 80f, 60f)
                val dots = 3 + (power * 9).roundToInt()
                for (k in 1..dots) c.circle(ballX + ux * k * 7, ballY + uy * k * 7, 1.6f, col, 1f - k.toFloat() / (dots + 2))
                c.ring(ballX, ballY, 7 + power * 5, col, 0.6f, 1f)
            }
        }

        if (!sunk || sinkT > 0.7f) {
            c.circle(ballX + 1, ballY + 1.5f, R, Palette.BLACK, 0.3f)
            c.circle(ballX, ballY, R, Palette.WHITE)
        }
        juice.render(c)

        // HUD: hole number and remaining strokes as balls.
        c.text("HOLE $hole", 8f, 64f, 7f, Palette.FG, Align.LEFT, 0.6f)
        for (k in 0 until min(strokes, 12)) c.circle(w - 10 - k * 8, 64f, 2.6f, Palette.WHITE, 0.9f)
    }

    companion object {
        const val R = 3.5f              // ball radius
        const val CUP = 7f              // cup radius
        const val MAX_POWER = 340f
        const val PULL = 3.4f           // power per unit of pull
        const val MAX_SINK_SPEED = 230f
        const val START_STROKES = 10
        private const val SAND = 0xFFC9AE6E.toInt()
        private const val SAND_LIGHT = 0xFFD8BF83.toInt()
        val info = GameInfo("putt", "Putt", "Pull back and let go to shoot.") { PuttGame() }
    }
}
