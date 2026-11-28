package dev.lsg.lockscreen

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import dev.lsg.engine.GameInfo

/** Shown over the keyguard. Picks a random game (never the same one twice in a row) each launch. */
class LockGameActivity : Activity() {

    private var view: GameView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // The PLAY screen already chose (and showed) the game; otherwise pick one now.
        val chosen = intent.getStringExtra(EXTRA_GAME)
        val info = LockScreenGames.catalog.games.find { it.id == chosen } ?: pickNext(this)

        val gameView = GameView(this, info)
        view = gameView

        val unlock = Button(this).apply {
            // Also opened from the app's "Play a game now" button, when there is nothing to unlock.
            text = if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) "Unlock" else "Close"
            setOnClickListener {
                getSystemService(KeyguardManager::class.java)
                    .requestDismissKeyguard(this@LockGameActivity, null)
                finish()
            }
        }
        setContentView(
            FrameLayout(this).apply {
                addView(gameView)
                addView(unlock, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.END,
                ))
            }
        )
    }

    override fun onResume() {
        super.onResume()
        getSystemService(android.app.NotificationManager::class.java).cancel(ScreenWatchService.LAUNCH_ID)
        view?.resume()
    }
    override fun onPause() { view?.pause(); super.onPause() }

    companion object {
        const val EXTRA_GAME = "dev.lsg.lockscreen.GAME"
        private const val PREFS = "lockscreen_games"
        private const val KEY_LAST = "last_game"

        /** A random game, never the same one twice in a row. */
        fun pickNext(context: Context): GameInfo {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val info = LockScreenGames.catalog.pickRandom(excludeId = prefs.getString(KEY_LAST, null))
            prefs.edit().putString(KEY_LAST, info.id).apply()
            return info
        }
    }
}
