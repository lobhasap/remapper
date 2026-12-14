package dev.lobha.remapper.action

/** System-wide navigation an accessibility service can perform. */
enum class GlobalAction { HOME, BACK, RECENTS, LOCK_SCREEN, SCREENSHOT }

/**
 * The accessibility capabilities actions need, without the service type.
 * Implemented by KeyAccessibilityService, faked in tests.
 */
interface KeyActions {
    fun global(action: GlobalAction): Boolean

    /** Captures the screen through the accessibility API and saves it. */
    fun captureScreen(): Boolean

    /** Taps the camera shutter on screen, if there is one. */
    fun tapShutter(): Boolean

    /**
     * Whether a camera app is currently in front. Default false:
     * adapters that cannot tell must not let actions tap blindly.
     */
    fun isCameraInFront(): Boolean = false
}
