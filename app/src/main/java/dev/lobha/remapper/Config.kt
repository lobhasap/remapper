package dev.lobha.remapper

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import dev.lobha.remapper.service.BatteryPolicy
import dev.lobha.remapper.service.PaymentGuard
import org.json.JSONObject

/** Which extra picker an action needs, if any. */
enum class Picker { NONE, APP }

/** Everything a trigger can do. Keep the enum stable: it is persisted by name. */
enum class ActionType(val label: String, val category: String, val picker: Picker = Picker.NONE) {
    NONE("Do nothing", "Quick"),
    TORCH("Toggle flashlight", "Quick"),
    CAMERA("Open camera", "Quick"),
    SCREENSHOT("Take screenshot", "Quick"),
    CAMERA_SHUTTER("Camera shutter", "Quick"),
    PLAY_PAUSE("Play / pause", "Media"),
    NEXT_TRACK("Next track", "Media"),
    PREV_TRACK("Previous track", "Media"),
    HOME("Go home", "Navigation"),
    BACK("Back", "Navigation"),
    RECENTS("Recent apps", "Navigation"),
    VIBRATE("Toggle vibrate", "System"),
    RINGER_CYCLE("Cycle ring / vibrate / silent", "System"),
    LOCK_SCREEN("Lock screen", "System"),
    OPEN_APP("Open an app", "Apps", Picker.APP);

    companion object {
        val categories = listOf("Quick", "Media", "Navigation", "System", "Apps")
    }
}

/** Extra input an action needs, typed instead of a string union. */
sealed interface ActionParams {
    data object None : ActionParams
    data class App(val packageName: String, val label: String) : ActionParams
}

data class ActionSpec(
    val type: ActionType = ActionType.NONE,
    val params: ActionParams = ActionParams.None,
) {
    val display: String
        get() = when (val p = params) {
            is ActionParams.App -> p.label.ifBlank { p.packageName.ifBlank { type.label } }
            ActionParams.None -> type.label
        }
}

/** Rear-panel text animation styles for custom sequences. */
enum class RearTextStyle { STATIC, SCROLL, BLINK, REVEAL }

/** A user-built chain: [steps] fired in order within [windowMs] also run [action]. Individual steps still fire their own actions. */
data class CustomSequence(
    val id: String,
    val steps: List<Trigger>,
    val action: ActionSpec,
    val rearText: String = "",
    val rearStyle: RearTextStyle = RearTextStyle.STATIC,
    val windowMs: Int = 2000,
) {
    val stepsLabel: String get() = steps.joinToString(" → ") { it.label }
}

/**
 * One-line-per-sequence storage format:
 * id|windowMs|style|rearText|steps|type|arg|label, every field URL-encoded
 * so arbitrary text/args/labels survive. Pure Kotlin, JVM-tested.
 */
object CustomSequenceCodec {

    fun encode(seq: CustomSequence): String {
        val f = ActionCodec.encode(seq.action)
        val parts = listOf(
            seq.id,
            seq.windowMs.toString(),
            seq.rearStyle.name,
            seq.rearText,
            seq.steps.joinToString(",") { it.name },
            f.type,
            f.arg,
            f.label,
        )
        return parts.joinToString("|") { java.net.URLEncoder.encode(it, "UTF-8") }
    }

    fun decode(line: String): CustomSequence? {
        val raw = line.split("|")
        if (raw.size != 8) return null
        val p = raw.map { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
        val steps = p[4].split(",").filter { it.isNotBlank() }
            .mapNotNull { runCatching { Trigger.valueOf(it) }.getOrNull() }
        if (steps.isEmpty() || p[0].isBlank()) return null
        return CustomSequence(
            id = p[0],
            steps = steps,
            action = ActionCodec.decode(p[5], p[6], p[7], ActionSpec()),
            rearText = p[3],
            rearStyle = runCatching { RearTextStyle.valueOf(p[2]) }.getOrDefault(RearTextStyle.STATIC),
            windowMs = p[1].toIntOrNull()?.coerceIn(500, 10000) ?: 2000,
        )
    }
}

/** Maps ActionSpec to the persisted fields and back; keyed by name for stability. */
object ActionCodec {

    data class Fields(val type: String, val arg: String, val label: String)

    fun encode(spec: ActionSpec): Fields {
        val app = spec.params as? ActionParams.App
        return Fields(
            type = spec.type.name,
            arg = app?.packageName.orEmpty(),
            label = app?.label.orEmpty(),
        )
    }

