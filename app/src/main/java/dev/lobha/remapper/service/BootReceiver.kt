package dev.lobha.remapper.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.lobha.remapper.Config

/** Brings the motion listener back after a reboot when the user left it on. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (Config(context).gesturesEnabled) GestureService.start(context)
    }
}
