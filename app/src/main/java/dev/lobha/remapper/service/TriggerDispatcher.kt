package dev.lobha.remapper.service

import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Settings
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.TriggerIdentity

/** Which input adapter a fired trigger came through. */
enum class TriggerInput { KEY, GESTURE }

/**
 * The dispatch's own per-event snapshot, handed to publish consumers so
 * downstream work (custom-sequence outputs) reuses the one settings/battery
 * read of this event instead of re-reading them at publish time.
 */
internal data class PublishContext(
    val settings: Settings,
    val locked: Boolean,
    val levelPercent: Int,
    val saverOn: Boolean,
)

/**
 * The one guard list shared by normal dispatch and custom-sequence
 * outputs: none-action, battery, input lock, camera-action lock, in
 * that order. [batteryBlocked] is the caller's battery verdict for this
 * event (live policy, plus the gesture cached flag on the gesture
 * input); [inputLockBlocked] is the input-specific lock verdict (key vs
 * gesture) — sequence outputs pass false because their final step
 * already passed its own input lock guard when it fired. Adding a guard
 * here guards every path at once; parity is structural, not copied.
 */
internal fun guardBlocked(
    specType: ActionType,
    settings: Settings,
    locked: Boolean,
    batteryBlocked: Boolean,
    inputLockBlocked: Boolean,
): Boolean =
    specType == ActionType.NONE ||
        batteryBlocked ||
        inputLockBlocked ||
        LockGuard.blocksAction(settings, specType, locked)

/**
 * The one place a fired trigger becomes an action. Both input adapters (the
 * Essential Key accessibility service and the motion-gesture foreground
 * service) feed this module a trigger, a settings snapshot and live
 * environment signals; guard ordering, publishing, haptics and running the
 * action happen here, once. Android reads (keyguard, battery state) stay in
 * the adapters; side effects arrive as constructor lambdas so the whole
 * composition is JVM-testable.
 */
internal class TriggerDispatcher(
    private val publish: (TriggerIdentity, PublishContext) -> Unit,
    private val tickHaptics: (Int) -> Unit,
    private val runAction: (ActionSpec) -> Unit,
    private val tapShutter: () -> Boolean,
    private val log: (String) -> Unit,
) {

    /**
     * The battery gate. Live signals are read on every call for both inputs,
     * so a threshold changed in the UI applies immediately; the gesture
     * adapter's cached flag additionally forces a block while its sensors
     * are unregistered.
     */
    fun batteryBlocks(
        input: TriggerInput,
        settings: Settings,
        levelPercent: Int,
        saverOn: Boolean,
        gestureBatteryPaused: Boolean = false,
    ): Boolean {
        if (input == TriggerInput.GESTURE && gestureBatteryPaused) return true
        return BatteryPolicy.paused(settings, levelPercent, saverOn)
    }

    /**
     * Runs [trigger] through the guards in their one canonical order:
     * none-action, battery, lock, camera-action lock, then haptics + run +
     * publish (so a completed sequence's output, fed at publish time, runs
     * after the step's own action). Returns true when the action ran.
     */
    fun dispatch(
        input: TriggerInput,
        trigger: Trigger,
        settings: Settings,
        spec: ActionSpec,
        locked: Boolean,
        levelPercent: Int,
        saverOn: Boolean,
        gestureBatteryPaused: Boolean = false,
    ): Boolean {
        val lockBlocked = when (input) {
            TriggerInput.KEY -> LockGuard.blocksKey(settings, locked)
            TriggerInput.GESTURE -> LockGuard.blocksGesture(settings, locked)
        }
        if (guardBlocked(
                spec.type,
                settings,
                locked,
                batteryBlocked = batteryBlocks(
                    input, settings, levelPercent, saverOn, gestureBatteryPaused,
                ),
                inputLockBlocked = lockBlocked,
            )
        ) {
            return false
        }

        val target = (spec.params as? dev.lobha.remapper.ActionParams.App)?.packageName
        log(
            "trigger ${trigger.label} -> ${spec.type}" +
                if (!target.isNullOrBlank()) " ($target)" else "",
        )
        tickHaptics(settings.hapticStrength)
        runAction(spec)
        publish(
            TriggerIdentity.Fired(trigger),
            PublishContext(settings, locked, levelPercent, saverOn),
        )
        return true
    }

    /**
     * The camera-shutter special case, behind the same seam: when a camera
     * app is in front (and the key is not lock-blocked), the adapter owns
     * the key press and the shutter tap happens on a fresh ACTION_DOWN.
     * Returns true when the press belongs to the shutter path. No haptics,
     * and the event is published only when the tap actually landed.
     */
    fun dispatchShutter(
        settings: Settings,
        locked: Boolean,
        cameraInFront: Boolean,
        downRepeatZero: Boolean,
    ): Boolean {
        if (!settings.cameraShutter) return false
        if (LockGuard.blocksKey(settings, locked)) return false
        if (!cameraInFront) return false
        if (downRepeatZero) {
            val handled = tapShutter()
            log("camera shutter handled=$handled")
            // Shutter publications are display-only (the sequence engine
            // ignores non-Fired identities), so battery signals are inert
            // defaults here; settings/locked are the live ones.
            if (handled) {
                publish(
                    TriggerIdentity.CameraShutter,
                    PublishContext(settings, locked, levelPercent = 100, saverOn = false),
                )
            }
        }
        return true
    }
}
