package dev.lobha.remapper

/**
 * The one owner of Essential Key identity and learning state: the
 * learned scan code + device id, and the "press the key now" learning
 * verdict including its 20-second expiry. Previously this fact was
 * stored three times — Config vars (expiry in the getter), screen-state
 * flows, and a lastKey-event mirror — kept in sync by hand, and the
 * expiry diverged: past 20 s the Config getter and the press session
 * treated learning as over while the UI flow still said learning.
 * Here every read derives the verdict from the store + clock at read
 * time, so there is no cached boolean anywhere to go stale; the UI
 * flows are views re-synced from this module at defined points
 * (start, learned, refresh, section-scheduled expiry).
 *
 * Same store keys as the old Config vars, so persisted values carry
 * over unchanged.
 *
 * Learned vs default: [defaultScanCode] is the family default the
 * production wiring derives from the device brand (250 on Nothing
 * phones, 0 elsewhere). [isLearned] reports whether a key was ever
 * actually captured (a stored scan code exists — legacy installs that
 * learned under the old vars count, since the key is the same). On a
 * non-Nothing device before Learn, scanCode reads 0 and the press
 * matcher treats it as no identity (never matches), instead of
 * asserting scan 250 on every brand.
 */
internal class KeyIdentity(
    private val store: KeyValueStore,
    private val defaultScanCode: Int = Config.DEFAULT_SCAN_CODE,
    private val clock: () -> Long,
) {

    /** Learned scan code, or the device-family default before any Learn. */
    val scanCode: Int
        get() = store.getInt(KEY_SCAN_CODE, UNSET_SCAN_CODE)
            .takeIf { it != UNSET_SCAN_CODE } ?: defaultScanCode

    /** True once a key has actually been captured (stored scan code present). */
    val isLearned: Boolean
        get() = store.getInt(KEY_SCAN_CODE, UNSET_SCAN_CODE) != UNSET_SCAN_CODE

    /** Learned device id, 0 when none was captured. */
    val deviceId: Int
        get() = store.getInt(KEY_DEVICE_ID, 0)

    /** Learning verdict, expiry applied: true only inside the armed window. */
    val isLearning: Boolean
        get() = learningRemainingMs() != null

    /** Arms learning for one window; re-arming restarts the window. */
    fun startLearning() {
        store.put(KEY_LEARNING, true)
        store.put(KEY_LEARNING_AT, clock())
    }

    /** Persists a captured key and ends learning. */
    fun onLearned(scanCode: Int, deviceId: Int) {
        store.put(KEY_SCAN_CODE, scanCode)
        store.put(KEY_DEVICE_ID, deviceId)
        store.put(KEY_LEARNING, false)
        store.put(KEY_LEARNING_AT, clock())
    }

    /**
     * Milliseconds until the armed learning window expires, or null
     * when not learning (never armed, disarmed, or already expired).
     * The key-test section delays on this so the panel drops out of
     * "Listening…" at expiry without waiting for a resume-refresh.
     */
    fun learningRemainingMs(): Long? {
        if (!store.getBoolean(KEY_LEARNING, false)) return null
        val remaining = LEARNING_WINDOW_MS - (clock() - store.getLong(KEY_LEARNING_AT, 0L))
        return if (remaining > 0) remaining else null
    }

    private companion object {
        const val KEY_SCAN_CODE = "scan_code"
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_LEARNING = "learning"
        const val KEY_LEARNING_AT = "learning_at"
        const val LEARNING_WINDOW_MS = 20_000L

        /** Sentinel for "nothing stored yet" — never a real scan code. */
        const val UNSET_SCAN_CODE = Int.MIN_VALUE
    }
}
