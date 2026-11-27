package dev.lsg.lockscreen

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import dev.lsg.engine.Align
import dev.lsg.engine.Canvas2D
import dev.lsg.engine.GameInfo
import dev.lsg.engine.GameRunner
import dev.lsg.engine.GestureTracker
import dev.lsg.engine.Palette
import dev.lsg.engine.Screen
import dev.lsg.engine.Status
import kotlin.math.sin
import kotlin.random.Random

/**
 * Hosts a game: drives it from Choreographer, fills the whole view (the game area adapts to the
 * view's shape, see [Screen.fit]), forwards touches, and draws the start / score / game-over screens.
 * Best scores are kept per game in SharedPreferences.
 */
class GameView(context: Context, private val info: GameInfo) : View(context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)

    // Created on the first size report, so a game's reset() already sees this screen's shape.
    private lateinit var runner: GameRunner
    private lateinit var gestures: GestureTracker
    private val ready get() = ::runner.isInitialized

    private var best = prefs.getInt(bestKey, 0)
    private var newBest = false
    private var recorded = false
    private var clock = 0f

    private val fill = Paint().apply { isAntiAlias = true; style = Paint.Style.FILL }
    private val stroke = Paint().apply { isAntiAlias = true; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val textPaint = Paint().apply { isAntiAlias = true; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }
    private val path = Path()
    private var target: Canvas? = null

    private fun withAlpha(color: Int, alpha: Float): Int {
        val a = ((color ushr 24) * alpha.coerceIn(0f, 1f)).toInt()
        return (a shl 24) or (color and 0x00FFFFFF)
    }

    private val adapter = object : Canvas2D {
        override fun clear(color: Int) {
            fill.color = color
            target?.drawRect(0f, 0f, Screen.W, Screen.H, fill)
        }
        override fun rect(x: Float, y: Float, w: Float, h: Float, color: Int, alpha: Float) {
            fill.color = withAlpha(color, alpha)
            target?.drawRect(x, y, x + w, y + h, fill)
        }
        override fun circle(x: Float, y: Float, r: Float, color: Int, alpha: Float) {
            fill.color = withAlpha(color, alpha)
            target?.drawCircle(x, y, r.coerceAtLeast(0f), fill)
        }
        override fun ring(x: Float, y: Float, r: Float, color: Int, alpha: Float, width: Float) {
            stroke.color = withAlpha(color, alpha); stroke.strokeWidth = width
            target?.drawCircle(x, y, r.coerceAtLeast(0f), stroke)
        }
        override fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, alpha: Float, width: Float) {
            stroke.color = withAlpha(color, alpha); stroke.strokeWidth = width
            target?.drawLine(x1, y1, x2, y2, stroke)
        }
        override fun poly(pts: FloatArray, color: Int, alpha: Float) {
            path.reset()
            path.moveTo(pts[0], pts[1])
            var k = 2
            while (k < pts.size) { path.lineTo(pts[k], pts[k + 1]); k += 2 }
            path.close()
            fill.color = withAlpha(color, alpha)
            target?.drawPath(path, fill)
        }
        override fun text(s: String, x: Float, y: Float, size: Float, color: Int, align: Align, alpha: Float) {
            textPaint.color = withAlpha(color, alpha)
            textPaint.textSize = size
            textPaint.textAlign = when (align) {
                Align.LEFT -> Paint.Align.LEFT
                Align.CENTER -> Paint.Align.CENTER
                Align.RIGHT -> Paint.Align.RIGHT
            }
            val baseline = y - (textPaint.ascent() + textPaint.descent()) / 2f
            target?.drawText(s, x, baseline, textPaint)
        }
        override fun push(x: Float, y: Float, angle: Float, scale: Float) {
            val c = target ?: return
            c.save(); c.translate(x, y)
            if (angle != 0f) c.rotate(Math.toDegrees(angle.toDouble()).toFloat())
            if (scale != 1f) c.scale(scale, scale)
        }
        override fun pop() { target?.restore() }
    }

    private var scale = 1f
    private var lastFrameNs = 0L
    private var running = false

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            if (lastFrameNs != 0L && ready) {
                val dt = (frameTimeNanos - lastFrameNs) / 1_000_000_000f
                runner.advance(dt)
                clock += dt.coerceAtMost(0.1f)
                recordBest()
            }
            lastFrameNs = frameTimeNanos
            invalidate()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun resume() {
        if (running) return
        running = true
        lastFrameNs = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    fun pause() {
        running = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    private fun vibrate(ms: Int) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        v.vibrate(VibrationEffect.createOneShot(ms.toLong().coerceIn(1, 200), VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun recordBest() {
        val g = runner.game
        if (g.status == Status.PLAYING) { recorded = false; return }
        if (recorded) return
        recorded = true
        newBest = g.score > best
        if (newBest) { best = g.score; prefs.edit().putInt(bestKey, best).apply() }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w == 0 || h == 0) return
        scale = Screen.fit(w.toFloat(), h.toFloat()) // no letterbox: the game area grows to fill the screen
        if (!ready) {
            runner = GameRunner(info.create(), haptics = ::vibrate)
            gestures = GestureTracker(runner.input)
        } else runner.game.resize()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Palette.BLACK)
        if (!ready) return
        canvas.save()
        canvas.scale(scale, scale)
        target = canvas

        val s = runner.shake
        canvas.save()
        if (s > 0.05f) canvas.translate((Random.nextFloat() * 2 - 1) * s, (Random.nextFloat() * 2 - 1) * s)
        runner.render(adapter)
        canvas.restore()
        drawOverlay(adapter)

        target = null
        canvas.restore()
    }

    private fun drawOverlay(c: Canvas2D) {
        val g = runner.game
        val w = Screen.W
        val m = Screen.H / 2 - 160f // overlay layout is designed for 320 units tall, centred vertically
        val pulse = 0.55f + 0.45f * sin(clock * 5f)
        when {
            runner.waiting -> {
                c.rect(0f, 0f, w, Screen.H, Palette.BLACK, 0.45f)
                c.text(info.title.uppercase(), w / 2, m + 118, 26f, Palette.FG)
                c.text(info.hint, w / 2, m + 142, 8f, Palette.FG, Align.CENTER, 0.75f)
                c.text("TAP TO START", w / 2, m + 232, 12f, Palette.FG, Align.CENTER, pulse)
                if (best > 0) c.text("BEST $best", w / 2, m + 252, 9f, Palette.GOLD, Align.CENTER, 0.8f)
            }
            g.status == Status.OVER -> {
                val t = (runner.overTime / 0.25f).coerceAtMost(1f)
                c.rect(0f, 0f, w, Screen.H, Palette.BLACK, 0.55f * t)
                c.text("GAME OVER", w / 2, m + 108, 12f, Palette.FG, Align.CENTER, 0.7f * t)
                c.text(g.score.toString(), w / 2, m + 150, 46f, Palette.FG, Align.CENTER, t)
                if (newBest) c.text("NEW BEST!", w / 2, m + 186, 12f, Palette.GOLD, Align.CENTER, t * (0.6f + 0.4f * sin(clock * 8f)))
                else c.text("BEST $best", w / 2, m + 186, 10f, Palette.GOLD, Align.CENTER, 0.8f * t)
                if (runner.retryReady) c.text("tap to retry", w / 2, m + 236, 10f, Palette.FG, Align.CENTER, pulse)
            }
            else -> c.text(g.score.toString(), w / 2, 40f, 28f, Palette.FG, Align.CENTER, 0.85f)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!ready) return true
        val x = e.x / scale
        val y = e.y / scale
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> gestures.down(x, y)
            MotionEvent.ACTION_MOVE -> gestures.move(x, y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> gestures.up(x, y)
        }
        return true
    }

    private val bestKey get() = "best_${info.id}"

    private companion object {
        const val PREFS = "lockscreen_games"
    }
}
