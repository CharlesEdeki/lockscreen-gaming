package dev.lsg.engine

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

const val TAU = (Math.PI * 2).toFloat()

fun clamp(v: Float, lo: Float, hi: Float) = if (v < lo) lo else if (v > hi) hi else v
fun clamp(v: Int, lo: Int, hi: Int) = if (v < lo) lo else if (v > hi) hi else v
fun hypot(x: Float, y: Float) = kotlin.math.sqrt(x * x + y * y)

fun Random.range(lo: Float, hi: Float) = lo + nextFloat() * (hi - lo)

/** HSL to an opaque ARGB int. [h] in degrees (any value, wraps), [s] and [l] in percent. */
fun hsl(h: Float, s: Float, l: Float): Int {
    val hh = ((h % 360f) + 360f) % 360f / 60f
    val ss = s / 100f
    val ll = l / 100f
    val c = (1f - abs(2f * ll - 1f)) * ss
    val x = c * (1f - abs(hh % 2f - 1f))
    val (r, g, b) = when (hh.toInt()) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val m = ll - c / 2f
    fun ch(v: Float) = ((v + m) * 255f).roundToInt().coerceIn(0, 255)
    return (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
}
fun hsl(h: Int, s: Int, l: Int) = hsl(h.toFloat(), s.toFloat(), l.toFloat())
