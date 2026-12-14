package dev.lobha.remapper.ui

import dev.lobha.remapper.service.GestureStatus
import dev.lobha.remapper.service.GlyphPanelKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class SectionDerivationsTest {

    @Test
    fun gestureStatusSubtitlesCoverEveryStatus() {
        assertEquals("Paused to save battery", gestureStatusSubtitle(GestureStatus.PAUSED))
        assertEquals(
            "Listening for chop, twist and flip",
            gestureStatusSubtitle(GestureStatus.LISTENING),
        )
        assertEquals("Starting...", gestureStatusSubtitle(GestureStatus.STARTING))
        assertEquals("Off", gestureStatusSubtitle(GestureStatus.OFF))
    }

    @Test
    fun sensitivityPercentTextRendersWholePercent() {
        assertEquals("50%", sensitivityPercentText(0.5f))
        assertEquals("100%", sensitivityPercentText(1f))
        assertEquals("175%", sensitivityPercentText(1.75f))
        assertEquals("200%", sensitivityPercentText(2f))
        // Truncation, not rounding, matches the slider's displayed value.
        assertEquals("99%", sensitivityPercentText(0.999f))
        assertEquals("0%", sensitivityPercentText(0f))
    }

    @Test
    fun appLabelFallsBackToPackageName() {
        val apps = listOf(
            AppEntry(label = "Bank", pkg = "com.bank"),
            AppEntry(label = "Wallet", pkg = "com.wallet"),
        )

        assertEquals("Bank", appLabelOrFallback(apps, "com.bank"))
        assertEquals("com.missing", appLabelOrFallback(apps, "com.missing"))
        assertEquals("com.bank", appLabelOrFallback(emptyList(), "com.bank"))
    }

    private fun capabilities(
        panelKind: GlyphPanelKind = GlyphPanelKind.NONE,
        space: PackageState = PackageState.NOT_INSTALLED,
        recorder: PackageState = PackageState.NOT_INSTALLED,
    ) = AndroidCapabilities(
        dndAccess = false,
        canWriteSettings = false,
        usageAccess = false,
        packages = PackageStates(space = space, recorder = recorder),
        panelKind = panelKind,
    )

    @Test
    fun rearPanelPresentFollowsPanelKind() {
        assertFalse(capabilities(panelKind = GlyphPanelKind.NONE).rearPanelPresent)
        assertTrue(capabilities(panelKind = GlyphPanelKind.MATRIX).rearPanelPresent)
        assertTrue(capabilities(panelKind = GlyphPanelKind.SEGMENT).rearPanelPresent)
    }

    @Test
    fun essentialSpacePresentNeedsEitherHandlerInstalled() {
        assertFalse(capabilities().essentialSpacePresent)
        assertTrue(capabilities(space = PackageState.ENABLED).essentialSpacePresent)
        assertTrue(capabilities(recorder = PackageState.DISABLED).essentialSpacePresent)
    }

    @Test
    fun scalingProtectionStaysOffAtStockScaling() {
        // Phone (3) stock: density 480/160 = 3.0, font 0.85. The weighted
        // squeeze protection must not engage there (it shifts the pill and
        // card action text even with room to spare).
        assertFalse(scalingProtectionActive(density = 3.0f, fontScale = 0.85f))
        assertFalse(scalingProtectionActive(density = 3.0f, fontScale = 1.0f))
        assertFalse(scalingProtectionActive(density = 3.4f, fontScale = 1.2f))
        // Samsung large-zoom regime the protection exists for.
        assertTrue(scalingProtectionActive(density = 4.0f, fontScale = 1.3f))
        assertTrue(scalingProtectionActive(density = 3.0f, fontScale = 1.3f))
        assertTrue(scalingProtectionActive(density = 4.0f, fontScale = 0.85f))
    }

    @Test
    fun rearScheduleSubtitleReflectsWindow() {
        assertEquals(
            "Only flashes 09:30 – 17:45",
            rearScheduleSubtitle(enabled = true, startMinutes = 9 * 60 + 30, endMinutes = 17 * 60 + 45),
        )
        // Overnight window (end before start) formats both ends as-is.
        assertEquals(
            "Only flashes 23:00 – 07:00",
            rearScheduleSubtitle(enabled = true, startMinutes = 23 * 60, endMinutes = 7 * 60),
        )
        assertEquals(
            "Flash rear animations only during a daily window",
            rearScheduleSubtitle(enabled = false, startMinutes = 0, endMinutes = 1439),
        )
    }

    @Test
    fun rearScheduleSubtitleHonours12HourLocale() {
        assertEquals(
            "Only flashes 9:30 AM – 5:45 PM",
            rearScheduleSubtitle(
                enabled = true,
                startMinutes = 9 * 60 + 30,
                endMinutes = 17 * 60 + 45,
                locale = Locale.US,
                use24Hour = false,
            ),
        )
    }
}
