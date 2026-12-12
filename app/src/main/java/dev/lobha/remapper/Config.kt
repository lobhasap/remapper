package dev.lobha.remapper

import android.content.Context
import android.content.SharedPreferences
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
    KEY_SINGLE("key.single", "Single press", "Essential Key", "One tap", "1×"),
    KEY_DOUBLE("key.double", "Double press", "Essential Key", "Two taps", "2×"),
    KEY_TRIPLE("key.triple", "Triple press", "Essential Key", "Three taps", "3×"),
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

    /** When true, the accessibility service swallows the key so Nothing OS never sees it. */
    var consumeKey: Boolean
        get() = store.getBoolean("consume_key", schemaDefaults.consumeKey)
        set(value) = store.put("consume_key", value)

    /** 0 = off, 1 = light, 2 = medium, 3 = strong. */
    var hapticStrength: Int
        get() = store.getInt("haptic_strength", schemaDefaults.hapticStrength).coerceIn(HAPTIC_MIN, HAPTIC_MAX)
        set(value) = store.put("haptic_strength", value.coerceIn(HAPTIC_MIN, HAPTIC_MAX))

    /** Safety for pocket presses: ignore the Essential Key while the lock screen is up. */
    var onlyWhenUnlocked: Boolean
        get() = store.getBoolean("only_when_unlocked", schemaDefaults.onlyWhenUnlocked)
        set(value) = store.put("only_when_unlocked", value)

    /** Safety for pocket gestures: ignore chop, twist and flip while the lock screen is up. */
    var ignoreGesturesWhenLocked: Boolean
        get() = store.getBoolean("ignore_gestures_when_locked", schemaDefaults.ignoreGesturesWhenLocked)
        set(value) = store.put("ignore_gestures_when_locked", value)

    /** Keep the camera in your pocket: the "Open camera" action does nothing while locked. */
    var ignoreCameraWhenLocked: Boolean
        get() = store.getBoolean("ignore_camera_when_locked", schemaDefaults.ignoreCameraWhenLocked)
        set(value) = store.put("ignore_camera_when_locked", value)

    /** Pause the whole remapper when the battery drops to or below [batteryGuardPercent]. */
    var batteryGuard: Boolean
        get() = store.getBoolean("battery_guard", schemaDefaults.batteryGuard)
        set(value) = store.put("battery_guard", value)

    /** Low-battery limit in percent, clamped to the BatteryPolicy bounds. */
    var batteryGuardPercent: Int
        get() = store.getInt("battery_guard_percent", schemaDefaults.batteryGuardPercent)
            .coerceIn(BatteryPolicy.MIN_PERCENT, BatteryPolicy.MAX_PERCENT)
        set(value) = store.put(
            "battery_guard_percent",
            value.coerceIn(BatteryPolicy.MIN_PERCENT, BatteryPolicy.MAX_PERCENT),
        )

    /** Battery Saver is Android telling you to save power, so respect it by default. */
    var batteryGuardSaver: Boolean
        get() = store.getBoolean("battery_guard_saver", schemaDefaults.batteryGuardSaver)
        set(value) = store.put("battery_guard_saver", value)

    /**
     * Opt-in: re-enable the accessibility service after an app update or reboot.
     * Needs WRITE_SECURE_SETTINGS, which can only be granted over ADB.
     */
    var keepAccessibility: Boolean
        get() = store.getBoolean("keep_accessibility", schemaDefaults.keepAccessibility)
        set(value) = store.put("keep_accessibility", value)

    /**
     * Opt-in: take the key service off the accessibility list while a chosen
     * payment or banking app is in front, because those apps refuse payments
     * while any unrecognized accessibility service is enabled. Needs the same
     * one-time WRITE_SECURE_SETTINGS ADB grant as [keepAccessibility].
     */
    var paymentGuard: Boolean
        get() = store.getBoolean("payment_guard", schemaDefaults.paymentGuard)
        set(value) = store.put("payment_guard", value)

    /** Only flash the rear panel inside the daily window below. Off by default (any time). */
    var rearScheduleEnabled: Boolean
        get() = store.getBoolean("rear_schedule_enabled", schemaDefaults.rearScheduleEnabled)
        set(value) = store.put("rear_schedule_enabled", value)

    /** Window start, minutes from midnight (540 = 09:00). */
    var rearStartMinutes: Int
        get() = store.getInt("rear_start_minutes", schemaDefaults.rearStartMinutes).coerceIn(0, 1439)
        set(value) = store.put("rear_start_minutes", value.coerceIn(0, 1439))

    /** Window end, minutes from midnight (1260 = 21:00). Start after end means overnight. */
    var rearEndMinutes: Int
        get() = store.getInt("rear_end_minutes", schemaDefaults.rearEndMinutes).coerceIn(0, 1439)
        set(value) = store.put("rear_end_minutes", value.coerceIn(0, 1439))

    /** Flash the last action's pattern on the rear Glyph Matrix panel. Off by default. */
    var rearMatrixDisplay: Boolean
        get() = store.getBoolean("rear_matrix_display", schemaDefaults.rearMatrixDisplay)
        set(value) = store.put("rear_matrix_display", value)

    /** Packages that pause the key service. Defaults to the known UPI apps. */
    var paymentGuardApps: Set<String>
        get() {
            val raw = store.getString("payment_guard_apps", null)
                ?: return schemaDefaults.paymentGuardApps
            return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        }
        set(value) = store.put("payment_guard_apps", value.joinToString(","))

    /**
     * True while the key service is off the accessibility list because Remapper
     * paused it (payment guard, tile or in-app button), as opposed to the user
     * turning it off in Settings. Cleared whenever the service is enabled again.
     */
    var pausedForPayment: Boolean
        get() = store.getBoolean("key_paused_for_payment", false)
        set(value) = store.put("key_paused_for_payment", value)

    /**
     * When the current payment pause began (epoch ms, 0 = not paused). Auto-resume
     * only counts activities resumed after this moment, so a stale "Settings was
     * in front earlier" event can never end a pause in its first second.
     */
    var pausedForPaymentAt: Long
        get() = store.getLong("key_paused_for_payment_at", 0L)
        set(value) = store.put("key_paused_for_payment_at", value)

    /** While a camera app is in front, turn any Essential Key press into a shutter tap. */
    var cameraShutterMode: Boolean
        get() = store.getBoolean("camera_shutter_mode", schemaDefaults.cameraShutter)
        set(value) = store.put("camera_shutter_mode", value)

    var scanCode: Int
        get() = store.getInt("scan_code", DEFAULT_SCAN_CODE)
        set(value) = store.put("scan_code", value)

    var deviceId: Int
        get() = store.getInt("device_id", 0)
        set(value) = store.put("device_id", value)

    var longPressMs: Int
        get() = store.getInt("long_press_ms", 450)
        set(value) = store.put("long_press_ms", value)

    var multiPressMs: Int
        get() = store.getInt("multi_press_ms", 320)
        set(value) = store.put("multi_press_ms", value)

    var gesturesEnabled: Boolean
        get() = store.getBoolean("gestures_enabled", schemaDefaults.gesturesEnabled)
        set(value) = store.put("gestures_enabled", value)

    var chopSensitivity: Float
        get() = store.getFloat("chop_sensitivity", schemaDefaults.chopSensitivity)
            .coerceIn(SENSITIVITY_MIN, SENSITIVITY_MAX)
        set(value) = store.put(
            "chop_sensitivity",
            value.coerceIn(SENSITIVITY_MIN, SENSITIVITY_MAX),
        )

    var twistSensitivity: Float
        get() = store.getFloat("twist_sensitivity", schemaDefaults.twistSensitivity)
            .coerceIn(SENSITIVITY_MIN, SENSITIVITY_MAX)
        set(value) = store.put(
            "twist_sensitivity",
            value.coerceIn(SENSITIVITY_MIN, SENSITIVITY_MAX),
        )

    /** Arms "press the key now so the app can learn its scan code". Expires after 20s. */
    var learning: Boolean
        get() = store.getBoolean("learning", false) &&
            clock() - store.getLong("learning_at", 0L) < 20_000L
        set(value) {
            store.put("learning", value)
            store.put("learning_at", clock())
        }

    /** One immutable snapshot for the screen, so a new setting touches one data class. */
    fun settings(): Settings = Settings(
        consumeKey = consumeKey,
        cameraShutter = cameraShutterMode,
        gesturesEnabled = gesturesEnabled,
        onlyWhenUnlocked = onlyWhenUnlocked,
        ignoreGesturesWhenLocked = ignoreGesturesWhenLocked,
        ignoreCameraWhenLocked = ignoreCameraWhenLocked,
        batteryGuard = batteryGuard,
        batteryGuardPercent = batteryGuardPercent,
        batteryGuardSaver = batteryGuardSaver,
        hapticStrength = hapticStrength,
        chopSensitivity = chopSensitivity,
        twistSensitivity = twistSensitivity,
        keepAccessibility = keepAccessibility,
        paymentGuard = paymentGuard,
        paymentGuardApps = paymentGuardApps,
        rearMatrixDisplay = rearMatrixDisplay,
        rearScheduleEnabled = rearScheduleEnabled,
        rearStartMinutes = rearStartMinutes,
        rearEndMinutes = rearEndMinutes,
    )

    fun save(settings: Settings) {
        val n = settings.normalized()
        store.putAll(
            mapOf(
                "consume_key" to n.consumeKey,
                "camera_shutter_mode" to n.cameraShutter,
                "gestures_enabled" to n.gesturesEnabled,
                "only_when_unlocked" to n.onlyWhenUnlocked,
                "ignore_gestures_when_locked" to n.ignoreGesturesWhenLocked,
                "ignore_camera_when_locked" to n.ignoreCameraWhenLocked,
                "battery_guard" to n.batteryGuard,
                "battery_guard_percent" to n.batteryGuardPercent,
                "battery_guard_saver" to n.batteryGuardSaver,
                "haptic_strength" to n.hapticStrength,
                "chop_sensitivity" to n.chopSensitivity,
                "twist_sensitivity" to n.twistSensitivity,
                "keep_accessibility" to n.keepAccessibility,
                "payment_guard" to n.paymentGuard,
                "payment_guard_apps" to n.paymentGuardApps.joinToString(","),
                "rear_matrix_display" to n.rearMatrixDisplay,
                "rear_schedule_enabled" to n.rearScheduleEnabled,
                "rear_start_minutes" to n.rearStartMinutes,
                "rear_end_minutes" to n.rearEndMinutes,
            ),
        )
    }

    fun actionFor(trigger: Trigger): ActionSpec {
        val raw = store.getString(KEY_ACTIONS, null)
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
                    typeName = obj.optString("type"),
                    arg = obj.optString("arg"),
                    label = obj.optString("label"),
                    fallback = fallback,
                )
            }
        } catch (_: Exception) {
            defaults
        }
    }

    fun setAction(trigger: Trigger, spec: ActionSpec) {
        val root = try {
            JSONObject(store.getString(KEY_ACTIONS, "{}") ?: "{}")
        } catch (_: Exception) {
            JSONObject()
        }
        val fields = ActionCodec.encode(spec)
        root.put(
            trigger.id,
            JSONObject()
                .put("type", fields.type)
                .put("arg", fields.arg)
                .put("label", fields.label),
        )
        store.put(KEY_ACTIONS, root.toString())
    }

    fun resetActions() {
        store.remove(KEY_ACTIONS)
    }

    fun customSequences(): List<CustomSequence> {
        val raw = store.getString(KEY_SEQUENCES, null)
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
        store.put(KEY_SEQUENCES, sequences.joinToString("\n") { CustomSequenceCodec.encode(it) })
    }

    companion object {
        private const val PREFS = "remapper"
        private const val KEY_ACTIONS = "actions"
        private const val KEY_SEQUENCES = "custom_sequences"

        /** The single schema owner for defaults: every store var reads its fallback from here. */
        val schemaDefaults: Settings = Settings.defaults()

        /** Nothing Phone (3) / (3a) Essential Key: KeyEvent.KEYCODE_UNKNOWN + scanCode 250. */
        const val DEFAULT_SCAN_CODE = 250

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