    fun decode(typeName: String, arg: String, label: String, fallback: ActionSpec): ActionSpec {
        val type = ActionType.entries.firstOrNull { it.name == typeName } ?: return fallback
        val params = when (type.picker) {
            Picker.APP -> ActionParams.App(arg, label)
            Picker.NONE -> ActionParams.None
        }
        return ActionSpec(type, params)
    }
}

/** A trigger is one gesture on the Essential Key, or one motion gesture. */
enum class Trigger(
    val id: String,
    val label: String,
    val group: String,
    val hint: String,
    val badge: String,
) {
    KEY_SINGLE("key.single", "Single press", "Essential Key", "One press", "1×"),
    KEY_DOUBLE("key.double", "Double press", "Essential Key", "Two presses", "2×"),
    KEY_TRIPLE("key.triple", "Triple press", "Essential Key", "Three presses", "3×"),
    KEY_LONG("key.long", "Long press", "Essential Key", "Hold for a moment", "⏱"),
    GESTURE_CHOP("gesture.chop", "Chop chop", "Motion", "Two quick shakes, Moto style", "⇅"),
    GESTURE_TWIST("gesture.twist", "Twist", "Motion", "One quick wrist twist", "↻"),
    GESTURE_FLIP("gesture.flip", "Flip face down", "Motion", "Screen down and hold", "⇩");

    companion object {
        fun keyTriggers() = entries.filter { it.group == "Essential Key" }
        fun motionTriggers() = entries.filter { it.group == "Motion" }
    }
}

/** The user-facing settings, as one immutable snapshot. */
data class Settings(
    val consumeKey: Boolean,
    val cameraShutter: Boolean,
    val gesturesEnabled: Boolean,
    val onlyWhenUnlocked: Boolean,
    val ignoreGesturesWhenLocked: Boolean,
    val ignoreCameraWhenLocked: Boolean,
    val batteryGuard: Boolean,
    val batteryGuardPercent: Int,
    val batteryGuardSaver: Boolean,
    val hapticStrength: Int,
    val chopSensitivity: Float,
    val twistSensitivity: Float,
    val keepAccessibility: Boolean,
    val paymentGuard: Boolean,
    val paymentGuardApps: Set<String>,
    val rearMatrixDisplay: Boolean,
    val rearScheduleEnabled: Boolean,
    val rearStartMinutes: Int,
    val rearEndMinutes: Int,
) {
    /** Clamps every bounded field to its single-owner bounds. */
    fun normalized(): Settings = copy(
        batteryGuardPercent = batteryGuardPercent.coerceIn(BatteryPolicy.MIN_PERCENT, BatteryPolicy.MAX_PERCENT),
        hapticStrength = hapticStrength.coerceIn(Config.HAPTIC_MIN, Config.HAPTIC_MAX),
        chopSensitivity = chopSensitivity.coerceIn(Config.SENSITIVITY_MIN, Config.SENSITIVITY_MAX),
        twistSensitivity = twistSensitivity.coerceIn(Config.SENSITIVITY_MIN, Config.SENSITIVITY_MAX),
        rearStartMinutes = rearStartMinutes.coerceIn(0, 1439),
        rearEndMinutes = rearEndMinutes.coerceIn(0, 1439),
    )

    companion object {
        /** The documented fresh-install values, mirrored by every Config default. */
        fun defaults(): Settings = Settings(
            consumeKey = true,
            cameraShutter = true,
            gesturesEnabled = false,
            onlyWhenUnlocked = false,
            ignoreGesturesWhenLocked = false,
            ignoreCameraWhenLocked = false,
            batteryGuard = false,
            batteryGuardPercent = BatteryPolicy.DEFAULT_PERCENT,
            batteryGuardSaver = true,
            hapticStrength = 2,
            chopSensitivity = 1f,
            twistSensitivity = 1f,
            keepAccessibility = false,
            paymentGuard = false,
            paymentGuardApps = PaymentGuard.PRESET_PACKAGES.toSet(),
            rearMatrixDisplay = false,
            rearScheduleEnabled = false,
            rearStartMinutes = 540,
            rearEndMinutes = 1260,
        )
    }
}

/**
 * The slice of storage Config needs, so Config itself runs on the JVM in tests.
 * One adapter wraps SharedPreferences on the phone, one is an in-memory map.
 */
interface KeyValueStore {
    fun getBoolean(key: String, def: Boolean): Boolean
    fun getInt(key: String, def: Int): Int
    fun getLong(key: String, def: Long): Long
    fun getFloat(key: String, def: Float): Float
    fun getString(key: String, def: String?): String?
    fun put(key: String, value: Boolean)
    fun put(key: String, value: Int)
    fun put(key: String, value: Long)
    fun put(key: String, value: Float)
    fun put(key: String, value: String)

