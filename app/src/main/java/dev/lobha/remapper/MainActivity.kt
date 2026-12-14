package dev.lobha.remapper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.lobha.remapper.service.AccessibilityKeeper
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
        // Recovering from a crash, a reinstall or a low-memory kill: sync the
        // gesture listener to the preference and bring back any payment
        // watchdog/notification that outlived the process.
        AccessibilityKeeper.reconciler(this).onActivityStart()
        enableEdgeToEdge()
        setContent {
            RemapperTheme {
                RemapperScreen()
            }
        }
    }
}
