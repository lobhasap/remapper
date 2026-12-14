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
 * Learning captures any key except known system keys (volume, power, home…).
 * Devices report the Essential Key under different codes — Nothing Phone (3)
 * uses KEYCODE_UNKNOWN (0), others may differ — so exclusion, not a single
 * expected code, is what makes Learn work across devices without ever
 * swallowing a system key by mistake. Dedicated buttons on other brands
 * (camera key, assist key, headset hook) are deliberately learnable —
 * claiming exactly those is the point of a remapper. Matched by scan
 * code afterwards.
 */
internal fun isLearnableKeyCode(keyCode: Int): Boolean = keyCode !in SYSTEM_KEYCODES

private val SYSTEM_KEYCODES = setOf(
    1, // SOFT_LEFT
    2, // SOFT_RIGHT
    3, // HOME
    4, // BACK
    5, // CALL
    6, // ENDCALL
    24, // VOLUME_DOWN
    25, // VOLUME_UP
    26, // POWER
    61, // TAB
    62, // SPACE
    66, // ENTER
    67, // DEL
    80, // FOCUS (camera half-press)
    82, // MENU
    83, // NOTIFICATION
    84, // SEARCH
    85, // MEDIA_PLAY_PAUSE
    86, // MEDIA_STOP
    87, // MEDIA_NEXT
    88, // MEDIA_PREVIOUS
    89, // MEDIA_REWIND
    90, // MEDIA_FAST_FORWARD
    111, // ESCAPE
    112, // FORWARD_DEL
    126, // MEDIA_PLAY
    127, // MEDIA_PAUSE
    131, // EXPLORER
    164, // VOLUME_MUTE
    166, // CHANNEL_UP
    167, // CHANNEL_DOWN
    168, // ZOOM_IN
    169, // ZOOM_OUT
    187, // APP_SWITCH
    223, // SLEEP
    224, // WAKEUP
)

/** What a key DOWN decided, latched so its UP/repeats can't flip mid-press. */
internal enum class KeyDownDecision { BLOCKED, SHUTTER, NORMAL }

/**
 * Latches the decision made on a fresh key DOWN (battery guard, camera
 * shutter ownership) and replays it for repeats and the matching UP:
 * battery level, lock state or camera foreground changing mid-press must
 * not split one physical press into two different decisions. An UP with
 * no latched DOWN computes fresh and latches nothing.
 */
internal class KeyDecisionLatch {

    private var latched: KeyDownDecision? = null

    fun decide(isDown: Boolean, freshDown: Boolean, fresh: () -> KeyDownDecision): KeyDownDecision {
        if (freshDown) {
            val decision = fresh()
            latched = decision
            return decision
        }
        val current = latched ?: return fresh()
        if (!isDown) latched = null
        return current
    }

    fun reset() {
        latched = null
    }
}