    /** Batch write: one atomic commit in production, a plain loop in-memory. */
    fun putAll(values: Map<String, Any>) {
        for ((key, value) in values) {
            when (value) {
                is Boolean -> put(key, value)
                is Int -> put(key, value)
                is Long -> put(key, value)
                is Float -> put(key, value)
                is String -> put(key, value)
                else -> throw IllegalArgumentException("unsupported store value for $key")
            }
        }
    }

    fun remove(key: String)
}

/** KeyValueStore over one SharedPreferences file. */
class SharedPreferencesStore(private val prefs: SharedPreferences) : KeyValueStore {
    override fun getBoolean(key: String, def: Boolean) = prefs.getBoolean(key, def)
    override fun getInt(key: String, def: Int) = prefs.getInt(key, def)
    override fun getLong(key: String, def: Long) = prefs.getLong(key, def)
    override fun getFloat(key: String, def: Float) = prefs.getFloat(key, def)
    override fun getString(key: String, def: String?) = prefs.getString(key, def)
    override fun put(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    override fun put(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
    }

    override fun put(key: String, value: Long) {
        prefs.edit().putLong(key, value).apply()
    }

    override fun put(key: String, value: Float) {
        prefs.edit().putFloat(key, value).apply()
    }

    override fun put(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun putAll(values: Map<String, Any>) {
        val editor = prefs.edit()
        for ((key, value) in values) {
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is String -> editor.putString(key, value)
                else -> throw IllegalArgumentException("unsupported store value for $key")
            }
        }
        editor.apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }
}

/**
 * The persistence schema: every store key name and JSON field name,
 * listed exactly once. settings()/save(), the loose vars and the
 * action codec in [Config] all read from here, so renaming a key is a
 * one-line edit and a typo cannot silently split data between paths.
 */
private object Keys {
    const val CONSUME_KEY = "consume_key"
    const val CAMERA_SHUTTER_MODE = "camera_shutter_mode"
    const val GESTURES_ENABLED = "gestures_enabled"
    const val ONLY_WHEN_UNLOCKED = "only_when_unlocked"
    const val IGNORE_GESTURES_WHEN_LOCKED = "ignore_gestures_when_locked"
    const val IGNORE_CAMERA_WHEN_LOCKED = "ignore_camera_when_locked"
    const val BATTERY_GUARD = "battery_guard"
    const val BATTERY_GUARD_PERCENT = "battery_guard_percent"
    const val BATTERY_GUARD_SAVER = "battery_guard_saver"
    const val HAPTIC_STRENGTH = "haptic_strength"
    const val CHOP_SENSITIVITY = "chop_sensitivity"
    const val TWIST_SENSITIVITY = "twist_sensitivity"
    const val KEEP_ACCESSIBILITY = "keep_accessibility"
    const val PAYMENT_GUARD = "payment_guard"
    const val PAYMENT_GUARD_APPS = "payment_guard_apps"
    const val REAR_MATRIX_DISPLAY = "rear_matrix_display"
    const val REAR_SCHEDULE_ENABLED = "rear_schedule_enabled"
    const val REAR_START_MINUTES = "rear_start_minutes"
    const val REAR_END_MINUTES = "rear_end_minutes"
    const val KEY_PAUSED_FOR_PAYMENT = "key_paused_for_payment"
    const val KEY_PAUSED_FOR_PAYMENT_AT = "key_paused_for_payment_at"
    const val LONG_PRESS_MS = "long_press_ms"
    const val MULTI_PRESS_MS = "multi_press_ms"
    const val ACTIONS = "actions"
    const val SEQUENCES = "custom_sequences"

    /** JSON field names of one stored action (parse and write share them). */
    const val FIELD_TYPE = "type"
    const val FIELD_ARG = "arg"
    const val FIELD_LABEL = "label"
}

/**
 * Small persisted settings store. One SharedPreferences file behind a
 * [KeyValueStore] seam, actions serialised as JSON, one snapshot for the screen.
 */
class Config internal constructor(
    private val store: KeyValueStore,
    private val clock: () -> Long,
) {

    constructor(context: Context) : this(
        SharedPreferencesStore(
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE),
        ),
        System::currentTimeMillis,
    )










