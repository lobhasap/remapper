package dev.lobha.remapper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.lobha.remapper.ui.RemapperScreen
import dev.lobha.remapper.ui.RemapperTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RemapperTheme {
                RemapperScreen()
            }
        }
    }
}
