package dev.lobha.remapper

import kotlinx.coroutines.flow.MutableStateFlow

/** One raw hardware event, kept only in memory for the Key test panel. */
data class KeyInfo(
    val scanCode: Int,
    val keyCode: Int,
    val deviceId: Int,
    val action: Int,
    val at: Long,
)

/**
 * In-process bus between the services and the UI. Both run in the same process, so a
 * few StateFlows are all we need; no broadcasts, no IPC.
 */
object Events {
    val learnedScanCode = MutableStateFlow<Int?>(null)
    val lastTrigger = MutableStateFlow("")
    val gesturesRunning = MutableStateFlow(false)
    val lastKey = MutableStateFlow<KeyInfo?>(null)
}
