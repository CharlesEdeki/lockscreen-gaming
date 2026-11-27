package dev.lsg.games.hop

import dev.lsg.engine.*
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * HOP — one-tap timing with aim. You circle a planet; tap to let go and fly off along the tangent.
 * Pass close enough to another planet and its orbit catches you. Fly off the sides or bottom, or drift
 * for too long, and you're lost. A faint aim line shows where you'll go. Skipping a planet scores extra;
 * orbits speed up as you climb.
 */
class HopGame : Game {
    override var score = 0; private set
    override var status = Status.PLAYING; private set
    override var fx: Fx = Fx.NONE

    class Planet(val id: Int, var x: Float, val y: Float, val r: Float, val dir: Int, val spin: Float, val hue: Float) {
        val orbit = r + 15f
        var visited = false
    }
    private class Star(val x: Float, val y: Float, val d: Float)

    private var rng = Random(0)
    private var nextId = 0
    val planets = ArrayList<Planet>()
    lateinit var cur: Planet; private set
    private var from: Planet? = null
    var ang = 0f; private set
    var flying = false; private set
    var px = 0f; private set
    var py = 0f; private set
    private var vx = 0f
    private var vy = 0f
    private var flyTime = 0f
    var camY = 0f; private set
    private var cx = 0f
    private var pulse = 0f
    private var juice = Juice()
    private val stars = Random(7).let { r -> List(120) { Star(r.nextFloat(), r.nextFloat(), 0.15f + r.nextFloat() * 0.5f) } }

    private val camAt get() = Screen.H - 85f // screen y the current planet settles at

    override fun reset(seed: Long) {
        rng = Random(seed)
        nextId = 0; planets.clear()
        cx = Screen.W / 2
        addPlanet(cx, Screen.H - 70f)
        while (planets.size < 6) addPlanet()
        cur = planets[0]; cur.visited = true
        ang = -(Math.PI / 2).toFloat(); flying = false; from = null; flyTime = 0f
        vx = 0f; vy = 0f
        camY = cur.y - camAt
        score = 0; juice = Juice(); status = Status.PLAYING; pulse = 0f
        place()
    }

    private fun addPlanet(atX: Float? = null, atY: Float? = null) {
        var x = atX ?: 0f
        val y: Float
        if (atY == null) {
            val last = planets.last()
            y = last.y - rng.range(88f, 120f)
            val half = min(Screen.W / 2 - 32f, 110f) // central band, so wide screens don't stretch the jumps
            do x = rng.range(cx - half, cx + half) while (abs(x - last.x) < 30f)
        } else y = atY
        val rad = rng.range(9f, 16f)
        val spin = 2.0f + min(nextId * 0.07f, 1.9f)
        val dir = if (rng.nextFloat() < 0.5f) 1 else -1
        planets += Planet(nextId++, x, y, rad, dir, spin, rng.nextInt(360).toFloat())
    }

    /** Device rotated or resized: keep the planets centred. */
    override fun resize() {
        val dx = Screen.W / 2 - cx
        cx = Screen.W / 2
        for (p in planets) p.x += dx
        px += dx
    }

    private fun place() { px = cur.x + cos(ang) * cur.orbit; py = cur.y + sin(ang) * cur.orbit }

    override fun step(dt: Float, input: InputState) {
        if (!flying) {
            val p = cur
            ang += p.dir * p.spin * dt
            place()
            if (input.tapped) {
                flying = true; from = p; flyTime = 0f
                vx = -sin(ang) * p.dir * SPEED
                vy = cos(ang) * p.dir * SPEED
                juice.burst(px, py, hsl(p.hue, 80f, 70f), 6, 40f, 2f)
                fx.vibrate(6)
            }
            return
        }

        px += vx * dt; py += vy * dt; flyTime += dt
        juice.dot(px, py, Palette.FG, 2f, 0.35f)

        for (p in planets) {
            if (p === from && flyTime < 0.3f) continue
            if (hypot(px - p.x, py - p.y) < p.orbit + CATCH) { land(p); return }
        }

        // Lost: off either side, off the bottom, or drifting through empty space for too long.
        val sy = py - camY
        if (px < -12f || px > Screen.W + 12f || sy > Screen.H + 12f || flyTime > MAX_FLIGHT) {
            status = Status.OVER
            fx.shake(4f); fx.vibrate(70)
        }
    }

