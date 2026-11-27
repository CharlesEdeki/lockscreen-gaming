package dev.lsg.games.dodge

import dev.lsg.engine.*
import kotlin.math.max
import kotlin.math.pow
import kotlin.random.Random

class DodgeGame : Game {
    override val score: Int get() = (survived * 10f).toInt()
    override var status = Status.PLAYING; private set
    override var fx: Fx = Fx.NONE

    private val playerY get() = Screen.H - 30f
    private var survived = 0f
    private var playerX = Screen.W / 2
    private var spawnTimer = 0f
    private var rng = Random(0)

    // Struct-of-arrays pool: no per-frame allocation.
    private val hx = FloatArray(MAX)
    private val hy = FloatArray(MAX)
    private val hw = FloatArray(MAX)
    private val hv = FloatArray(MAX)
    private val live = BooleanArray(MAX)

    override fun reset(seed: Long) {
        rng = Random(seed)
        survived = 0f; spawnTimer = 0f; playerX = Screen.W / 2
        live.fill(false); status = Status.PLAYING
    }

    override fun step(dt: Float, input: InputState) {
        survived += dt
        if (input.touching) playerX = input.x.coerceIn(SIZE / 2, Screen.W - SIZE / 2)

        spawnTimer -= dt
        if (spawnTimer <= 0f) {
            spawn()
            // Wider screens get proportionally more hazards.
            spawnTimer = (0.55f - survived * 0.006f).coerceAtLeast(0.18f) * (180f / Screen.W)
        }

        val left = playerX - SIZE / 2
        val py = playerY
        for (i in 0 until MAX) {
            if (!live[i]) continue
            hy[i] += hv[i] * dt
            if (hy[i] > Screen.H) { live[i] = false; continue }
            if (hy[i] + SIZE > py && hy[i] < py + SIZE && hx[i] + hw[i] > left && hx[i] < left + SIZE) {
                status = Status.OVER; fx.vibrate(60); return
            }
        }
    }

    private fun spawn() {
        val i = live.indexOfFirst { !it }
        if (i < 0) return
        val w = 12f + rng.nextFloat() * 22f
        hw[i] = w; hx[i] = rng.nextFloat() * (Screen.W - w); hy[i] = -SIZE
        hv[i] = (90f + survived * 3f + rng.nextFloat() * 40f) * max(1f, Screen.H / 320f).pow(0.5f)
        live[i] = true
    }

    override fun render(c: Canvas2D) {
        c.clear(Palette.BG)
        for (i in 0 until MAX) if (live[i]) c.rect(hx[i], hy[i], hw[i], SIZE, Palette.WARN)
        c.rect(playerX - SIZE / 2, playerY, SIZE, SIZE, Palette.ACCENT)
    }

    companion object {
        const val MAX = 64
        const val SIZE = 12f
        val info = GameInfo("dodge", "Dodge", "Drag to dodge.", classic = true) { DodgeGame() }
    }
}
