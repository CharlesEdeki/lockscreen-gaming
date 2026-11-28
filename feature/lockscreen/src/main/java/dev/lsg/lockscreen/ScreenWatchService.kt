package dev.lsg.lockscreen

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import dev.lsg.engine.Palette

/**
 * Foreground service whose notification is the PLAY button on the lock screen: tapping it opens
 * [LockGameActivity] over the keyguard, so the player decides when to play. Each time the screen
 * turns on the button gets a fresh line (and comes back if it was swiped away).
 *
 * Optional "auto pop-up" mode instead opens the game straight away when the screen turns on while
 * locked, using the "draw over other apps" exemption and a full-screen-intent notification.
 */
class ScreenWatchService : Service() {

    private var line = 0

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
            if (isAutoPopup(context)) popUp(context) else showPlayButton(next = true)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel(OLD_CHANNEL) // the hidden "games are on" notice before the PLAY button
        // DEFAULT importance so it shows on the lock screen (silent notifications are hidden there),
        // but with no sound or vibration.
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Lock screen PLAY button", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(LAUNCH_CHANNEL, "Game pop-up", NotificationManager.IMPORTANCE_HIGH)
        )
        line = (0 until LINES.size).random()
        goForeground()
        registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_ON))
        running = true
    }

    private fun gameIntent(context: Context, request: Int) = PendingIntent.getActivity(
        context, request,
        Intent(context, LockGameActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun playNotification(): Notification {
        val play = gameIntent(this, REQ_PLAY)
        val (title, text) = LINES[line % LINES.size]
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(play)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, android.R.drawable.ic_media_play), "▶  PLAY", play).build())
            .setColor(Palette.ACCENT)
            .setColorized(true) // allowed for foreground-service notifications: makes the card stand out
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .build()
    }

    /** Re-posts the PLAY button, with the next line when [next]. Brings it back if it was swiped away. */
    private fun showPlayButton(next: Boolean) {
        if (next) line++
        getSystemService(NotificationManager::class.java).notify(ID, playNotification())
    }

    private fun popUp(context: Context) {
        val launch = Intent(context, LockGameActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Route 1: direct launch (works where the overlay exemption is honoured).
        if (Settings.canDrawOverlays(context)) {
            try { context.startActivity(launch) } catch (_: Exception) {}
        }
        // Route 2: full-screen-intent notification, the sanctioned way to appear over the keyguard.
        val pending = gameIntent(context, REQ_POPUP)
        val n = Notification.Builder(context, LAUNCH_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Play a quick game")
            .setCategory(Notification.CATEGORY_ALARM)
            .setFullScreenIntent(pending, true)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(LAUNCH_ID, n)
    }

    /** Must follow every startForegroundService() call, or Android stops the app; also re-posts the button. */
    private fun goForeground() {
        val n = playNotification()
        if (Build.VERSION.SDK_INT >= 34) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(ID, n)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        unregisterReceiver(receiver)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val OLD_CHANNEL = "lockscreen_games"
        private const val CHANNEL = "lockscreen_play"
        private const val ID = 1
        private const val LAUNCH_CHANNEL = "lockscreen_launch"
        const val LAUNCH_ID = 2
        private const val REQ_PLAY = 0
        private const val REQ_POPUP = 1

        /** Title and line on the PLAY button; a different one each time the phone wakes. */
        private val LINES = listOf(
            "Got 30 seconds?" to "Tap PLAY for a quick game.",
            "Beat your best" to "One round before you unlock?",
            "Bored? Play." to "A random mini-game is waiting.",
            "Wake up your thumbs" to "Tap PLAY for a quick round.",
            "Quick game?" to "Stack, Hop, Starfighter and more.",
            "New high score today?" to "Only one way to find out.",
            "Play before you scroll" to "A quick game, right on the lock screen.",
        )

        // Same file and key the setup screen has always used, so existing installs keep their choice.
        private const val PREFS = "app"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_AUTO_POPUP = "auto_popup"

        /** True while the service is alive in this process. Phone makers' battery savers can kill it. */
        @Volatile var running = false; private set

        private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        fun isEnabled(context: Context) = prefs(context).getBoolean(KEY_ENABLED, false)

        fun setEnabled(context: Context, enabled: Boolean) {
            prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
            if (enabled) start(context) else stop(context)
        }

        /** Off by default: the PLAY button lets the player choose. On, the game opens by itself on wake. */
        fun isAutoPopup(context: Context) = prefs(context).getBoolean(KEY_AUTO_POPUP, false)

        fun setAutoPopup(context: Context, on: Boolean) {
            prefs(context).edit().putBoolean(KEY_AUTO_POPUP, on).apply()
        }

        /** Starts the service if the user switched games on; safe to call repeatedly. */
        fun ensureRunning(context: Context) {
            if (isEnabled(context)) start(context)
        }

        /** Starts the service, or re-posts the PLAY button if it is already running. */
        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, ScreenWatchService::class.java)))
            } catch (_: Exception) {
                // Some Android versions refuse a start from the background; the next app open retries.
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ScreenWatchService::class.java))
        }
    }
}
