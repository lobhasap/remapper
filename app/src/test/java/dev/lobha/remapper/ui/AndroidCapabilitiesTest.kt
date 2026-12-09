package dev.lobha.remapper.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
