package dev.lsg.games.starfighter

import dev.lsg.engine.*
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * STARFIGHTER — vertical space shooter. Drag anywhere to fly: the ship follows your finger's movement
 * (not its position), so your thumb never covers it. Guns fire on their own.
 * Scouts weave down in formations (and from 20 s sometimes fire once), rocks drift through, gunners park
 * and shoot aimed bolts (they flash just before firing). Destroyed enemies sometimes drop P (more guns,
 * up to 3) or S (a shield that absorbs one hit).
 */
class StarfighterGame : Game {
    override var score = 0; private set
    override var status = Status.PLAYING; private set
    override var fx: Fx = Fx.NONE

    enum class Kind { SCOUT, ROCK, GUNNER }
    class Foe(val kind: Kind, var x: Float, var y: Float, val r: Float, var hp: Int, val pts: Int) {
        var vx = 0f; var vy = 0f; var age = 0f; var flash = 0f; var dead = false
        // scout
        var baseX = 0f; var amp = 0f; var freq = 0f; var phase = 0f; var fired = false
        // rock
        var rot = 0f; var spin = 0f; var shape = FloatArray(0)
        // gunner
        var stopY = 0f; var shootT = 0f; var life = 0f
    }
    class Shot(var x: Float, var y: Float, val vx: Float, val vy: Float) { var dead = false }
    private class Drop(val power: Boolean, val x: Float, var y: Float) { var t = 0f; var dead = false }
    private class Star(val x: Float, var y: Float, val s: Float)

    private var rng = Random(0)
    var shipX = 0f; private set
    var shipY = 0f; private set
    val bullets = ArrayList<Shot>()
    val foes = ArrayList<Foe>()
    val shots = ArrayList<Shot>()
    private val drops = ArrayList<Drop>()
    var power = 1; private set
    var shield = false; private set
    private var inv = 0f
    private var fireT = 0f
    private var spawnT = 0f
    var time = 0f; private set
    private var wasTouching = false
    private var lastX = 0f
    private var lastY = 0f
    private var flame = 0f
    private var juice = Juice()
    private val cosmetic = Random(11)
    private val stars = List(90) { Star(cosmetic.nextFloat(), cosmetic.nextFloat(), 20f + cosmetic.nextFloat() * 90f) }

    override fun reset(seed: Long) {
        rng = Random(seed)
        shipX = Screen.W / 2; shipY = Screen.H - 50f
        bullets.clear(); foes.clear(); shots.clear(); drops.clear()
        power = 1; shield = false; inv = 0f; fireT = 0f; spawnT = 0.8f; time = 0f
        wasTouching = false; flame = 0f
        score = 0; status = Status.PLAYING; juice = Juice()
    }

