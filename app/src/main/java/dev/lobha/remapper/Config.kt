package dev.lobha.remapper

import android.content.Context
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

/**
 * Small persisted settings store. Deliberately dependency-free: one SharedPreferences
 * file, actions serialised as JSON, two entries per gesture.
 */
class Config(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("remapper", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", true)
        set(value) = prefs.edit().putBoolean("enabled", value).apply()

    /** When true, the accessibility service swallows the key so Nothing OS never sees it. */
    var consumeKey: Boolean
        get() = prefs.getBoolean("consume_key", true)
        set(value) = prefs.edit().putBoolean("consume_key", value).apply()

    var haptics: Boolean
        get() = prefs.getBoolean("haptics", true)
        set(value) = prefs.edit().putBoolean("haptics", value).apply()

    /** 0 = off, 1 = light, 2 = medium, 3 = strong. */
    var hapticStrength: Int
        get() = prefs.getInt("haptic_strength", 2)
        set(value) = prefs.edit().putInt("haptic_strength", value.coerceIn(0, 3)).apply()

    /** Safety for pocket presses: ignore the Essential Key while the lock screen is up. */
    var onlyWhenUnlocked: Boolean
        get() = prefs.getBoolean("only_when_unlocked", false)
        set(value) = prefs.edit().putBoolean("only_when_unlocked", value).apply()

    /**
     * Opt-in: re-enable the accessibility service after an app update or reboot.
     * Needs WRITE_SECURE_SETTINGS, which can only be granted over ADB.
     */
    var keepAccessibility: Boolean
        get() = prefs.getBoolean("keep_accessibility", false)
        set(value) = prefs.edit().putBoolean("keep_accessibility", value).apply()

    /** While a camera app is in front, turn any Essential Key press into a shutter tap. */
    var cameraShutterMode: Boolean
        get() = prefs.getBoolean("camera_shutter_mode", true)
        set(value) = prefs.edit().putBoolean("camera_shutter_mode", value).apply()

    var scanCode: Int
        get() = prefs.getInt("scan_code", DEFAULT_SCAN_CODE)
        set(value) = prefs.edit().putInt("scan_code", value).apply()

    var deviceId: Int
        get() = prefs.getInt("device_id", 0)
        set(value) = prefs.edit().putInt("device_id", value).apply()

    var longPressMs: Int
        get() = prefs.getInt("long_press_ms", 450)
        set(value) = prefs.edit().putInt("long_press_ms", value).apply()

    var multiPressMs: Int
        get() = prefs.getInt("multi_press_ms", 320)
        set(value) = prefs.edit().putInt("multi_press_ms", value).apply()

    var gesturesEnabled: Boolean
        get() = prefs.getBoolean("gestures_enabled", false)
        set(value) = prefs.edit().putBoolean("gestures_enabled", value).apply()

    var chopSensitivity: Float
        get() = prefs.getFloat("chop_sensitivity", 1f)
        set(value) = prefs.edit().putFloat("chop_sensitivity", value).apply()

    var twistSensitivity: Float
        get() = prefs.getFloat("twist_sensitivity", 1f)
        set(value) = prefs.edit().putFloat("twist_sensitivity", value).apply()

    /** Arms "press the key now so the app can learn its scan code". Expires after 20s. */
    var learning: Boolean
        get() = prefs.getBoolean("learning", false) &&
            System.currentTimeMillis() - prefs.getLong("learning_at", 0L) < 20_000L
        set(value) {
            prefs.edit()
                .putBoolean("learning", value)
                .putLong("learning_at", System.currentTimeMillis())
                .apply()
        }

    fun actionFor(trigger: Trigger): ActionSpec {
        val fallback = defaults[trigger] ?: ActionSpec()
        val raw = prefs.getString(KEY_ACTIONS, null) ?: return fallback
        return try {
            val obj = JSONObject(raw).optJSONObject(trigger.id) ?: return fallback
            ActionCodec.decode(
                typeName = obj.optString("type"),
                arg = obj.optString("arg"),
                label = obj.optString("label"),
                fallback = fallback,
            )
        } catch (_: Exception) {
            fallback
        }
    }

    fun setAction(trigger: Trigger, spec: ActionSpec) {
        val root = try {
            JSONObject(prefs.getString(KEY_ACTIONS, "{}") ?: "{}")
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
        prefs.edit().putString(KEY_ACTIONS, root.toString()).apply()
    }

    fun resetActions() {
        prefs.edit().remove(KEY_ACTIONS).apply()
    }

    companion object {
        private const val KEY_ACTIONS = "actions"

        /** Nothing Phone (3) / (3a) Essential Key: KeyEvent.KEYCODE_UNKNOWN + scanCode 250. */
        const val DEFAULT_SCAN_CODE = 250

        private val defaults = mapOf(
            Trigger.KEY_SINGLE to ActionSpec(ActionType.NONE),
            Trigger.KEY_DOUBLE to ActionSpec(ActionType.TORCH),
            Trigger.KEY_TRIPLE to ActionSpec(ActionType.NONE),
            Trigger.KEY_LONG to ActionSpec(ActionType.SCREENSHOT),
            Trigger.GESTURE_CHOP to ActionSpec(ActionType.TORCH),
            Trigger.GESTURE_TWIST to ActionSpec(ActionType.CAMERA),
            Trigger.GESTURE_FLIP to ActionSpec(ActionType.RINGER_CYCLE),
        )
    }
}
