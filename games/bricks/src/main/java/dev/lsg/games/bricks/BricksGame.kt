package dev.lsg.games.bricks

import dev.lsg.engine.*
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

class BricksGame : Game {
    override var score = 0; private set
    override var status = Status.PLAYING; private set
    override var fx: Fx = Fx.NONE

    private val brickW get() = Screen.W / COLS
    private val paddleW get() = max(38f, Screen.W * 0.21f)
    private val paddleY get() = Screen.H - 24f

    private var paddleX = Screen.W / 2
    private var bx = 0f; private var by = 0f
    private var vx = 0f; private var vy = 0f
    private var speed = BASE_SPEED
    private val alive = BooleanArray(COLS * ROWS)

    override fun reset(seed: Long) {
        val rng = Random(seed)
        score = 0; status = Status.PLAYING
        speed = BASE_SPEED * max(1f, Screen.H / 320f).pow(0.5f)
        paddleX = Screen.W / 2
        alive.fill(true)
        bx = paddleX; by = paddleY - 10f
        vx = speed * (rng.nextFloat() * 0.8f - 0.4f); vy = -speed
    }

    override fun step(dt: Float, input: InputState) {
        val pw = paddleW; val py = paddleY
        if (input.touching) paddleX = input.x.coerceIn(pw / 2, Screen.W - pw / 2)

        bx += vx * dt; by += vy * dt
        if (bx < RADIUS) { bx = RADIUS; vx = abs(vx) }
        if (bx > Screen.W - RADIUS) { bx = Screen.W - RADIUS; vx = -abs(vx) }
        if (by < RADIUS) { by = RADIUS; vy = abs(vy) }

        // Paddle: bounce angle depends on where the ball lands.
        if (vy > 0 && by + RADIUS >= py && by - RADIUS <= py + PADDLE_H && abs(bx - paddleX) <= pw / 2 + RADIUS) {
            val offset = ((bx - paddleX) / (pw / 2)).coerceIn(-1f, 1f)
            vx = speed * offset * 0.9f
            vy = -sqrt((speed * speed - vx * vx).coerceAtLeast(speed * speed * 0.25f))
            by = py - RADIUS
            fx.vibrate(5)
        }

        // Brick hit: a point test on the ball centre keeps this cheap and allocation-free.
        val col = (bx / brickW).toInt()
        val row = ((by - TOP) / BRICK_H).toInt()
        if (by >= TOP && col in 0 until COLS && row in 0 until ROWS && alive[row * COLS + col]) {
            alive[row * COLS + col] = false
            vy = -vy
            score += 10
            fx.vibrate(8)
            if (alive.none { it }) {
                speed *= 1.1f
                alive.fill(true)
                vx = vx.coerceIn(-speed, speed)
                vy = -speed
            }
        }

        if (by > Screen.H + RADIUS) { status = Status.OVER; fx.vibrate(60) }
    }

    override fun render(c: Canvas2D) {
        c.clear(Palette.BG)
        val colors = intArrayOf(Palette.WARN, Palette.GOLD, Palette.ACCENT, Palette.FG, Palette.DIM)
        val bw = brickW
        for (r in 0 until ROWS) for (col in 0 until COLS) {
            if (alive[r * COLS + col]) c.rect(col * bw + 1, TOP + r * BRICK_H + 1, bw - 2, BRICK_H - 2, colors[r % colors.size])
        }
        c.rect(paddleX - paddleW / 2, paddleY, paddleW, PADDLE_H, Palette.FG)
        c.circle(bx, by, RADIUS, Palette.GOLD)
    }

    companion object {
        const val COLS = 8
        const val ROWS = 5
        const val BRICK_H = 10f
        const val TOP = 70f
        const val PADDLE_H = 6f
        const val RADIUS = 3f
        const val BASE_SPEED = 140f
        val info = GameInfo("bricks", "Bricks", "Drag the paddle.", classic = true) { BricksGame() }
    }
}
