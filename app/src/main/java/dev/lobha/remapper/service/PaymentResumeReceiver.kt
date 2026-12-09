package dev.lobha.remapper.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** The "Resume key" action on the paused-for-payments notification. */
class PaymentResumeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        AccessibilityKeeper.resume(context)
    }
}
