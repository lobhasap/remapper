package dev.lobha.remapper.service

import android.content.Context
import dev.lobha.remapper.Config

/**
 * One snapshot of "can actions use the Essential Key right now":
 * bound (service instance live), on-list (enabled in
 * Settings.Secure), and paused-for-payment (our own persisted flag).
 * Previously derived three different ways at action time — static
 * instance presence in the action port, a fresh Settings.Secure parse
 * in the keeper/screen/tile, and the persisted flags rebuilt by hand
 * in the tile — so the launch-or-notify decision lived locked inside
 * the Android adapter. This module owns the fact; consumers inject it
 * (action port, runtime factories via the actions provider, tile,
 * screen accessibility port).
 */
internal data class BoundKeyState(
    val bound: Boolean,
    val onList: Boolean,
    val pausedForPayment: Boolean,
)

/** What the Quick Settings tile shows for the bound-key snapshot. */
internal enum class BoundKeyTileFace { ACTIVE, PAUSED, OFF }

/**
 * Tile face derivation, preserved from the tile's hand-built mapping:
 * on-list wins (active), then our own payment pause, else off.
 */
internal fun boundKeyTileFace(state: BoundKeyState): BoundKeyTileFace = when {
    state.onList -> BoundKeyTileFace.ACTIVE
    state.pausedForPayment -> BoundKeyTileFace.PAUSED
    else -> BoundKeyTileFace.OFF
}

internal class BoundKeyResolver(
    private val boundInstance: () -> Boolean,
    private val onList: () -> Boolean,
    private val pausedForPayment: () -> Boolean,
) {

    fun snapshot(): BoundKeyState = BoundKeyState(
        bound = boundInstance(),
        onList = onList(),
        pausedForPayment = pausedForPayment(),
    )

    /**
     * True when a bound key service can perform accessibility actions
     * right now (direct background launches allowed). Independent of
     * the on-list/paused flags, matching the instance check this
     * replaces.
     */
    fun keyActionsAvailable(): Boolean = boundInstance()

    fun tileFace(): BoundKeyTileFace = boundKeyTileFace(snapshot())
}

/** Production wiring for [BoundKeyResolver] over the live process state. */
internal object BoundKeyResolvers {

    fun forContext(context: Context): BoundKeyResolver {
        // Same guarded applicationContext as the action port: unit tests
        // pass stub contexts that must never be touched beyond this.
        val app = try {
            context.applicationContext
        } catch (_: Exception) {
            context
        }
        return BoundKeyResolver(
            boundInstance = { KeyAccessibilityService.instance != null },
            onList = { KeyAccessibilityService.isEnabled(app) },
            pausedForPayment = { Config(app).pausedForPayment },
        )
    }
}
