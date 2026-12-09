package dev.lobha.remapper.service

import dev.lobha.remapper.Settings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryPolicyTest {

    private fun settings(
        batteryGuard: Boolean = true,
        batteryGuardPercent: Int = 15,
        batteryGuardSaver: Boolean = true,
    ) = Settings(
        consumeKey = true,
        cameraShutter = true,
        gesturesEnabled = true,
        onlyWhenUnlocked = false,
        ignoreGesturesWhenLocked = false,
        ignoreCameraWhenLocked = false,
        batteryGuard = batteryGuard,
        batteryGuardPercent = batteryGuardPercent,
        batteryGuardSaver = batteryGuardSaver,
        hapticStrength = 2,
        chopSensitivity = 1f,
        twistSensitivity = 1f,
        keepAccessibility = false,
        paymentGuard = false,
        paymentGuardApps = emptySet(),
    )

    @Test
    fun disabledGuardNeverPauses() {
        assertFalse(BatteryPolicy.paused(settings(batteryGuard = false), 1, saverOn = true))
    }

    @Test
    fun pausesAtOrBelowTheLimit() {
        val policy = settings(batteryGuardPercent = 15)

        assertTrue(BatteryPolicy.paused(policy, 0, saverOn = false))
        assertTrue(BatteryPolicy.paused(policy, 15, saverOn = false))
    }

    @Test
    fun levelAboveTheLimitKeepsRunning() {
        assertFalse(BatteryPolicy.paused(settings(batteryGuardPercent = 15), 16, saverOn = false))
    }

    @Test
    fun linkedBatterySaverPausesAtAnyLevel() {
        assertTrue(BatteryPolicy.paused(settings(), 80, saverOn = true))
    }

    @Test
    fun unlinkedBatterySaverIsIgnored() {
        val policy = settings(batteryGuardSaver = false)
        assertFalse(BatteryPolicy.paused(policy, 80, saverOn = true))
        assertTrue(BatteryPolicy.paused(policy, 10, saverOn = true))
    }

    @Test
    fun unknownLevelDoesNotPause() {
        assertFalse(BatteryPolicy.paused(settings(), -1, saverOn = false))
        // Unless Battery Saver is the reason, which is still a valid signal.
        assertTrue(BatteryPolicy.paused(settings(), -1, saverOn = true))
    }
}
