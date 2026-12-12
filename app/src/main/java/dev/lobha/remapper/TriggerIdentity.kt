package dev.lobha.remapper

/** One raw hardware event, kept only in memory for the Key test panel. */
data class KeyInfo(
    val scanCode: Int,
    val keyCode: Int,
    val deviceId: Int,
    val action: Int,
    val at: Long,
)

/**
 * Who fired. Structured identity crosses the bus instead of a display label,
 * so consumers match exhaustively on the enum — renaming a label can never
 * silently break the hero patterns or the ticker again.
 */
sealed interface TriggerIdentity {
    data class Fired(val trigger: Trigger) : TriggerIdentity
    data object CameraShutter : TriggerIdentity

    val label: String
        get() = when (this) {
            is Fired -> trigger.label
            CameraShutter -> "Camera shutter"
        }
}

/** One fired trigger with its time, kept only in memory for the hero ticker. */
data class TriggerEvent(
    val identity: TriggerIdentity,
    val at: Long,
) {
    val label: String get() = identity.label
}


