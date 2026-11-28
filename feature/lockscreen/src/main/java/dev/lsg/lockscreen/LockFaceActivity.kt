package dev.lsg.lockscreen

import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import dev.lsg.engine.GameInfo
import dev.lsg.engine.Palette

/**
 * The PLAY screen: shown in front of the lock screen when the phone wakes. Your wallpaper, the
 * clock, and a big PLAY button. Tap PLAY to start the game shown on it; swipe up (or tap Unlock)
 * to unlock as usual. It closes by itself if the phone is unlocked another way, such as a fingerprint.
 */
class LockFaceActivity : Activity() {

    private lateinit var line: TextView
    private lateinit var next: TextView
    private var game: GameInfo? = null

    private val unlocked = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = finish()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)

        val clock = TextClock(this).apply {
            format12Hour = "h:mm"
            format24Hour = "H:mm"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 76f)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        val date = TextClock(this).apply {
            format12Hour = "EEEE, d MMMM"
            format24Hour = "EEEE, d MMMM"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        line = label(19f, 1f, bold = true)
        next = label(14f, 0.8f)
        val play = Button(this).apply {
            text = "▶   PLAY"
            setAllCaps(false)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF06130C.toInt())
            background = GradientDrawable().apply { cornerRadius = dp(40f); setColor(Palette.ACCENT) }
            setPadding(dp(48f).toInt(), dp(16f).toInt(), dp(48f).toInt(), dp(16f).toInt())
            elevation = dp(6f)
            setOnClickListener { play() }
        }
        val unlock = label(14f, 0.75f).apply {
            text = "︿\nSwipe up or tap here to unlock"
            setPadding(0, dp(28f).toInt(), 0, dp(8f).toInt())
            setOnClickListener { unlock() }
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(clock); addView(date)
        }
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(line)
            addView(next, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(16f).toInt() })
            addView(play)
            addView(unlock)
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(0x59000000) // soft dim over the wallpaper so text stays readable
            addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = dp(96f).toInt() })
            addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = dp(40f).toInt() })
        }
        // Swipe up anywhere outside the button to unlock.
        var downY = 0f
        root.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> downY = e.rawY
                MotionEvent.ACTION_UP -> if (downY - e.rawY > dp(120f)) unlock()
            }
            true
        }
        setContentView(root)
        registerReceiver(unlocked, IntentFilter(Intent.ACTION_USER_PRESENT))
        refresh()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        refresh() // the phone woke again: new line, new game
    }

    override fun onResume() {
        super.onResume()
        getSystemService(NotificationManager::class.java).cancel(ScreenWatchService.LAUNCH_ID)
        // Unlocked while we were away (for example the screen went off and on unlocked): nothing to show.
        if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) finish()
    }

    override fun onDestroy() {
        unregisterReceiver(unlocked)
        super.onDestroy()
    }

    private fun refresh() {
        val (title, _) = ScreenWatchService.randomLine()
        line.text = title
        val info = LockGameActivity.pickNext(this)
        game = info
        next.text = "Next up: ${info.title}"
    }

    private fun play() {
        startActivity(Intent(this, LockGameActivity::class.java).putExtra(LockGameActivity.EXTRA_GAME, game?.id))
        finish()
    }

    private fun unlock() {
        val km = getSystemService(KeyguardManager::class.java)
        if (!km.isKeyguardLocked) return finish()
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = finish()
        })
    }

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

    private fun label(sp: Float, alpha: Float, bold: Boolean = false) = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(Color.WHITE)
        this.alpha = alpha
        gravity = Gravity.CENTER
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setShadowLayer(dp(4f), 0f, dp(1f), 0x88000000.toInt())
        textAlignment = View.TEXT_ALIGNMENT_CENTER
    }
}
