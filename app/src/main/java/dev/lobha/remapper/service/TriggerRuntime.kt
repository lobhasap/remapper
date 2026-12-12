package dev.lobha.remapper.service

import android.app.KeyguardManager
import android.content.Context
import android.util.Log
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Config
import dev.lobha.remapper.Events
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

/**
 * The trigger-firing assembly: reads the environment snapshot once per fire,
 * then runs the one dispatcher. Both input adapters (Essential Key service,
 * gesture foreground service) are built by the factories below, so snapshot
 * assembly, the publish composite (Events bus, then rear panel, then custom
 * sequences — in that order), haptics, and action execution each live in
 * exactly one place. Sequence feeding happens at publish time, i.e. only for
 * triggers that actually fired (a step mapped to do nothing, or blocked by a
 * guard, never advances a chain) — that semantics is decided here, once.
 */
internal class TriggerRuntime(
    private val environment: (Trigger) -> TriggerEnvironment,
    private val publish: (TriggerIdentity, PublishContext) -> Unit,
    private val tickHaptics: (Int) -> Unit,
    private val runAction: (ActionSpec) -> Unit,
    private val tapShutter: () -> Boolean,
    private val log: (String) -> Unit = {},
) {

    private val dispatcher = TriggerDispatcher(publish, tickHaptics, runAction, tapShutter, log)

    /** Assembles the snapshot for [trigger] and dispatches it. Returns true when the action ran. */
    fun fire(
        input: TriggerInput,
        trigger: Trigger,
        gestureBatteryPaused: Boolean = false,
    ): Boolean {
        val env = environment(trigger)
        return dispatcher.dispatch(
            input = input,
            trigger = trigger,
            settings = env.settings,
            spec = env.action,
            locked = env.locked,
            levelPercent = env.levelPercent,
            saverOn = env.saverOn,
            gestureBatteryPaused = gestureBatteryPaused,
        )
    }

    /** Battery pre-check for adapters that must decide before consuming an input. */
    fun batteryBlocks(
        input: TriggerInput,
        settings: Settings,
        levelPercent: Int,
        saverOn: Boolean,
    ): Boolean = dispatcher.batteryBlocks(input, settings, levelPercent, saverOn)

    fun dispatchShutter(
        settings: Settings,
        locked: Boolean,
        cameraInFront: Boolean,
        downRepeatZero: Boolean,
    ): Boolean = dispatcher.dispatchShutter(settings, locked, cameraInFront, downRepeatZero)

    companion object {
        private const val TAG = "Remapper"

        /** Wiring for the Essential Key accessibility service (itself the KeyActions adapter). */
        fun forKey(context: Context, tapShutter: () -> Boolean): TriggerRuntime {
            val config = Config(context)
            return TriggerRuntime(
                environment = { trigger -> readEnvironment(context, config, trigger) },
                publish = publishComposite(context) { context as? KeyActions },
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
                publish = publishComposite(context) { KeyAccessibilityService.instance },
                tickHaptics = { Haptics.tick(context, it) },
                runAction = { spec -> ActionRunner.run(context, KeyAccessibilityService.instance, spec) },
                tapShutter = { false },
                log = { Log.i(TAG, it) },
            )
        }

        private fun publishComposite(
            context: Context,
            sequenceActions: () -> KeyActions?,
        ): (TriggerIdentity, PublishContext) -> Unit = { identity, publishContext ->
            Events.publishTrigger(identity)
            BackMatrixDisplay.onTrigger(context, identity)
            CustomSequenceEngine.onTrigger(context, identity) { spec ->
                runSequenceOutput(context, sequenceActions(), spec, publishContext)
            }
        }

        /**
         * Runs a completed sequence's output through the same guards as a
         * normal trigger action: none-action, lock-screen camera guard and
         * the battery guard. Called at publish time, i.e. after the final
         * step's own action has already run (dispatcher order).
         */
        private fun runSequenceOutput(
            context: Context,
            actions: KeyActions?,
            spec: ActionSpec,
            publishContext: PublishContext,
        ) {
            // Same per-event snapshot as the dispatch itself: no fresh
            // settings/battery/keyguard reads at publish time.
            val blocked = sequenceOutputBlocked(
                publishContext.settings, spec, publishContext.locked,
                publishContext.levelPercent,
                publishContext.saverOn,
            )
            if (blocked) {
                Log.i(TAG, "sequence output blocked by guard: ${spec.type}")
                return
            }
            ActionRunner.run(context, actions, spec)
        }

        /**
         * Pure guard decision for a sequence output: the same none-action,
         * lock-camera and battery guards a normal trigger action faces
         * (item 4 parity), extracted so the parity itself is unit-tested.
         */
        internal fun sequenceOutputBlocked(
            settings: Settings,
            spec: ActionSpec,
            locked: Boolean,
            levelPercent: Int,
            saverOn: Boolean,
        ): Boolean =
            spec.type == ActionType.NONE ||
                LockGuard.blocksAction(settings, spec.type, locked) ||
                BatteryPolicy.paused(settings, levelPercent, saverOn)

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
