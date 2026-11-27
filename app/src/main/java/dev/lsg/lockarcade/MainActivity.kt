package dev.lsg.lockarcade

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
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
 * right away, and switches the lock screen games on or off.
 */
class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var toggle: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply { textSize = 15f; setPadding(0, 16, 0, 24) }
        toggle = Button(this).apply { setOnClickListener { onToggle() } }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(48, 64, 48, 48)
            addView(TextView(context).apply { text = "Lock Arcade"; textSize = 28f })
            addView(status)
            addView(button("Play a game now") {
                startActivity(Intent(this@MainActivity, LockGameActivity::class.java))
            })
            addView(button("1. Allow drawing over other apps") {
                open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            })
            addView(button("2. Allow notifications") {
                open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            })
            if (Build.VERSION.SDK_INT >= 34) addView(button("3. Allow full-screen notifications") {
                open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
            })
            addView(button("4. Let it run in the background") {
                open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            })
            addView(button("5. Auto-start (Infinix, Tecno, Xiaomi…)") { openAutoStart() })
            addView(button("6. App info: pop-ups and lock screen") { openAppInfo() })
            addView(TextView(context).apply {
                textSize = 13f
                setPadding(0, 8, 0, 24)
                text = "On Infinix, Tecno, itel, Xiaomi, Oppo and Vivo phones, steps 5 and 6 matter: in App info " +
                    "open Permissions (or Other permissions) and allow \"Display pop-up windows while running in " +
                    "the background\" and \"Show on lock screen\" if you see them. Also lock this app in the " +
                    "recent apps screen so the battery saver does not close it."
            })
            addView(toggle)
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
        if (enable && !Settings.canDrawOverlays(this)) {
            status.text = "Do step 1 first: allow drawing over other apps.\n\n" + status.text
            return
        }
        if (enable && Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        ScreenWatchService.setEnabled(this, enable)
        refreshSoon()
    }

    private fun refresh() {
        fun mark(ok: Boolean) = if (ok) "✓" else "✗"
        val nm = getSystemService(NotificationManager::class.java)
        val overlay = Settings.canDrawOverlays(this)
        val notifications = nm.areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
        val fullScreen = Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()
        val battery = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        val enabled = ScreenWatchService.isEnabled(this)
        val lockSet = getSystemService(KeyguardManager::class.java).isDeviceSecure

        status.text = buildString {
            append("${mark(overlay)} Draw over other apps\n")
            append("${mark(notifications)} Notifications\n")
            if (Build.VERSION.SDK_INT >= 34) append("${mark(fullScreen)} Full-screen notifications\n")
            append("${mark(battery)} Allowed to run in the background\n")
            append("\nLock screen games: ")
            append(when {
                !enabled -> "OFF"
                ScreenWatchService.running -> "ON"
                else -> "ON, but the phone stopped it. Check steps 4 to 6."
            })
            if (enabled && !lockSet) append("\n\nTip: games show when the phone is locked. With no screen lock (or only swipe), they may not appear.")
        }
        toggle.text = if (enabled) "Turn lock screen games off" else "Turn lock screen games on"
    }
}
