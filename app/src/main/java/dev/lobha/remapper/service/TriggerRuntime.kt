package dev.lobha.remapper.service

import android.app.KeyguardManager
import android.content.Context
import android.util.Log
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Config
import dev.lobha.remapper.Settings
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.TriggerIdentity
import dev.lobha.remapper.action.ActionRunner
import dev.lobha.remapper.action.Haptics
import dev.lobha.remapper.action.KeyActions

/** One assembled firing snapshot: settings + action + live environment signals. */
internal data class TriggerEnvironment(
    val settings: Settings,
    val action: ActionSpec,
    val locked: Boolean,
    val levelPercent: Int,
    val saverOn: Boolean,
)

/** Which input adapter a fired trigger came through. */
enum class TriggerInput { KEY, GESTURE }

/**
 * The dispatch's own per-event snapshot, handed to publish consumers so
 * downstream work (custom-sequence outputs) reuses the one
 * settings/battery read of this event instead of re-reading them at
 * publish time. The key adapter also captures one of these at
 * physical-press DOWN and passes it back to [TriggerRuntime.fire], so
 * one press is decided — latch and firing alike — from a single
 * snapshot taken at down-time.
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
 * The one trigger-firing seam: snapshot assembly, the guard list,
 * publishing, haptics, action execution, the camera-shutter special
 * case, and custom-sequence output handling each live here, once. Both
 * input adapters (Essential Key service, gesture foreground service)
 * are built by the factories below; the factories only wire Android
 * reads (config, keyguard, battery) and side effects (haptics, action
 * runner, rear panel, sequence engine) as lambdas, so the whole
 * composition is JVM-testable. Sequence feeding happens at publish
 * time, i.e. only for triggers that actually fired (a step mapped to
 * do nothing, or blocked by a guard, never advances a chain) — that
 * semantics is decided here, once.
 *
 * Guard order: none-action, battery, input lock, camera-action lock,
 * then haptics + run + publish (so a completed sequence's output, fed
 * at publish time, runs after the step's own action).
 */
internal class TriggerRuntime(
    private val environment: (Trigger) -> TriggerEnvironment,
    private val publish: (TriggerIdentity, PublishContext) -> Unit,
    private val tickHaptics: (Int) -> Unit,
    private val runAction: (ActionSpec) -> Unit,
    private val tapShutter: () -> Boolean,
    private val log: (String) -> Unit = {},
) {

    /**
     * Assembles the firing snapshot for [trigger] and dispatches it.
     * Returns true when the action ran. When the adapter supplies a
     * [snapshot] (the key service captures one at physical-press
     * DOWN), its settings/lock/battery signals govern guards and
     * publishing; only the action mapping is read fresh.
     */
    fun fire(
        input: TriggerInput,
        trigger: Trigger,
        gestureBatteryPaused: Boolean = false,
        snapshot: PublishContext? = null,
    ): Boolean {
        val env = environment(trigger)
        val ctx = snapshot ?: PublishContext(
            settings = env.settings,
            locked = env.locked,
            levelPercent = env.levelPercent,
            saverOn = env.saverOn,
        )
        return dispatch(
            input = input,
            trigger = trigger,
            settings = ctx.settings,
            spec = env.action,
            locked = ctx.locked,
            levelPercent = ctx.levelPercent,
            saverOn = ctx.saverOn,
            gestureBatteryPaused = gestureBatteryPaused,
        )
    }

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

    private fun dispatch(
        input: TriggerInput,
        trigger: Trigger,
        settings: Settings,
        spec: ActionSpec,
        locked: Boolean,
        levelPercent: Int,
        saverOn: Boolean,
        gestureBatteryPaused: Boolean,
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

    companion object {
        private const val TAG = "Remapper"

        /** Wiring for the Essential Key accessibility service (itself the KeyActions adapter). */
        fun forKey(context: Context, tapShutter: () -> Boolean): TriggerRuntime {
            val config = Config(context)
            return TriggerRuntime(
                environment = { trigger -> readEnvironment(context, config, trigger) },
                publish = publishComposite(context, sequenceEngine(context)) { context as? KeyActions },
                tickHaptics = { Haptics.tick(context, it) },
                runAction = { spec -> ActionRunner.run(context, context as? KeyActions, spec) },
                tapShutter = tapShutter,
                log = { Log.i(TAG, it) },
            )
        }

        /** Wiring for the gesture foreground service (KeyActions via the key service instance). */
        fun forGesture(context: Context): TriggerRuntime {
            val config = Config(context)
            return TriggerRuntime(
                environment = { trigger -> readEnvironment(context, config, trigger) },
                publish = publishComposite(context, sequenceEngine(context)) { KeyAccessibilityService.instance },
                tickHaptics = { Haptics.tick(context, it) },
                runAction = { spec -> ActionRunner.run(context, KeyAccessibilityService.instance, spec) },
                tapShutter = { false },
                log = { Log.i(TAG, it) },
            )
        }

        /**
         * One matcher shared by both runtimes (key + gesture): a custom
         * sequence may mix steps from both inputs, and mixed chains feed
         * this single matcher. Each runtime gets its own engine instance
         * (its own load/output wiring) over the shared matcher.
         */
        private val sharedSequenceMatcher = SequenceMatcher()

        private fun sequenceEngine(context: Context) = CustomSequenceEngine(
            matcher = sharedSequenceMatcher,
            loadSequences = { Config(context.applicationContext).customSequences() },
            clock = System::currentTimeMillis,
            showRear = { seq, publishContext ->
                BackMatrixDisplay.showCustom(context.applicationContext, seq, publishContext)
            },
            log = { Log.i(TAG, it) },
        )

        private fun publishComposite(
            context: Context,
            sequenceEngine: CustomSequenceEngine,
            sequenceActions: () -> KeyActions?,
        ): (TriggerIdentity, PublishContext) -> Unit = { identity, publishContext ->
            AppRuntime.instance.publishTrigger(identity)
            BackMatrixDisplay.onTrigger(context, identity, publishContext)
            sequenceEngine.onTrigger(identity, publishContext) { spec ->
                runSequenceOutput(context, sequenceActions(), spec, publishContext)
            }
        }

        /**
         * Runs a completed sequence's output through the one
         * guard list ([guardBlocked]): none-action, battery and the
         * lock-screen camera guard. The input lock guard is already
         * satisfied — the final step passed it when it fired. Called at
         * publish time, i.e. after the final step's own action has already
         * run (dispatch order).
         */
        private fun runSequenceOutput(
            context: Context,
            actions: KeyActions?,
            spec: ActionSpec,
            publishContext: PublishContext,
        ) {
            // Same per-event snapshot as the dispatch itself: no fresh
            // settings/battery/keyguard reads at publish time.
            val blocked = guardBlocked(
                specType = spec.type,
                settings = publishContext.settings,
                locked = publishContext.locked,
                batteryBlocked = BatteryPolicy.paused(
                    publishContext.settings,
                    publishContext.levelPercent,
                    publishContext.saverOn,
                ),
                inputLockBlocked = false,
            )
            if (blocked) {
                Log.i(TAG, "sequence output blocked by guard: ${spec.type}")
                return
            }
            ActionRunner.run(context, actions, spec)
        }

        private fun readEnvironment(
            context: Context,
            config: Config,
            trigger: Trigger,
        ): TriggerEnvironment = TriggerEnvironment(
            settings = config.settings(),
            action = config.actionFor(trigger),
            locked = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked ?: false,
            levelPercent = BatteryStatus.levelPercent(context),
            saverOn = BatteryStatus.saverOn(context),
        )
    }
}
