package dev.lobha.remapper

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * In-process bus between the accessibility service and the UI. Both run in the same
 * process, so a couple of StateFlows are all we need; no broadcasts, no IPC.
 */
object Events {
    val learnedScanCode = MutableStateFlow<Int?>(null)
    val lastTrigger = MutableStateFlow("")
}
