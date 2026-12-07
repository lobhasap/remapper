package dev.lobha.remapper.action

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

object Haptics {

    /** [strength]: 0 off, 1 light, 2 medium, 3 strong. */
    fun tick(context: Context, strength: Int) {
        if (strength <= 0) return
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            val (duration, amplitude) = when (strength.coerceIn(1, 3)) {
                1 -> 10L to 70
                2 -> 18L to 150
                else -> 30L to 255
            }
            vibrator.vibrate(VibrationEffect.createOneShot(duration, amplitude))
        } catch (_: Throwable) {
            // Haptics are a nicety, never a reason to fail an action.
        }
    }
}
