package dev.lsg.engine

import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Particles and floating text, in the game's world coordinates. Purely cosmetic: it has its own
 * random source so it never disturbs a game's seeded gameplay.
 */
class Juice(private val rnd: Random = Random(0x5EED)) {
    private class Part(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float, val max: Float, val color: Int, val size: Float)
    private class Label(val text: String, val x: Float, var y: Float, var life: Float, val color: Int, val size: Float)

    private val parts = ArrayList<Part>()
    private val labels = ArrayList<Label>()

    fun burst(x: Float, y: Float, color: Int, n: Int = 12, speed: Float = 80f, size: Float = 2f, life: Float = 0.6f) {
        repeat(n) {
            val a = rnd.nextFloat() * TAU
            val s = speed * (0.3f + rnd.nextFloat() * 0.9f)
            val l = life * (0.6f + rnd.nextFloat() * 0.6f)
            parts += Part(x, y, cos(a) * s, sin(a) * s, l, l, color, size)
        }
    }

    fun dot(x: Float, y: Float, color: Int, size: Float = 2f, life: Float = 0.3f) {
        parts += Part(x, y, 0f, 0f, life, life, color, size)
    }

    fun float(text: String, x: Float, y: Float, color: Int = Palette.FG, size: Float = 12f) {
        labels += Label(text, x, y, 0.9f, color, size)
    }

    fun animate(dt: Float) {
        val damp = 0.04f.pow(dt)
        for (p in parts) { p.x += p.vx * dt; p.y += p.vy * dt; p.vx *= damp; p.vy *= damp; p.life -= dt }
        for (t in labels) { t.y -= 24f * dt; t.life -= dt }
        parts.removeAll { it.life <= 0f }
        labels.removeAll { it.life <= 0f }
    }

    fun render(c: Canvas2D, dx: Float = 0f, dy: Float = 0f) {
        for (p in parts) {
            val a = p.life / p.max
            val s = p.size * (0.5f + a * 0.5f)
            c.rect(p.x + dx - s / 2, p.y + dy - s / 2, s, s, p.color, a)
        }
        for (t in labels) c.text(t.text, t.x + dx, t.y + dy, t.size, t.color, Align.CENTER, min(1f, t.life * 2f))
    }

    val particleCount get() = parts.size
}