    override fun step(dt: Float, input: InputState) {
        time += dt; inv = max(0f, inv - dt)

        if (input.touching) {
            if (wasTouching) { shipX += (input.x - lastX) * 1.25f; shipY += (input.y - lastY) * 1.25f }
            lastX = input.x; lastY = input.y
        }
        wasTouching = input.touching
        shipX = clamp(shipX, 8f, Screen.W - 8f)
        shipY = clamp(shipY, Screen.H * 0.3f, Screen.H - 14f)

        fireT -= dt
        if (fireT <= 0f) { fireT = FIRE_EVERY; fire() }
        for (b in bullets) { b.x += b.vx * dt; b.y += b.vy * dt }

        spawnT -= dt
        if (spawnT <= 0f) {
            spawnWave()
            spawnT = max(0.32f, 1.3f - time * 0.03f) * (180f / Screen.W).pow(0.7f)
        }

        for (f in foes) moveFoe(f, dt)

        // Our bullets against enemies.
        for (b in bullets) {
            if (b.dead) continue
            for (f in foes) {
                if (f.dead || hypot(b.x - f.x, b.y - f.y) > f.r + 2) continue
                b.dead = true; f.hp--; f.flash = 0.06f
                juice.dot(b.x, b.y - 2, Palette.WHITE, 3f, 0.12f)
                if (f.hp <= 0) kill(f)
                break
            }
        }

        for (d in drops) {
            d.y += 45f * dt; d.t += dt
            if (hypot(d.x - shipX, d.y - shipY) < 13f) {
                d.dead = true
                if (d.power) { power = min(3, power + 1); juice.float(if (power == 3) "MAX POWER" else "POWER UP", shipX, shipY - 18, Palette.GOLD, 10f) }
                else { shield = true; juice.float("SHIELD", shipX, shipY - 18, SHIELD_BLUE, 10f) }
                fx.vibrate(20)
            }
        }

        for (s in shots) {
            s.x += s.vx * dt; s.y += s.vy * dt
            if (hypot(s.x - shipX, s.y - shipY) < HITBOX + 2.5f) { s.dead = true; hit(null) }
        }
        for (f in foes) if (!f.dead && hypot(f.x - shipX, f.y - shipY) < f.r * 0.8f + HITBOX) hit(f)

        fun on(x: Float, y: Float, m: Float) = y < Screen.H + m && y > -60f && x > -m && x < Screen.W + m
        bullets.removeAll { it.dead || !on(it.x, it.y, 10f) }
        foes.removeAll { it.dead || !on(it.x, it.y, 40f) }
        shots.removeAll { it.dead || !on(it.x, it.y, 10f) }
        drops.removeAll { it.dead || !on(it.x, it.y, 10f) }
    }

    private fun fire() {
        fun add(dx: Float, ang: Float) { bullets += Shot(shipX + dx, shipY - 8, sin(ang) * BULLET_SPEED, -cos(ang) * BULLET_SPEED) }
        when (power) {
            1 -> add(0f, 0f)
            2 -> { add(-4f, 0f); add(4f, 0f) }
            else -> { add(0f, 0f); add(-4f, -0.17f); add(4f, 0.17f) }
        }
        flame = 1f
    }

    private fun spawnWave() {
        val w = Screen.W
        val t = time
        val roll = rng.nextFloat()
        if (t < 6f || roll < 0.45f) {
            // Scout formation: a V or a line, weaving.
            val n = 3 + rng.nextInt(if (t < 6f) 2 else 4)
            val cx = rng.range(30f, w - 30f)
            val vee = rng.nextFloat() < 0.5f
            val amp = rng.range(10f, 30f)
            val freq = rng.range(1.5f, 3f)
            for (k in 0 until n) {
                val off = k - (n - 1) / 2f
                foes += Foe(Kind.SCOUT, 0f, -12f - (if (vee) kotlin.math.abs(off) * 12 else k * 16f), 6f, 1, 10).also {
                    it.baseX = clamp(cx + off * 16, 10f, w - 10f); it.vy = 55f + min(t, 60f) * 0.6f
                    it.amp = amp; it.freq = freq; it.phase = k * 0.5f
                }
            }
        } else if (roll < 0.75f) {
            val rad = rng.range(7f, 13f)
            val pts = FloatArray(18)
            for (k in 0 until 9) {
                val a = k / 9f * TAU
                val m = rad * rng.range(0.72f, 1.08f)
                pts[k * 2] = cos(a) * m; pts[k * 2 + 1] = sin(a) * m
            }
            foes += Foe(Kind.ROCK, rng.range(10f, w - 10f), -rad - 5, rad, (rad / 3).roundToInt(), (rad * 2).roundToInt()).also {
                it.vx = rng.range(-20f, 20f); it.vy = rng.range(40f, 70f) + min(t, 90f) * 0.5f
                it.spin = rng.range(-2f, 2f); it.shape = pts
            }
        } else {
            foes += Foe(Kind.GUNNER, rng.range(25f, w - 25f), -14f, 9f, 4 + floor(t / 30).toInt(), 40).also {
                it.vx = (if (rng.nextFloat() < 0.5f) -1 else 1) * rng.range(25f, 45f)
                it.stopY = rng.range(40f, Screen.H * 0.35f); it.shootT = 1.2f; it.life = 7f
            }
        }
    }

