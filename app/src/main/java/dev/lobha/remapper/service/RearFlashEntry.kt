package dev.lobha.remapper.service

import dev.lobha.remapper.CustomSequence
import dev.lobha.remapper.Trigger
import dev.lobha.remapper.TriggerIdentity

/**
 * The rear-flash entry module above [RearPanelPlayer]: supported-check,
 * the automatic-flash entry gate, and frame-source selection for every
 * entry point (fired trigger, preview, completed custom sequence) —
 * previously each entry in BackMatrixDisplay repeated the supported
 * check (uncached device-identity SDK calls per trigger) and copied
 * the entry-gate block, frame selection was scattered, and none of
 * the composition was reachable from a JVM test. Ports are injected
 * (supported probe, clock minutes, text rasterizer, playback), so the
 * whole entry composition is testable without Context/Bitmap/Handler.
 *
 * The documented double evaluation is preserved: this module makes
 * the cheap entry decision from the firing event's snapshot; the
 * player's per-frame live re-check remains the dynamic gate.
 */
internal class RearFlashEntry(
    private val supportedPort: () -> Boolean,
    private val nowMinutes: () -> Int,
    private val renderText: (String, Int) -> List<List<Float>>,
    private val play: (List<List<RearCell>>, RearPlayMode) -> Unit,
    private val log: (String) -> Unit = {},
    /** Logical matrix length for text frames (actual panel, or 25 for segments). */
    private val panelLength: () -> Int = { REAR_MATRIX_SIZE },
) {

    /** Device support is a static hardware fact; probe once per process. */
    private val supportedCached: Boolean by lazy { supportedPort() }

    /**
     * Plays [identity]'s locked animation when the rear-matrix setting
     * is on and the battery guard is not pausing. Key/gesture fires
     * only. When [snapshot] is present (the normal publish path) the
     * entry gate is decided from that event snapshot; without it
     * (practice) the player's live gate alone decides.
     */
    fun onTrigger(identity: TriggerIdentity, snapshot: GuardSignals?) {
        if (identity !is TriggerIdentity.Fired) return
        if (!automaticAllowed(snapshot) {
            "blocked rear=${snapshot?.settings?.rearMatrixDisplay}" +
                " level=${snapshot?.levelPercent} saver=${snapshot?.saverOn}"
        }) {
            return
        }
        play(RearAnimations.framesFor(identity.trigger), RearPlayMode.AUTOMATIC)
    }

    /** Plays the double-press animation once, for checking the panel works. Ignores the toggle, respects the battery guard (player-side). */
    fun preview() {
        if (!supportedCached) return
        play(RearAnimations.framesFor(Trigger.KEY_DOUBLE), RearPlayMode.PREVIEW)
    }

    /**
     * Plays a completed custom sequence's rear animation: its text in
     * the chosen style, or the double-press animation when no text was
     * set. Gated by the rear toggle, battery guard and daily schedule
     * like automatic flashes.
     */
    fun showCustom(seq: CustomSequence, snapshot: GuardSignals?) {
        if (!automaticAllowed(snapshot) { "custom blocked by rear entry gate" }) return
        play(customFrames(seq), RearPlayMode.AUTOMATIC)
    }

    /** Frame source for a completed sequence: blank text falls back to the double-press pattern. */
    internal fun customFrames(seq: CustomSequence): List<List<RearCell>> =
        if (seq.rearText.isBlank()) {
            RearAnimations.framesFor(Trigger.KEY_DOUBLE)
        } else {
            val length = panelLength().takeIf { it > 0 } ?: REAR_MATRIX_SIZE
            RearTextFrames.frames(
                style = seq.rearStyle,
                source = renderText(seq.rearText, length),
                panelLength = length,
                direction = rearTextDirection(seq.rearText),
            )
        }

    /**
     * The one entry gate for automatic flashes: supported device, then
     * (when an event snapshot is supplied) toggle + battery + schedule
     * from that snapshot. Without a snapshot the player's live gate
     * alone decides (practice).
     */
    private fun automaticAllowed(snapshot: GuardSignals?, blockedLog: () -> String): Boolean {
        if (!supportedCached) return false
        if (snapshot != null &&
            !rearEntryAllowed(
                snapshot.settings,
                snapshot.levelPercent,
                snapshot.saverOn,
                nowMinutes(),
            )
        ) {
            log(blockedLog())
            return false
        }
        return true
    }
}
