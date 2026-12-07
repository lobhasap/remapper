package dev.lobha.remapper.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Brings the key and motion listeners back after a reboot or an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                AccessibilityKeeper.restore(context)
                GestureLifecycle.apply(context)
            }

            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                AccessibilityKeeper.restore(context)
                GestureLifecycle.apply(context)
            }
        }
    }
}
