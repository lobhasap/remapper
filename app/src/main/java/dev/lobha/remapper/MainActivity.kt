package dev.lobha.remapper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.lobha.remapper.service.GestureService
import dev.lobha.remapper.ui.RemapperScreen
import dev.lobha.remapper.ui.RemapperTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Recovering from a crash, a reinstall or a low-memory kill: the preference
        // says gestures should be on, so make that true again.
        if (Config(this).gesturesEnabled) GestureService.start(this)
        enableEdgeToEdge()
        setContent {
            RemapperTheme {
                RemapperScreen()
            }
        }
    }
}
