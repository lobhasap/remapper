package dev.lobha.remapper.service

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Finds every installed app that can handle a merchant's UPI payment intent
 * (`upi://pay`) — by definition the payment apps a merchant can trigger, from
 * Google Pay to Supermoney to BHIM. Used by the one-tap "auto-add" in the
 * Payments card so the watch list never needs hand-picking.
 */
object PaymentAppDetector {

    /** Packages of all installed handlers for a generic UPI pay intent, minus Remapper itself. */
    @Suppress("DEPRECATION")
    fun detect(context: Context): Set<String> {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("upi://pay?pa=detect@upi"))
        return context.packageManager
            .queryIntentActivities(intent, 0)
            .mapNotNull { it.activityInfo?.packageName }
            .filter { it != context.packageName }
            .toSet()
    }
}
