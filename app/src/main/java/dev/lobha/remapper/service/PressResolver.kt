package dev.lobha.remapper.service

import dev.lobha.remapper.Trigger

/**
 * Multi-press resolution for the Essential Key: single, double, triple and long.
 *
 * Pure timestamp arithmetic, no Android types, so the whole decision tree runs on
 * the JVM. The caller feeds key events and asks [nextDeadline] for when to call
 * [onTick] again.
 */
class PressResolver(
    private val longPressMs: Long,
    private val multiPressMs: Long,
) {
    private var pressCount = 0
    private var downAt = 0L
    private var longFired = false
    private var resolveAt = 0L

    fun onDown(now: Long) {
        downAt = now
        longFired = false
        // A press that starts before the window expires joins the count instead
        // of letting the previous tap resolve early.
        resolveAt = 0L
    }

    fun onUp(now: Long) {
        downAt = 0L
        if (longFired) {
            longFired = false
            pressCount = 0
            resolveAt = 0L
            return
        }
        pressCount++
        resolveAt = now + multiPressMs
    }

    /** Runs when [nextDeadline] is reached; returns what to fire, if anything. */
    fun onTick(now: Long): Trigger? {
        if (downAt > 0L && !longFired && now - downAt >= longPressMs) {
            longFired = true
            pressCount = 0
            resolveAt = 0L
            return Trigger.KEY_LONG
        }
        if (resolveAt > 0L && now >= resolveAt) {
            val count = pressCount
            pressCount = 0
            resolveAt = 0L
            return when {
                count >= 3 -> Trigger.KEY_TRIPLE
                count == 2 -> Trigger.KEY_DOUBLE
                count == 1 -> Trigger.KEY_SINGLE
                else -> null
            }
        }
        return null
    }

    /** When [onTick] should run next, or null when nothing is pending. */
    fun nextDeadline(): Long? = when {
        downAt > 0L && !longFired -> downAt + longPressMs
        resolveAt > 0L -> resolveAt
        else -> null
    }

    /** Forgets a half-finished gesture, e.g. when the key became a camera shutter. */
    fun reset() {
        pressCount = 0
        downAt = 0L
        longFired = false
        resolveAt = 0L
    }
}

/**
 * The Essential Key reports KEYCODE_UNKNOWN (0). Learning captures only that
 * code, so volume/power/other system keys can never be learned (and then
 * swallowed) by mistake.
 */
internal fun isEssentialKeyCode(keyCode: Int): Boolean = keyCode == 0