    /**
     * Opt-in: take the key service off the accessibility list while a chosen
     * payment or banking app is in front, because those apps refuse payments
     * while any unrecognized accessibility service is enabled. Needs the same
     * one-time WRITE_SECURE_SETTINGS ADB grant as [keepAccessibility].
     */
    var paymentGuard: Boolean
        get() = store.getBoolean(Keys.PAYMENT_GUARD, schemaDefaults.paymentGuard)
        set(value) = store.put(Keys.PAYMENT_GUARD, value)






    /**
     * True while the key service is off the accessibility list because Remapper
     * paused it (payment guard, tile or in-app button), as opposed to the user
     * turning it off in Settings. Cleared whenever the service is enabled again.
     */
    var pausedForPayment: Boolean
        get() = store.getBoolean(Keys.KEY_PAUSED_FOR_PAYMENT, false)
        set(value) = store.put(Keys.KEY_PAUSED_FOR_PAYMENT, value)

    /**
     * When the current payment pause began (epoch ms, 0 = not paused). Auto-resume
     * only counts activities resumed after this moment, so a stale "Settings was
     * in front earlier" event can never end a pause in its first second.
     */
    var pausedForPaymentAt: Long
        get() = store.getLong(Keys.KEY_PAUSED_FOR_PAYMENT_AT, 0L)
        set(value) = store.put(Keys.KEY_PAUSED_FOR_PAYMENT_AT, value)

    /**
     * Writes the pause flag + timestamp as one batch, so the pair is
     * never half-visible (paused=true with a stale timestamp would let
     * the watchdog resume against the wrong moment).
     */
    fun setPausedForPayment(paused: Boolean, atMs: Long) {
        store.putAll(
            mapOf(
                Keys.KEY_PAUSED_FOR_PAYMENT to paused,
                Keys.KEY_PAUSED_FOR_PAYMENT_AT to atMs,
            ),
        )
    }


    /**
     * Essential Key identity + learning (scan code, device id, armed
     * learning window) — owned by [KeyIdentity] over the same store;
     * Config no longer mirrors it in its own vars.
     */
    internal val keyIdentity: KeyIdentity = KeyIdentity(store, defaultScanCodeForDevice(), clock)

    var longPressMs: Int
        get() = store.getInt(Keys.LONG_PRESS_MS, DEFAULT_LONG_PRESS_MS)
        set(value) = store.put(Keys.LONG_PRESS_MS, value)

    var multiPressMs: Int
        get() = store.getInt(Keys.MULTI_PRESS_MS, DEFAULT_MULTI_PRESS_MS)
        set(value) = store.put(Keys.MULTI_PRESS_MS, value)



