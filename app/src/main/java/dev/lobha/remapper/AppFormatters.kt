package dev.lobha.remapper

import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * The one owner of locale-sensitive formatting, in three distinct
 * jobs that previously chose (or forgot) locales per call site:
 *
 * - user clock: wall-clock times honour the device locale and its
 *   12/24-hour preference (schedule subtitle/rows, hero ticker);
 * - instrument readouts: practice meters and twist diagnostics use
 *   the locale's decimal separator/digits;
 * - identifiers: filename stamps stay pinned to ASCII digits
 *   ([Locale.US]) regardless of the device locale.
 *
 * Pure JVM (java.text) so every job is unit-testable with explicit
 * locales; Android callers pass `Locale.getDefault()` and the
 * platform 24-hour verdict (`DateFormat.is24HourFormat`).
 */
internal object AppFormatters {

    /** Wall-clock minutes-of-day (0..1439, wrapped) in the user's clock style. */
    fun minutesOfDay(totalMinutes: Int, locale: Locale, use24Hour: Boolean): String {
        val wrapped = ((totalMinutes % 1440) + 1440) % 1440
        val calendar = Calendar.getInstance(locale).apply {
            set(Calendar.HOUR_OF_DAY, wrapped / 60)
            set(Calendar.MINUTE, wrapped % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return SimpleDateFormat(if (use24Hour) "HH:mm" else "h:mm a", locale)
            .format(calendar.time)
    }

    /** Epoch milliseconds as a user-facing clock time with seconds. */
    fun tickerTime(epochMs: Long, locale: Locale, use24Hour: Boolean): String =
        SimpleDateFormat(if (use24Hour) "HH:mm:ss" else "h:mm:ss a", locale)
            .format(Date(epochMs))

    /** ASCII-digit timestamp for filenames; never localized. */
    fun identifierTimestamp(epochMs: Long): String =
        SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(epochMs))

    /** Fixed-precision instrument readout in the locale's digits/separator. */
    fun measurement(value: Float, decimals: Int, locale: Locale = Locale.getDefault()): String =
        String.format(locale, "%.${decimals.coerceIn(0, 3)}f", value)

    /** Locale-aware label ordering (accents/case fold per the locale's rules). */
    fun labelComparator(locale: Locale = Locale.getDefault()): Comparator<String> {
        val collator = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
        return Comparator { a, b -> collator.compare(a, b) }
    }

    /** Disclosure chevron pointing in the reading-forward direction. */
    fun disclosureChevron(isRtl: Boolean): String = if (isRtl) "\u2039" else "\u203A"

    /** Back chevron pointing in the reading-backward direction. */
    fun backChevron(isRtl: Boolean): String = if (isRtl) "\u203A" else "\u2039"
}
