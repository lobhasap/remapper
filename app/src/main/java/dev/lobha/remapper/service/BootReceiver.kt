package dev.lobha.remapper.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Brings the key and motion listeners back after a reboot or an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            AccessibilityKeeper.restore(context)
            AccessibilityKeeper.reconcile(context)
            GestureLifecycle.apply(context)
        }
    }
}