    /**
     * One immutable snapshot for the screen. This is the sole interface
     * for the snapshot fields: reads go straight to the store (no
     * per-field vars mirroring them) and [Settings.normalized] is the
     * only clamp owner. Individual vars remain only for state outside
     * the snapshot (press timings, pause flags; key identity + learning
     * live in [keyIdentity]) plus [paymentGuard], kept as the one cheap
     * single-key read for the per-window-change payment check.
     */
    fun settings(): Settings = Settings(
        consumeKey = store.getBoolean(Keys.CONSUME_KEY, schemaDefaults.consumeKey),
        cameraShutter = store.getBoolean(Keys.CAMERA_SHUTTER_MODE, schemaDefaults.cameraShutter),
        gesturesEnabled = store.getBoolean(Keys.GESTURES_ENABLED, schemaDefaults.gesturesEnabled),
        onlyWhenUnlocked = store.getBoolean(Keys.ONLY_WHEN_UNLOCKED, schemaDefaults.onlyWhenUnlocked),
        ignoreGesturesWhenLocked = store.getBoolean(
            Keys.IGNORE_GESTURES_WHEN_LOCKED,
            schemaDefaults.ignoreGesturesWhenLocked,
        ),
        ignoreCameraWhenLocked = store.getBoolean(
            Keys.IGNORE_CAMERA_WHEN_LOCKED,
            schemaDefaults.ignoreCameraWhenLocked,
        ),
        batteryGuard = store.getBoolean(Keys.BATTERY_GUARD, schemaDefaults.batteryGuard),
        batteryGuardPercent = store.getInt(
            Keys.BATTERY_GUARD_PERCENT,
            schemaDefaults.batteryGuardPercent,
        ),
        batteryGuardSaver = store.getBoolean(Keys.BATTERY_GUARD_SAVER, schemaDefaults.batteryGuardSaver),
        hapticStrength = store.getInt(Keys.HAPTIC_STRENGTH, schemaDefaults.hapticStrength),
        chopSensitivity = store.getFloat(Keys.CHOP_SENSITIVITY, schemaDefaults.chopSensitivity),
        twistSensitivity = store.getFloat(Keys.TWIST_SENSITIVITY, schemaDefaults.twistSensitivity),
        keepAccessibility = store.getBoolean(Keys.KEEP_ACCESSIBILITY, schemaDefaults.keepAccessibility),
        paymentGuard = paymentGuard,
        paymentGuardApps = parsePaymentGuardApps(store.getString(Keys.PAYMENT_GUARD_APPS, null)),
        rearMatrixDisplay = store.getBoolean(Keys.REAR_MATRIX_DISPLAY, schemaDefaults.rearMatrixDisplay),
        rearScheduleEnabled = store.getBoolean(
            Keys.REAR_SCHEDULE_ENABLED,
            schemaDefaults.rearScheduleEnabled,
        ),
        rearStartMinutes = store.getInt(Keys.REAR_START_MINUTES, schemaDefaults.rearStartMinutes),
        rearEndMinutes = store.getInt(Keys.REAR_END_MINUTES, schemaDefaults.rearEndMinutes),
    ).normalized()

