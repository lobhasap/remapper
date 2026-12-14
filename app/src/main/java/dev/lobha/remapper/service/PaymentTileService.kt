package dev.lobha.remapper.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.lobha.remapper.Config

/**
 * Quick Settings tile for the Essential Key service: one tap takes it off the
 * accessibility list before a payment, one tap puts it back afterwards. Works
 * with the same WRITE_SECURE_SETTINGS grant as the payment guard; without the
 * grant the tap opens Accessibility Settings instead, so the manual path
 * always exists.
 */
class PaymentTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        AccessibilityKeeper.reconciler(this).onTileListening()
        refresh()
    }

    override fun onClick() {
        super.onClick()
        val handled = AccessibilityKeeper.toggle(this)
        if (!handled) openAccessibilitySettings()
        refresh()
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val face = BoundKeyResolvers.forContext(this).tileFace()
        tile.state = if (face == BoundKeyTileFace.ACTIVE) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Remapper key"
        tile.subtitle = when (face) {
            BoundKeyTileFace.ACTIVE -> "Tap to pause for payments"
            BoundKeyTileFace.PAUSED -> "Paused — tap to resume"
            BoundKeyTileFace.OFF -> "Off — tap for Settings"
        }
        tile.updateTile()
    }

    // The PendingIntent overload needs API 34; the legacy Intent overload is
    // only reached below that, where it is still the supported API.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pending)
        } else {
            startActivityAndCollapse(intent)
        }
    }
}