    private fun land(p: Planet) {
        flying = false; cur = p
        ang = atan2(py - p.y, px - p.x)
        place()
        if (!p.visited) {
            p.visited = true
            val gained = max(1, p.id - (from?.id ?: p.id))
            score += gained
            pulse = 1f
            juice.burst(px, py, hsl(p.hue, 85f, 70f), 14 + gained * 6, 80f, 2.5f)
            if (gained > 1) juice.float("SKIP +$gained", p.x, p.y - p.orbit - 8, Palette.GOLD, 11f)
            fx.vibrate(if (gained > 1) 30 else 16); fx.shake(if (gained > 1) 2.5f else 1f)
        }
    }

    override fun animate(dt: Float) {
        juice.animate(dt)
        if (planets.isEmpty()) return
        while (planets.last().y > camY - Screen.H) addPlanet()
        pulse = max(0f, pulse - dt * 2.5f)
        if (status == Status.PLAYING && !flying) {
            camY += (cur.y - camAt - camY) * min(1f, dt * 3)
        } else if (flying) {
            // Follow upward flights so far-away planets scroll into view.
            camY += (min(camY, py - 110f) - camY) * min(1f, dt * 6)
        }
        planets.removeAll { it !== cur && it !== from && it.y - camY > Screen.H + 80 }
    }

    override fun render(c: Canvas2D) {
        val oy = -camY
        c.clear(0xFF070A16.toInt())
        for (s in stars) {
            val y = (((s.y * Screen.H - camY * s.d) % Screen.H) + Screen.H) % Screen.H
            c.rect(s.x * Screen.W, y, 1f, 1f, Palette.WHITE, 0.25f + s.d)
        }
        for (p in planets) {
            val y = p.y + oy
            if (y < -60 || y > Screen.H + 60) continue
            val here = p === cur && !flying
            c.ring(p.x, y, p.orbit, hsl(p.hue, 70f, 70f), if (here) 0.55f else 0.18f, 1f)
            if (here && pulse > 0f) c.ring(p.x, y, p.orbit + (1 - pulse) * 14, hsl(p.hue, 80f, 75f), pulse * 0.8f, 2f)
            c.circle(p.x, y, p.r + 3, hsl(p.hue, 70f, 55f), 0.25f)
            c.circle(p.x, y, p.r, hsl(p.hue, 60f, if (p.visited) 45f else 58f))
            c.circle(p.x - p.r * 0.3f, y - p.r * 0.3f, p.r * 0.35f, Palette.WHITE, 0.18f)
        }
        if (status == Status.PLAYING && !flying) {
            // Aim line: dots along the launch direction.
            val dx = -sin(ang) * cur.dir
            val dy = cos(ang) * cur.dir
            for (k in 1..6) c.rect(px + dx * k * 9 - 1, py + oy + dy * k * 9 - 1, 2f, 2f, Palette.WHITE, 0.45f - k * 0.06f)
        }
        juice.render(c, 0f, oy)
        if (status == Status.PLAYING || flying) {
            c.circle(px, py + oy, 7f, Palette.FG, 0.15f)
            c.circle(px, py + oy, 4f, Palette.FG)
        }
    }

    companion object {
        const val SPEED = 190f       // launch speed
        const val CATCH = 9f         // extra capture margin beyond the orbit radius
        const val MAX_FLIGHT = 2.2f  // seconds in flight before you're lost in space
        val info = GameInfo("hop", "Hop", "Tap to leap to the next planet.") { HopGame() }
    }
}
