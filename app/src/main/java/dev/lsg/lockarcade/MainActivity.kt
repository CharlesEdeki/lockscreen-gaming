package dev.lsg.lockarcade

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.lsg.lockscreen.LockGameActivity
import dev.lsg.lockscreen.ScreenWatchService

/**
 * Setup screen: shows which permissions are still missing (with a button for each), lets you play
 * right away, switches the lock-screen PLAY button on or off, and offers the optional auto pop-up.
 */
class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var toggle: Button
    private lateinit var screenToggle: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply { textSize = 15f; setPadding(0, 16, 0, 24) }
        toggle = button("") { onToggle() }
        screenToggle = button("") { onScreenToggle() }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(48, 64, 48, 48)
            addView(TextView(context).apply { text = "Lock Arcade"; textSize = 28f })
            addView(TextView(context).apply {
                textSize = 14f
                text = "Puts a PLAY button in front of your lock screen. Tap it whenever you like for a quick game."
            })
            addView(status)
            addView(button("Play a game now") {
                startActivity(Intent(this@MainActivity, LockGameActivity::class.java))
            })
            addView(toggle)

            addView(heading("Set up the PLAY screen"))
            addView(note("When the phone wakes, a PLAY screen shows in front of the lock screen: your clock, " +
                "a PLAY button and swipe up to unlock. Each step below helps it appear."))
            addView(button("1. Allow drawing over other apps") {
                open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            })
            if (Build.VERSION.SDK_INT >= 34) addView(button("2. Allow full-screen notifications") {
                open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
            })
            addView(button("3. Allow notifications") {
                open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            })
            addView(button("4. Let it run in the background") {
                open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            })
            addView(button("5. Auto-start (Infinix, Tecno, Xiaomi…)") { openAutoStart() })
            addView(button("6. App info: pop-ups and lock screen") { openAppInfo() })
            addView(note(
                "On Infinix, Tecno, itel, Xiaomi, Oppo and Vivo, steps 5 and 6 matter most: in App info open " +
                    "Permissions (or Other permissions) and allow \"Display pop-up windows while running in the " +
                    "background\" and \"Show on lock screen\". Locking the app in the recent apps screen stops " +
                    "the battery saver closing it. If the phone still blocks the PLAY screen, the PLAY card " +
                    "in your notifications always works."
            ))
            addView(screenToggle)
        }
        setContentView(ScrollView(this).apply { addView(column) })
    }

    override fun onResume() {
        super.onResume()
        ScreenWatchService.ensureRunning(this) // battery savers may have stopped it since last time
        refreshSoon()
    }

    /** The service starts a moment after it is asked to, so check again shortly. */
    private fun refreshSoon() {
        refresh()
        status.postDelayed({ refresh() }, 800)
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        setAllCaps(false)
        setOnClickListener { onClick() }
    }

    private fun heading(s: String) = TextView(this).apply { text = s; textSize = 17f; setPadding(0, 40, 0, 8) }
    private fun note(s: String) = TextView(this).apply { text = s; textSize = 13f; setPadding(0, 8, 0, 16) }

    /** Opens a settings screen, falling back to this app's info page where the phone lacks it. */
    private fun open(intent: Intent) {
        try { startActivity(intent) } catch (_: Exception) { openAppInfo() }
    }

    private fun openAppInfo() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } catch (_: Exception) {}
    }

    /** Phone makers' own auto-start screens. None of these is standard Android, so each is tried in turn. */
    private fun openAutoStart() {
        val screens = listOf(
            ComponentName("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"), // Infinix, Tecno, itel
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"), // Xiaomi
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"), // Oppo
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"), // Vivo
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"), // Huawei
        )
        for (c in screens) {
            try {
                startActivity(Intent().setComponent(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: Exception) {}
        }
        openAppInfo()
    }

    private fun onToggle() {
        val enable = !ScreenWatchService.isEnabled(this)
        // The PLAY button is a notification, so ask for that permission (Android 13+) when switching on.
        if (enable && Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        ScreenWatchService.setEnabled(this, enable)
        refreshSoon()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        // Re-post the button now that notifications may be allowed.
        ScreenWatchService.ensureRunning(this)
        refreshSoon()
    }

    private fun onScreenToggle() {
        val on = !ScreenWatchService.isPlayScreen(this)
        ScreenWatchService.setPlayScreen(this, on)
        refresh()
    }

    private fun refresh() {
        fun mark(ok: Boolean) = if (ok) "✓" else "✗"
        val nm = getSystemService(NotificationManager::class.java)
        val notifications = nm.areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
        val battery = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        val enabled = ScreenWatchService.isEnabled(this)
        val screen = ScreenWatchService.isPlayScreen(this)
        val overlay = Settings.canDrawOverlays(this)

        status.text = buildString {
            append("Lock screen games: ")
            append(when {
                !enabled -> "OFF"
                ScreenWatchService.running -> "ON"
                else -> "ON, but the phone stopped it (steps 4 and 5)"
            })
            if (enabled) {
                append("\nPLAY screen on wake: ")
                append(when {
                    !screen -> "OFF (PLAY card in notifications only)"
                    !overlay -> "needs step 1"
                    else -> "ON"
                })
            }
            append("\n\n${mark(overlay)} Draw over other apps")
            if (Build.VERSION.SDK_INT >= 34) append("\n${mark(nm.canUseFullScreenIntent())} Full-screen notifications")
            append("\n${mark(notifications)} Notifications")
            append("\n${mark(battery)} Allowed to run in the background")
        }
        toggle.text = if (enabled) "Turn lock screen games off" else "Turn lock screen games on"
        screenToggle.text = if (screen) "Use only the PLAY card in notifications" else "Show the PLAY screen when the phone wakes"
    }
}
