package dev.lobha.remapper.ui

import dev.lobha.remapper.service.GestureStatus
import org.junit.Assert.assertEquals
import org.junit.Test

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
}
