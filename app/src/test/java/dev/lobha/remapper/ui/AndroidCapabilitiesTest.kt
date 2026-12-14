package dev.lobha.remapper.ui

import dev.lobha.remapper.service.GestureStatus
import dev.lobha.remapper.service.gestureStatus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AndroidCapabilitiesTest {

    @Test
    fun disableUserCommandsTextIsExactAndComplete() {
        assertEquals(
            "adb shell pm disable-user --user 0 com.nothing.ntessentialspace\n" +
                "adb shell pm disable-user --user 0 com.nothing.ntessentialrecorder",
            disableUserCommands(),
        )
        assertTrue(disableUserCommands().contains(ESSENTIAL_SPACE))
        assertTrue(disableUserCommands().contains(ESSENTIAL_RECORDER))
    }

    @Test
    fun grantCommandMatchesTheDocumentedGrant() {
        assertEquals(
            "adb shell pm grant dev.lobha.remapper android.permission.WRITE_SECURE_SETTINGS",
            GRANT_COMMAND,
        )
    }

    @Test
    fun notificationPermissionRequestedOnlyWhenTurningOnNeedsIt() {
        // SDK 33 is TIRAMISU (POST_NOTIFICATIONS became a runtime permission).
        assertTrue(shouldRequestNotificationPermission(sdkInt = 33, granted = false, turningOn = true))
        assertTrue(shouldRequestNotificationPermission(sdkInt = 37, granted = false, turningOn = true))
        assertFalse(shouldRequestNotificationPermission(sdkInt = 32, granted = false, turningOn = true))
        assertFalse(shouldRequestNotificationPermission(sdkInt = 37, granted = true, turningOn = true))
        assertFalse(shouldRequestNotificationPermission(sdkInt = 37, granted = false, turningOn = false))
    }

    @Test
    fun gestureStatusPriorityIsPausedThenRunningThenEnabled() {
        assertEquals(
            GestureStatus.PAUSED,
            gestureStatus(running = true, paused = true, enabled = true),
        )
        assertEquals(
            GestureStatus.LISTENING,
            gestureStatus(running = true, paused = false, enabled = true),
        )
        assertEquals(
            GestureStatus.LISTENING,
            gestureStatus(running = true, paused = false, enabled = false),
        )
        assertEquals(
            GestureStatus.STARTING,
            gestureStatus(running = false, paused = false, enabled = true),
        )
        assertEquals(
            GestureStatus.OFF,
            gestureStatus(running = false, paused = false, enabled = false),
        )
    }

    @Test
    fun dedupeAndSortAppsByPackageThenLabel() {
        val input = listOf(
            AppEntry("beta", "com.b"),
            AppEntry("Alpha", "com.a"),
            AppEntry("beta dup", "com.b"),
            AppEntry("Gamma", "com.g"),
        )

        assertEquals(
            listOf(
                AppEntry("Alpha", "com.a"),
                AppEntry("beta", "com.b"),
                AppEntry("Gamma", "com.g"),
            ),
            dedupeAndSortApps(input),
        )
    }

    @Test
    fun appSortUsesLocaleCollationNotCodepoints() {
        val input = listOf(
            AppEntry("Zebra", "com.z"),
            AppEntry("\u00C5land", "com.a-ring"),
            AppEntry("Apple", "com.apple"),
        )

        // English collates Å with A; Swedish sorts Å after Z.
        assertEquals(
            listOf("com.a-ring", "com.apple", "com.z"),
            dedupeAndSortApps(input, Locale.ENGLISH).map { it.pkg },
        )
        assertEquals(
            listOf("com.apple", "com.z", "com.a-ring"),
            dedupeAndSortApps(input, Locale("sv")).map { it.pkg },
        )
    }
}
