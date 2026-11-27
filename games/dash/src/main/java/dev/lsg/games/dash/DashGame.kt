package dev.lsg.games.dash

import dev.lsg.engine.*
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * DASH — tap-to-strike action. Tap anywhere and your spark dashes toward that point, destroying every
 * enemy it passes through. While dashing you can't be hurt; standing still, one touch from an enemy ends it.
 * Several kills in one dash chain for more points (1 + 2 + 3 ...). Drifters chase you; from 8 s,
 * fast darts start crossing the arena too.
 */
class DashGame : Game {
    override var score = 0; private set
    override var status = Status.PLAYING; private set
    override var fx: Fx = Fx.NONE

    class Enemy(val dart: Boolean, var x: Float, var y: Float, var vx: Float, var vy: Float, val speed: Float, val r: Float, var age: Float) {
        var dead = false
        val color get() = if (dart) Palette.GOLD else Palette.WARN
    }
    private class Dash(val vx: Float, val vy: Float, var left: Float) { var kills = 0 }
    private class Target(val x: Float, val y: Float, var life: Float)

    private var rng = Random(0)
    var px = 0f; private set
    var py = 0f; private set
    val enemies = ArrayList<Enemy>()
    private var spawnT = 0f
    private var time = 0f
    private var dash: Dash? = null
    private var grace = 0f
    private var target: Target? = null
    private var juice = Juice()
    val dashing get() = dash != null

    override fun reset(seed: Long) {
        rng = Random(seed)
        px = Screen.W / 2; py = Screen.H * 0.6f
        enemies.clear(); spawnT = 0.6f; time = 0f; dash = null; grace = 0f
        score = 0; juice = Juice(); status = Status.PLAYING; target = null
    }

    override fun step(dt: Float, input: InputState) {
        time += dt

        if (input.tapped && dash == null) {
            val dx = input.x - px
            val dy = input.y - py
            val d = hypot(dx, dy)
            if (d > 3f) {
                dash = Dash(dx / d, dy / d, min(d, RANGE))
                target = Target(input.x, input.y, 0.25f)
                fx.vibrate(5)
            }
        }

        val k = dash
        if (k != null) {
            val move = min(DASH_SPEED * dt, k.left)
            px += k.vx * move; py += k.vy * move; k.left -= move
            if (px < PR || px > Screen.W - PR || py < PR || py > Screen.H - PR) k.left = 0f
            px = clamp(px, PR, Screen.W - PR); py = clamp(py, PR, Screen.H - PR)
            juice.dot(px, py, Palette.ACCENT, 5f, 0.25f)

            for (e in enemies) {
                if (e.dead || hypot(e.x - px, e.y - py) > e.r + PR + HIT) continue
                e.dead = true; k.kills++
                score += k.kills
                juice.burst(e.x, e.y, e.color, 16, 110f, 3f)
                juice.float("+${k.kills}", e.x, e.y - 10, if (k.kills > 1) Palette.GOLD else Palette.FG, 10f + min(k.kills, 4) * 2)
                fx.shake(1.5f + k.kills); fx.vibrate(10 + k.kills * 6)
            }
            if (k.left <= 0f) {
                if (k.kills >= 3) juice.float("CHAIN x${k.kills}", px, py - 22, Palette.GOLD, 13f)
                dash = null; grace = 0.08f
            }
        } else {
            grace -= dt
        }
        enemies.removeAll { it.dead }

        spawnT -= dt
        if (spawnT <= 0f) { spawn(); spawnT = max(0.38f, 1.05f - time * 0.018f) }

        for (e in enemies) {
            if (!e.dart) {
                val dx = px - e.x
                val dy = py - e.y
                val d = hypot(dx, dy).takeIf { it > 0f } ?: 1f
                e.vx += (dx / d * e.speed - e.vx) * min(1f, dt * 2)
                e.vy += (dy / d * e.speed - e.vy) * min(1f, dt * 2)
            }
            e.x += e.vx * dt; e.y += e.vy * dt; e.age += dt
            if (dash == null && grace <= 0f && hypot(e.x - px, e.y - py) < e.r + PR - 1) {
                status = Status.OVER
                juice.burst(px, py, Palette.ACCENT, 30, 120f, 3f, 0.9f)
                fx.shake(6f); fx.vibrate(90)
                return
            }
        }
        enemies.removeAll { it.dart && (it.x < -30 || it.x > Screen.W + 30 || it.y < -30 || it.y > Screen.H + 30) }
    }

    private fun spawn() {
        val side = rng.nextInt(4)
        val x = when (side) { 0 -> -10f; 1 -> Screen.W + 10; else -> rng.range(0f, Screen.W) }
        val y = when (side) { 2 -> -10f; 3 -> Screen.H + 10; else -> rng.range(0f, Screen.H) }
        if (time > 8f && rng.nextFloat() < 0.3f) {
            val dx = px - x
            val dy = py - y
            val d = hypot(dx, dy)
            val s = rng.range(75f, 105f)
            enemies += Enemy(true, x, y, dx / d * s, dy / d * s, s, 5f, 0f)
        } else {
            val speed = 17f + min(time * 0.7f, 28f) + rng.range(0f, 8f)
            enemies += Enemy(false, x, y, 0f, 0f, speed, 7f, rng.range(0f, 3f))
        }
    }

    override fun animate(dt: Float) {
        juice.animate(dt)
        target?.let { it.life -= dt; if (it.life <= 0f) target = null }
    }

    override fun render(c: Canvas2D) {
        c.clear(0xFF0E0A16.toInt())
        var gx = 0f
        while (gx <= Screen.W) { c.rect(gx, 0f, 1f, Screen.H, Palette.WHITE, 0.035f); gx += 20f }
        var gy = 0f
        while (gy <= Screen.H) { c.rect(0f, gy, Screen.W, 1f, Palette.WHITE, 0.035f); gy += 20f }
        if (status == Status.PLAYING && dash == null) c.ring(px, py, RANGE, Palette.ACCENT, 0.07f, 1f)
        target?.let { c.ring(it.x, it.y, 4 + (0.25f - it.life) * 30, Palette.WHITE, it.life * 2.5f, 1f) }
        for (e in enemies) {
            val wob = if (!e.dart) sin(e.age * 6) * 0.8f else 0f
            c.circle(e.x, e.y, e.r + 3, e.color, 0.18f)
            c.circle(e.x, e.y, e.r + wob, e.color)
            c.circle(e.x, e.y, e.r * 0.4f, Palette.BLACK, 0.35f)
        }
        juice.render(c)
        if (status == Status.PLAYING) {
            c.circle(px, py, PR + 4, Palette.ACCENT, if (dash != null) 0.4f else 0.15f)
            c.circle(px, py, PR, if (dash != null) Palette.WHITE else Palette.ACCENT)
        }
    }

    companion object {
        const val PR = 6f            // player radius
        const val RANGE = 100f       // max dash length
        const val DASH_SPEED = 650f
        const val HIT = 5f           // extra kill reach while dashing
        val info = GameInfo("dash", "Dash", "Tap where to strike. Don't get hit.") { DashGame() }
    }
}
