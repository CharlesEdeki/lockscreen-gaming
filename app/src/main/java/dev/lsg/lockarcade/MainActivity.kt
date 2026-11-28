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
    private lateinit var popupToggle: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply { textSize = 15f; setPadding(0, 16, 0, 24) }
        toggle = button("") { onToggle() }
        popupToggle = button("") { onPopupToggle() }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(48, 64, 48, 48)
            addView(TextView(context).apply { text = "Lock Arcade"; textSize = 28f })
            addView(TextView(context).apply {
                textSize = 14f
                text = "Puts a PLAY button on your lock screen. Tap it whenever you like for a quick game."
            })
            addView(status)
            addView(button("Play a game now") {
                startActivity(Intent(this@MainActivity, LockGameActivity::class.java))
            })
            addView(toggle)

            addView(heading("If the PLAY button doesn't show"))
            addView(button("1. Allow notifications") {
                open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            })
            addView(button("2. Let it run in the background") {
                open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            })
            addView(button("3. Auto-start (Infinix, Tecno, Xiaomi…)") { openAutoStart() })
            addView(button("4. App info: lock screen and pop-ups") { openAppInfo() })
            addView(note(
                "The button is a notification, so the phone must show notifications on the lock screen " +
                    "(Settings > Notifications > Lock screen). On Infinix, Tecno, itel, Xiaomi, Oppo and Vivo, " +
                    "also do steps 3 and 4: in App info open Permissions (or Other permissions) and allow " +
                    "\"Show on lock screen\" if you see it. Locking the app in the recent apps screen stops " +
                    "the battery saver closing it."
            ))

            addView(heading("Optional: open the game by itself"))
            addView(note("Instead of the button, the game opens on its own each time you wake the phone."))
            addView(button("Allow drawing over other apps") {
                open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            })
            if (Build.VERSION.SDK_INT >= 34) addView(button("Allow full-screen notifications") {
                open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
            })
            addView(popupToggle)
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

    private fun onPopupToggle() {
        val on = !ScreenWatchService.isAutoPopup(this)
        if (on && !Settings.canDrawOverlays(this)) {
            status.text = "To open the game by itself, first allow drawing over other apps (below).\n\n" + status.text
            return
        }
        ScreenWatchService.setAutoPopup(this, on)
        refresh()
    }

    private fun refresh() {
        fun mark(ok: Boolean) = if (ok) "✓" else "✗"
        val nm = getSystemService(NotificationManager::class.java)
        val notifications = nm.areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
        val battery = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        val enabled = ScreenWatchService.isEnabled(this)
        val popup = ScreenWatchService.isAutoPopup(this)

        status.text = buildString {
            append("PLAY button on the lock screen: ")
            append(when {
                !enabled -> "OFF"
                !notifications -> "ON, but notifications are blocked (step 1)"
                ScreenWatchService.running -> "ON"
                else -> "ON, but the phone stopped it (steps 2 and 3)"
            })
            append("\n\n${mark(notifications)} Notifications allowed")
            append("\n${mark(battery)} Allowed to run in the background")
            if (popup) {
                append("\n\nOpens by itself on wake: ON")
                append("\n${mark(Settings.canDrawOverlays(this@MainActivity))} Draw over other apps")
                if (Build.VERSION.SDK_INT >= 34) append("\n${mark(nm.canUseFullScreenIntent())} Full-screen notifications")
            }
        }
        toggle.text = if (enabled) "Turn the PLAY button off" else "Turn the PLAY button on"
        popupToggle.text = if (popup) "Stop opening by itself (use the PLAY button)" else "Open the game by itself"
    }
}
