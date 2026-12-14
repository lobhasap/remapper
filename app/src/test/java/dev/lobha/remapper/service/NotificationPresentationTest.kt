package dev.lobha.remapper.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPresentationTest {

    @Test
    fun launchVerdictMatrix() {
        // Bound key service: direct launch regardless of permission state.
        assertEquals(
            LaunchPresentation.DIRECT,
            launchPresentation(boundKeyAvailable = true, notificationsPermitted = true),
        )
        assertEquals(
            LaunchPresentation.DIRECT,
            launchPresentation(boundKeyAvailable = true, notificationsPermitted = false),
        )
        // Unbound + permitted: heads-up notification fallback.
        assertEquals(
            LaunchPresentation.NOTIFIED,
            launchPresentation(boundKeyAvailable = false, notificationsPermitted = true),
        )
        // Unbound + no permission: would be silently suppressed - caller
        // must degrade visibly instead.
        assertEquals(
            LaunchPresentation.SUPPRESSED,
            launchPresentation(boundKeyAvailable = false, notificationsPermitted = false),
        )
    }

    @Test
    fun notificationIdsAreDistinct() {
        val ids = listOf(NotificationIds.GESTURES, NotificationIds.PAYMENTS, NotificationIds.LAUNCHES)
        assertEquals(ids.size, ids.toSet().size)

        val channels = listOf(
            NotificationIds.GESTURES_CHANNEL,
            NotificationIds.PAYMENTS_CHANNEL,
            NotificationIds.LAUNCHES_CHANNEL,
        )
        assertEquals(channels.size, channels.toSet().size)
        assertTrue(channels.all { it.isNotBlank() })
    }

    @Test
    fun requestCodesAreDistinct() {
        val codes = listOf(
            NotificationIds.REQUEST_OPEN_APP,
            NotificationIds.REQUEST_RESUME,
            NotificationIds.REQUEST_OPEN_MAIN,
        )
        assertEquals(codes.size, codes.toSet().size)
    }
}
