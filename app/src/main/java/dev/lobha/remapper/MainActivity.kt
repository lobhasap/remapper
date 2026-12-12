package dev.lobha.remapper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.lobha.remapper.service.AccessibilityKeeper
import dev.lobha.remapper.service.GestureLifecycle
import dev.lobha.remapper.ui.RemapperScreen
import dev.lobha.remapper.ui.RemapperTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Portrait lock (manifest) stays on phones; tablets/foldables get the
        // system default so the UI uses the larger canvas sensibly.
        if (resources.configuration.smallestScreenWidthDp >= 600) {
            requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        // Recovering from a crash, a reinstall or a low-memory kill: the preference
        // says gestures should be on, so make that true again.
        GestureLifecycle.apply(this)
        // A payment pause may have outlived the process (killed while paying,
        // or rebooted): bring the watchdog + notification back.
        AccessibilityKeeper.reconcile(this)
        enableEdgeToEdge()
        setContent {
            RemapperTheme {
                RemapperScreen()
            }
        }
    }
}