    private fun moveFoe(f: Foe, dt: Float) {
        f.age += dt; f.flash = max(0f, f.flash - dt)
        when (f.kind) {
            Kind.SCOUT -> {
                f.y += f.vy * dt
                f.x = f.baseX + sin(f.age * f.freq + f.phase) * f.amp
                // From 20 s in, scouts sometimes fire once, straight down.
                if (time > 20f && !f.fired && f.y > 30f && f.y < shipY - 60f && rng.nextFloat() < dt * 0.5f) {
                    f.fired = true
                    shots += Shot(f.x, f.y + 6, 0f, 110f + min(time, 90f) * 0.5f)
                }
            }
            Kind.ROCK -> { f.x += f.vx * dt; f.y += f.vy * dt; f.rot += f.spin * dt }
            Kind.GUNNER -> when {
                f.y < f.stopY && f.age < f.life -> f.y += 60f * dt
                f.age >= f.life -> f.y += 80f * dt // leaves after a while
                else -> {
                    f.x += f.vx * dt
                    if (f.x < 12f || f.x > Screen.W - 12f) f.vx = -f.vx
                    f.shootT -= dt
                    if (f.shootT <= 0f) {
                        f.shootT = max(0.7f, 1.7f - time * 0.02f)
                        val dx = shipX - f.x
                        val dy = shipY - f.y
                        val d = hypot(dx, dy).takeIf { it > 0f } ?: 1f
                        val v = 95f + min(time, 60f) * 0.5f
                        shots += Shot(f.x, f.y + 6, dx / d * v, dy / d * v)
                    }
                }
            }
        }
    }

    private fun kill(f: Foe) {
        f.dead = true
        score += f.pts
        val color = when (f.kind) { Kind.ROCK -> ROCK_TAN; Kind.GUNNER -> GUNNER_LILAC; Kind.SCOUT -> Palette.WARN }
        val big = f.kind == Kind.GUNNER
        juice.burst(f.x, f.y, color, if (big) 26 else 14, if (big) 120f else 90f, 2.5f)
        juice.burst(f.x, f.y, Palette.WHITE, 5, 50f, 2f, 0.25f)
        fx.shake(if (big) 3f else 1f); fx.vibrate(if (big) 25 else 8)
        if (big) juice.float("+${f.pts}", f.x, f.y - 12, Palette.GOLD, 10f)
        val chance = if (big) 0.6f else 0.07f
        if (rng.nextFloat() < chance) {
            val isPower = power < 3 && (shield || rng.nextFloat() < 0.65f)
            drops += Drop(isPower, f.x, f.y)
        }
    }

    private fun hit(f: Foe?) {
        if (inv > 0f || status == Status.OVER) return
        if (f != null && f.kind != Kind.GUNNER) kill(f)
        if (shield) {
            shield = false; inv = 1.2f
            juice.burst(shipX, shipY, SHIELD_BLUE, 20, 90f, 2.5f)
            fx.shake(3f); fx.vibrate(40)
            return
        }
        status = Status.OVER
        juice.burst(shipX, shipY, Palette.ACCENT, 40, 140f, 3f, 1f)
        juice.burst(shipX, shipY, Palette.GOLD, 20, 90f, 2f, 0.7f)
        fx.shake(7f); fx.vibrate(110)
    }

    override fun animate(dt: Float) {
        juice.animate(dt)
        flame = max(0f, flame - dt * 10)
        for (s in stars) s.y = (s.y + s.s * dt / Screen.H) % 1f
    }

