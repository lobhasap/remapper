package dev.lobha.remapper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.util.TimeZone

class AppFormattersTest {

    @Test
    fun minutesOfDayHonours24HourPreference() {
        assertEquals("09:30", AppFormatters.minutesOfDay(9 * 60 + 30, Locale.US, use24Hour = true))
        assertEquals("9:30 AM", AppFormatters.minutesOfDay(9 * 60 + 30, Locale.US, use24Hour = false))
        assertEquals("12:00 PM", AppFormatters.minutesOfDay(12 * 60, Locale.US, use24Hour = false))
        assertEquals("12:00 AM", AppFormatters.minutesOfDay(0, Locale.US, use24Hour = false))
        assertEquals("5:45 PM", AppFormatters.minutesOfDay(17 * 60 + 45, Locale.US, use24Hour = false))
    }

    @Test
    fun minutesOfDayWrapsOutOfRangeValues() {
        assertEquals("00:00", AppFormatters.minutesOfDay(1440, Locale.US, use24Hour = true))
        assertEquals("23:59", AppFormatters.minutesOfDay(-1, Locale.US, use24Hour = true))
    }

    @Test
    fun minutesOfDayLocalizesDigits() {
        val arabic = AppFormatters.minutesOfDay(
            13 * 60 + 5,
            Locale("ar", "EG"),
            use24Hour = true,
        )

        assertTrue("Arabic-Indic digits used: $arabic", arabic.contains('\u0661'))
        assertFalse("no Latin digits leak in: $arabic", arabic.contains("13"))
    }

    @Test
    fun tickerTimeFollowsClockStyle() {
        val previous = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("GMT"))
            assertEquals("00:00:00", AppFormatters.tickerTime(0L, Locale.US, use24Hour = true))
            assertEquals("12:00:00 AM", AppFormatters.tickerTime(0L, Locale.US, use24Hour = false))
        } finally {
            TimeZone.setDefault(previous)
        }
    }

    @Test
    fun identifierTimestampStaysAsciiInAnyLocale() {
        val previous = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("GMT"))
            val stamp = AppFormatters.identifierTimestamp(0L)

            assertEquals("19700101-000000", stamp)
            assertTrue(stamp.all { it == '-' || it in '0'..'9' })
        } finally {
            TimeZone.setDefault(previous)
        }
    }

    @Test
    fun measurementUsesLocaleSeparatorAndClampsPrecision() {
        assertEquals("1.5", AppFormatters.measurement(1.5f, 1, Locale.US))
        assertEquals("1,5", AppFormatters.measurement(1.5f, 1, Locale.GERMANY))
        assertEquals("12", AppFormatters.measurement(12.34f, 0, Locale.US))
        assertEquals("12.346", AppFormatters.measurement(12.3456f, 9, Locale.US))
    }

    @Test
    fun chevronsMirrorForRtl() {
        assertEquals("\u203A", AppFormatters.disclosureChevron(isRtl = false))
        assertEquals("\u2039", AppFormatters.disclosureChevron(isRtl = true))
        assertEquals("\u2039", AppFormatters.backChevron(isRtl = false))
        assertEquals("\u203A", AppFormatters.backChevron(isRtl = true))
    }
}
