package dev.lsg.lockscreen

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restarts [ScreenWatchService] after a reboot or an app update, if the user had games switched on. */
class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> ScreenWatchService.ensureRunning(context)
        }
    }
}
