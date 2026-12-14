package dev.lobha.remapper.service

/**
 * The one owner of process-start reconciliation sequences: "make the
 * stored preferences true again" after boot, activity start, tile
 * listening and screen resume. Previously each entry point hand-wired
 * a different subset — boot did restore+reconcile+gesture-sync,
 * activity start did gesture-sync+reconcile, the tile did reconcile
 * only and rebuilt its snapshot by hand, screen resume synced
 * gestures through the state holder — so adding an entry point meant
 * re-deriving the correct subset from four files. The per-entry
 * sequences (and their current ordering) now live here, over the
 * existing guardian and gesture-lifecycle ports; entry points are
 * single calls.
 */
class ProcessReconciler(
    private val restoreAccessibility: () -> Boolean,
    private val reconcilePaused: () -> Unit,
    private val gesturesEnabledPref: () -> Boolean,
    private val applyGestures: (Boolean) -> Unit,
) {

    /** Boot / package-replaced: restore the key service, reconcile any stranded payment pause, sync the listener. */
    fun onBoot() {
        restoreAccessibility()
        reconcilePaused()
        syncFromPref()
    }

    /** Activity start (crash/install/low-memory recovery): sync the listener, reconcile any stranded pause. */
    fun onActivityStart() {
        syncFromPref()
        reconcilePaused()
    }

    /** Tile listening: reconcile only — the tile refreshes its own face afterwards. */
    fun onTileListening() {
        reconcilePaused()
    }

    /** Screen resume (via the state holder's refresh): sync the listener to the stored preference. */
    fun onScreenResume() = syncFromPref()

    /** Syncs the listener to an explicit [enabled] verdict (settings edits already persisted). */
    fun syncGestures(enabled: Boolean) = applyGestures(enabled)

    private fun syncFromPref() = applyGestures(gesturesEnabledPref())
}