    override fun render(c: Canvas2D) {
        c.clear(0xFF05060F.toInt())
        for (s in stars) c.rect(s.x * Screen.W, s.y * Screen.H, 1f, if (s.s > 70f) 3f else 1f, Palette.WHITE, 0.15f + s.s / 160f)

        for (d in drops) {
            val col = if (d.power) Palette.GOLD else SHIELD_BLUE
            val bob = sin(d.t * 6) * 1.5f
            c.circle(d.x, d.y + bob, 8f, col, 0.2f); c.ring(d.x, d.y + bob, 6f, col, 0.9f, 1.5f)
            c.text(if (d.power) "P" else "S", d.x, d.y + bob + 0.5f, 8f, col)
        }

        for (f in foes) {
            val white = f.flash > 0f
            when (f.kind) {
                Kind.SCOUT -> { c.push(f.x, f.y); c.poly(SCOUT_SHAPE, if (white) Palette.WHITE else Palette.WARN); c.pop() }
                Kind.ROCK -> {
                    c.push(f.x, f.y, f.rot)
                    c.poly(f.shape, if (white) Palette.WHITE else ROCK_BROWN)
                    c.circle(f.r * 0.2f, -f.r * 0.2f, f.r * 0.25f, Palette.BLACK, 0.2f)
                    c.pop()
                }
                Kind.GUNNER -> {
                    val aboutToFire = f.y >= f.stopY && f.age < f.life && f.shootT < 0.3f
                    c.push(f.x, f.y)
                    c.poly(GUNNER_SHAPE, if (white) Palette.WHITE else GUNNER_PURPLE)
                    c.circle(0f, 1f, 3f, if (aboutToFire) Palette.WHITE else GUNNER_LILAC, if (aboutToFire) 1f else 0.8f)
                    c.pop()
                    if (aboutToFire) c.circle(f.x, f.y + 1, 6f, Palette.WHITE, 0.3f)
                }
            }
        }

        for (b in bullets) c.rect(b.x - 1, b.y - 4, 2f, 7f, Palette.GOLD)
        for (s in shots) { c.circle(s.x, s.y, 4f, Palette.WARN, 0.3f); c.circle(s.x, s.y, 2.2f, 0xFFFFD0D8.toInt()) }

        juice.render(c)

        val blinkOff = inv > 0f && (inv * 12).toInt() % 2 == 1
        if (status == Status.PLAYING && !blinkOff) {
            c.push(shipX, shipY)
            c.poly(floatArrayOf(-3f, 6f, 3f, 6f, 0f, 10 + flame * 4 + cosmetic.nextFloat() * 2), 0xFFFF9F1C.toInt(), 0.9f)
            c.poly(SHIP_SHAPE, Palette.ACCENT)
            c.poly(SHIP_GLINT, Palette.WHITE, 0.8f)
            c.pop()
            if (shield) c.ring(shipX, shipY, 13f, SHIELD_BLUE, 0.6f + 0.3f * sin(time * 8), 1.5f)
        }
        // Power pips, bottom-left.
        for (k in 0 until 3) c.rect(6f + k * 7, Screen.H - 10, 5f, 4f, if (k < power) Palette.GOLD else Palette.DIM)
    }

    companion object {
        const val FIRE_EVERY = 0.14f
        const val BULLET_SPEED = 330f
        const val HITBOX = 3f // the ship's hitbox is much smaller than it looks, as players expect
        private const val SHIELD_BLUE = 0xFF7CC8FF.toInt()
        private const val ROCK_BROWN = 0xFF8A6F55.toInt()
        private const val ROCK_TAN = 0xFFC9A27A.toInt()
        private const val GUNNER_PURPLE = 0xFF9D4EDD.toInt()
        private const val GUNNER_LILAC = 0xFFE0AAFF.toInt()
        private val SCOUT_SHAPE = floatArrayOf(0f, 7f, 7f, -5f, 0f, -2f, -7f, -5f)
        private val GUNNER_SHAPE = floatArrayOf(-10f, -3f, -5f, -8f, 5f, -8f, 10f, -3f, 6f, 6f, -6f, 6f)
        private val SHIP_SHAPE = floatArrayOf(0f, -10f, 7f, 6f, 0f, 3f, -7f, 6f)
        private val SHIP_GLINT = floatArrayOf(0f, -6f, 2f, 0f, -2f, 0f)
        val info = GameInfo("starfighter", "Starfighter", "Drag to fly. Guns fire on their own.") { StarfighterGame() }
    }
}
