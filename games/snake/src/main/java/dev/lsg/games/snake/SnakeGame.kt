package dev.lsg.games.snake

import dev.lsg.engine.*
import kotlin.math.max
import kotlin.random.Random

class SnakeGame : Game {
    override var score = 0; private set
    override var status = Status.PLAYING; private set
    override var fx: Fx = Fx.NONE

    // Grid fills the screen at the start of a round; it stays fixed (and centred) if the screen changes mid-round.
    var cols = 12; private set
    var rows = 21; private set
    private val body = ArrayDeque<Int>() // head is last; cell = y * cols + x
    private var dx = 1
    private var dy = 0
    private var food = 0
    private var timer = 0f
    private var rng = Random(0)

    override fun reset(seed: Long) {
        cols = (Screen.W / CELL).toInt(); rows = (Screen.H / CELL).toInt()
        rng = Random(seed)
        body.clear()
        val cy = rows / 2
        for (x in 3..5) body.addLast(cy * cols + x)
        dx = 1; dy = 0; score = 0; timer = 0f
        status = Status.PLAYING
        placeFood()
    }

    override fun step(dt: Float, input: InputState) {
        if (input.swipeX != 0 && dx == 0) { dx = input.swipeX; dy = 0 }
        else if (input.swipeY != 0 && dy == 0) { dy = input.swipeY; dx = 0 }

        timer += dt
        val interval = max(0.07f, 0.14f - 0.003f * score)
        if (timer < interval) return
        timer -= interval

        val head = body.last()
        val nx = head % cols + dx
        val ny = head / cols + dy
        if (nx !in 0 until cols || ny !in 0 until rows) { end(); return }
        val next = ny * cols + nx
        val growing = next == food
        // The tail cell frees up this tick unless we are growing.
        if (body.contains(next) && !(next == body.first() && !growing)) { end(); return }

        body.addLast(next)
        if (growing) { score++; placeFood(); fx.vibrate(10) } else body.removeFirst()
    }

    private fun end() { status = Status.OVER; fx.vibrate(60) }

    private fun placeFood() {
        val free = (0 until cols * rows).filter { it !in body }
        if (free.isEmpty()) { status = Status.OVER; return }
        food = free[rng.nextInt(free.size)]
    }

    override fun render(c: Canvas2D) {
        val ox = (Screen.W - cols * CELL) / 2
        val oy = (Screen.H - rows * CELL) / 2
        c.clear(Palette.BG)
        c.rect(ox, oy, cols * CELL, rows * CELL, Palette.DIM, 0.25f)
        c.rect(ox + (food % cols) * CELL + 3f, oy + (food / cols) * CELL + 3f, CELL - 6f, CELL - 6f, Palette.GOLD)
        for ((i, cell) in body.withIndex()) {
            val color = if (i == body.size - 1) Palette.FG else Palette.ACCENT
            c.rect(ox + (cell % cols) * CELL + 1f, oy + (cell / cols) * CELL + 1f, CELL - 2f, CELL - 2f, color)
        }
    }

    companion object {
        const val CELL = 15f
        val info = GameInfo("snake", "Snake", "Swipe to turn.", classic = true) { SnakeGame() }
    }
}
