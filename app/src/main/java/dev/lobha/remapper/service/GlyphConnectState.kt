package dev.lobha.remapper.service

/**
 * The connect lifecycle shared by both Glyph panel adapters (matrix and
 * segments): a pending-callback queue, one in-flight init at a time, and
 * failure/disconnect clearing so the next connect retries instead of
 * wedging on a dead manager. Pure state machine — the adapters own the
 * SDK calls (manager creation, register, init) and report outcomes here.
 *
 * Lives in the main source set (not the glyph flavor) so it compiles and
 * is unit-tested under both the GDK and stub builds.
 */
internal class GlyphConnectState {

    private var initialized = false
    private var connected = false
    private val pendingCallbacks = mutableListOf<() -> Unit>()

    /**
     * Queues [onConnected] until the panel connects. Returns true when the
     * caller should start init now (first caller, or the first after a
     * failure/disconnect); false when already connected (the callback ran
     * immediately) or init is already in flight.
     */
    fun enqueue(onConnected: () -> Unit): Boolean {
        if (connected) {
            onConnected()
            return false
        }
        pendingCallbacks += onConnected
        if (initialized) return false
        initialized = true
        return true
    }

    /** Register succeeded: flush queued callbacks in order. */
    fun onConnectedSuccess() {
        connected = true
        val callbacks = pendingCallbacks.toList()
        pendingCallbacks.clear()
        callbacks.forEach { it() }
    }

    /** Register failed, init threw, or the service disconnected: clear everything so the next enqueue re-inits. */
    fun onFailure() {
        connected = false
        initialized = false
        pendingCallbacks.clear()
    }
}