    private fun parsePaymentGuardApps(raw: String?): Set<String> {
        if (raw == null) return schemaDefaults.paymentGuardApps
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    fun save(settings: Settings) {
        val n = settings.normalized()
        store.putAll(
            mapOf(
                Keys.CONSUME_KEY to n.consumeKey,
                Keys.CAMERA_SHUTTER_MODE to n.cameraShutter,
                Keys.GESTURES_ENABLED to n.gesturesEnabled,
                Keys.ONLY_WHEN_UNLOCKED to n.onlyWhenUnlocked,
                Keys.IGNORE_GESTURES_WHEN_LOCKED to n.ignoreGesturesWhenLocked,
                Keys.IGNORE_CAMERA_WHEN_LOCKED to n.ignoreCameraWhenLocked,
                Keys.BATTERY_GUARD to n.batteryGuard,
                Keys.BATTERY_GUARD_PERCENT to n.batteryGuardPercent,
                Keys.BATTERY_GUARD_SAVER to n.batteryGuardSaver,
                Keys.HAPTIC_STRENGTH to n.hapticStrength,
                Keys.CHOP_SENSITIVITY to n.chopSensitivity,
                Keys.TWIST_SENSITIVITY to n.twistSensitivity,
                Keys.KEEP_ACCESSIBILITY to n.keepAccessibility,
                Keys.PAYMENT_GUARD to n.paymentGuard,
                Keys.PAYMENT_GUARD_APPS to n.paymentGuardApps.joinToString(","),
                Keys.REAR_MATRIX_DISPLAY to n.rearMatrixDisplay,
                Keys.REAR_SCHEDULE_ENABLED to n.rearScheduleEnabled,
                Keys.REAR_START_MINUTES to n.rearStartMinutes,
                Keys.REAR_END_MINUTES to n.rearEndMinutes,
            ),
        )
    }

    fun actionFor(trigger: Trigger): ActionSpec {
        val raw = store.getString(Keys.ACTIONS, null)
        val all = synchronized(parseLock) {
            val cached = cachedActions
            if (cached != null && cachedActionsRaw == raw) {
                cached
            } else {
                parseAllActions(raw).also {
                    cachedActions = it
                    cachedActionsRaw = raw
                }
            }
        }
        return all[trigger] ?: defaults[trigger] ?: ActionSpec()
    }

    private fun parseAllActions(raw: String?): Map<Trigger, ActionSpec> {
        if (raw == null) return defaults
        return try {
            val root = JSONObject(raw)
            Trigger.entries.associateWith { trigger ->
                val fallback = defaults[trigger] ?: ActionSpec()
                val obj = root.optJSONObject(trigger.id) ?: return@associateWith fallback
                ActionCodec.decode(
                    typeName = obj.optString(Keys.FIELD_TYPE),
                    arg = obj.optString(Keys.FIELD_ARG),
                    label = obj.optString(Keys.FIELD_LABEL),
                    fallback = fallback,
                )
            }
        } catch (_: Exception) {
            defaults
        }
    }

    fun setAction(trigger: Trigger, spec: ActionSpec) {
        val root = try {
            JSONObject(store.getString(Keys.ACTIONS, "{}") ?: "{}")
        } catch (_: Exception) {
            JSONObject()
        }
        val fields = ActionCodec.encode(spec)
        root.put(
            trigger.id,
            JSONObject()
                .put(Keys.FIELD_TYPE, fields.type)
                .put(Keys.FIELD_ARG, fields.arg)
                .put(Keys.FIELD_LABEL, fields.label),
        )
        store.put(Keys.ACTIONS, root.toString())
    }

    fun resetActions() {
        store.remove(Keys.ACTIONS)
    }

    fun customSequences(): List<CustomSequence> {
        val raw = store.getString(Keys.SEQUENCES, null)
        synchronized(parseLock) {
            val cached = cachedSequences
            if (cached != null && cachedSequencesRaw == raw) return cached
            val parsed = raw?.split("\n")?.mapNotNull { CustomSequenceCodec.decode(it) } ?: emptyList()
            cachedSequences = parsed
            cachedSequencesRaw = raw
            return parsed
        }
    }

    fun saveCustomSequences(sequences: List<CustomSequence>) {
        store.put(Keys.SEQUENCES, sequences.joinToString("\n") { CustomSequenceCodec.encode(it) })
    }

    companion object {
        private const val PREFS = "remapper"

        /** The single schema owner for defaults: every store var reads its fallback from here. */
        val schemaDefaults: Settings = Settings.defaults()

        /** Nothing Phone (3) / (3a) Essential Key: KeyEvent.KEYCODE_UNKNOWN + scanCode 250. */
        const val DEFAULT_SCAN_CODE = 250

        /**
         * Pre-Learn default identity for this device: the Nothing-family
         * scan code on Nothing phones, 0 (no identity — matcher never
         * matches) everywhere else until Learn captures a key. Shared
         * brand check with the glyph segment fallback's intent: plain
         * Build fields, safe on any device (null-safe via equals).
         */
        fun defaultScanCodeForDevice(): Int =
            if (Build.MANUFACTURER.equals("Nothing", ignoreCase = true) ||
                Build.BRAND.equals("Nothing", ignoreCase = true)
            ) {
                DEFAULT_SCAN_CODE
            } else {
                0
            }

        /** Press-timing defaults (not Settings fields; owned here with the other schema defaults). */
        const val DEFAULT_LONG_PRESS_MS = 450
        const val DEFAULT_MULTI_PRESS_MS = 320

        /** Haptic strength bounds (0 = off … 3 = strong). Single owner for clamp + UI. */
        const val HAPTIC_MIN = 0
        const val HAPTIC_MAX = 3

        /** Gesture sensitivity bounds. Single owner for clamp + slider range. */
        const val SENSITIVITY_MIN = 0.6f
        const val SENSITIVITY_MAX = 1.8f

        private val defaults = mapOf(
            Trigger.KEY_SINGLE to ActionSpec(ActionType.NONE),
            Trigger.KEY_DOUBLE to ActionSpec(ActionType.TORCH),
            Trigger.KEY_TRIPLE to ActionSpec(ActionType.NONE),
            Trigger.KEY_LONG to ActionSpec(ActionType.SCREENSHOT),
            Trigger.GESTURE_CHOP to ActionSpec(ActionType.TORCH),
            Trigger.GESTURE_TWIST to ActionSpec(ActionType.CAMERA),
            Trigger.GESTURE_FLIP to ActionSpec(ActionType.RINGER_CYCLE),
        )

        // Process-wide parse caches, keyed by the raw stored string: Config
        // instances are created freely (services, UI store, per-trigger
        // reads), so the cache lives on the companion and any write changes
        // the raw string and invalidates naturally on next read.
        private val parseLock = Any()
        @Volatile private var cachedActions: Map<Trigger, ActionSpec>? = null
        @Volatile private var cachedActionsRaw: String? = null
        @Volatile private var cachedSequences: List<CustomSequence>? = null
        @Volatile private var cachedSequencesRaw: String? = null
    }
}
