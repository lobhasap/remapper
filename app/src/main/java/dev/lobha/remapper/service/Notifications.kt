package dev.lobha.remapper.service

/**
 * The one owner of notification presentation constants: channel ids,
 * notification ids and pending-intent request codes for every
 * notification the app posts (gesture FGS, payment pause, launch
 * fallback). Previously restated as magic numbers and channel strings
 * in three modules; changing copy, importance or ids meant hunting
 * three files.
 */
internal object NotificationIds {
    const val GESTURES_CHANNEL = "gestures"
    const val PAYMENTS_CHANNEL = "payments"
    const val LAUNCHES_CHANNEL = "launches"

    const val GESTURES = 42
    const val PAYMENTS = 43
    const val LAUNCHES = 44

    const val REQUEST_OPEN_APP = 0
    const val REQUEST_RESUME = 7
    const val REQUEST_OPEN_MAIN = 8
}

/** How a background launch should be presented. */
internal enum class LaunchPresentation { DIRECT, NOTIFIED, SUPPRESSED }

/**
 * The launch verdict: a bound key service allows direct launches;
 * without it, a heads-up notification is the fallback; without
 * notification permission too (Android 13+), the launch would be
 * silently suppressed — callers degrade visibly instead.
 */
internal fun launchPresentation(
    boundKeyAvailable: Boolean,
    notificationsPermitted: Boolean,
): LaunchPresentation = when {
    boundKeyAvailable -> LaunchPresentation.DIRECT
    notificationsPermitted -> LaunchPresentation.NOTIFIED
    else -> LaunchPresentation.SUPPRESSED
}
