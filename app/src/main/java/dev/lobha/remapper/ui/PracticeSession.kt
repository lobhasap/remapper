package dev.lobha.remapper.ui

import dev.lobha.remapper.Trigger
import dev.lobha.remapper.service.RecognizerHost
import dev.lobha.remapper.service.SensorFeed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One practice session: owns the counters, meter displays and the
 * feed claim lifecycle behind the practice screen, over the shared
 * [RecognizerHost]'s observe taps and the [SensorFeed] override claim.
 * Previously this composition lived inside the composable's
 * DisposableEffect (state, 50 ms meter throttle, summary dedup,
 * claim/release + keep-screen-on wiring, hand-nulled taps), reachable
 * from no test. The composable now only renders this session's flows
 * and forwards lifecycle start/stop. Claiming the feed as override
 * silences the live listener while practice runs; stopping releases
 * it so real gestures work again with no background sensor drain.
 */
internal class PracticeSession(
    private val host: RecognizerHost,
    private val feed: SensorFeed,
    private val onRearFlash: (Trigger) -> Unit,
    private val onHaptic: () -> Unit,
    private val keepScreenOn: (Boolean) -> Unit,
) {

    private val _detected = MutableStateFlow<Trigger?>(null)
    val detected: StateFlow<Trigger?> = _detected.asStateFlow()

    private val _counts = MutableStateFlow<Map<Trigger, Int>>(emptyMap())
    val counts: StateFlow<Map<Trigger, Int>> = _counts.asStateFlow()

    private val _linearMag = MutableStateFlow(0f)
    val linearMag: StateFlow<Float> = _linearMag.asStateFlow()

    private val _twistMag = MutableStateFlow(0f)
    val twistMag: StateFlow<Float> = _twistMag.asStateFlow()

    private val _twistSummary = MutableStateFlow<String?>(null)
    val twistSummary: StateFlow<String?> = _twistSummary.asStateFlow()

    private var lastMeterAt = 0L
    private var listening = false

    /** Wires the observe taps and claims the feed as override. Idempotent. */
    fun start() {
        if (listening) return
        listening = true
        host.onTrigger = { hit ->
            _detected.value = hit
            _counts.value = _counts.value + (hit to ((_counts.value[hit] ?: 0) + 1))
            onHaptic()
            // Rear flash mirrors a real fire (same gates: toggle,
            // battery, schedule) — practice still fires no action.
            onRearFlash(hit)
        }
        host.onSample = { atMs, linearMagnitude, yawRate ->
            if (atMs - lastMeterAt >= METER_THROTTLE_MS) {
                lastMeterAt = atMs
                if (linearMagnitude != null) _linearMag.value = linearMagnitude
                if (yawRate != null) _twistMag.value = yawRate
            }
            if (yawRate != null) {
                val summary = host.attemptSummary
                if (summary != _twistSummary.value) _twistSummary.value = summary
            }
        }
        feed.claimOverride(host)
        keepScreenOn(true)
    }

    /** Releases the override claim and unwires the taps. Idempotent. */
    fun stop() {
        if (!listening) return
        listening = false
        feed.releaseOverride(host)
        keepScreenOn(false)
        host.onTrigger = null
        host.onSample = null
    }

    private companion object {
        const val METER_THROTTLE_MS = 50L
    }
}
