package dev.lobha.remapper.service

import dev.lobha.remapper.Config
import dev.lobha.remapper.KeyValueStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityGuardianTest {

    private class FakeKvStore : KeyValueStore {
        val values = mutableMapOf<String, Any>()
        override fun getBoolean(key: String, def: Boolean) = values[key] as? Boolean ?: def
        override fun getInt(key: String, def: Int) = values[key] as? Int ?: def
        override fun getLong(key: String, def: Long) = values[key] as? Long ?: def
        override fun getFloat(key: String, def: Float) = values[key] as? Float ?: def
        override fun getString(key: String, def: String?) = values[key] as? String ?: def
        override fun put(key: String, value: Boolean) { values[key] = value }
        override fun put(key: String, value: Int) { values[key] = value }
        override fun put(key: String, value: Long) { values[key] = value }
        override fun put(key: String, value: Float) { values[key] = value }
        override fun put(key: String, value: String) { values[key] = value }
        override fun remove(key: String) { values.remove(key) }
    }

    private class FakeListStore(var present: Boolean) : SecureListStore {
        var writes = 0
        override fun containsOwn(): Boolean = present
        override fun putOwn(present: Boolean): Boolean {
            this.present = present
            writes++
            return true
        }
    }

    private class FakeNotifier : GuardianNotifier {
        var shows = 0
        var cancels = 0
        override fun showPaused() { shows++ }
        override fun cancel() { cancels++ }
    }

    private class FakeTile : GuardianTileUpdater {
        var refreshes = 0
        override fun refresh() { refreshes++ }
    }

    private class FakeWatchdog : WatchdogScheduler {
        var starts = 0
        var stops = 0
        override fun start() { starts++ }
        override fun stop() { stops++ }
    }

    private fun guardian(
        list: FakeListStore,
        notifier: FakeNotifier,
        tile: FakeTile,
        watchdog: FakeWatchdog,
        config: Config,
        hasForegroundAccess: () -> Boolean = { true },
        foreground: () -> String?,
    ) = AccessibilityGuardian(
        listStore = list,
        notifier = notifier,
        tileUpdater = tile,
        watchdog = watchdog,
        foreground = foreground,
        foregroundSince = { foreground() },
        hasForegroundAccess = hasForegroundAccess,
        config = { config },
        nowMs = { 5000L },
        ownPackage = { "dev.lobha.remapper" },
    )

    private fun config(): Config {
        val c = Config(FakeKvStore()) { 1000L }
        c.paymentGuard = true
        c.paymentGuardApps = setOf("com.bank")
        return c
    }

    @Test
    fun pauseThenTickResumesWhenUserLeaves() {
        val list = FakeListStore(present = true)
        val notifier = FakeNotifier()
        val tile = FakeTile()
        val watchdog = FakeWatchdog()
        val config = config()
        var foreground: String? = "com.bank"
        val guardian = guardian(list, notifier, tile, watchdog, config) { foreground }

        assertTrue(guardian.pause())
        assertFalse(list.present)
        assertTrue(config.pausedForPayment)
        assertEquals(1, notifier.shows)
        assertEquals(1, tile.refreshes)
        assertEquals(1, watchdog.starts)

        foreground = "com.launcher"
        assertTrue(guardian.tick())
        assertTrue(list.present)
        assertFalse(config.pausedForPayment)
        assertEquals(0L, config.pausedForPaymentAt)
        assertEquals(1, watchdog.stops)
        assertEquals(1, notifier.cancels)
    }

    @Test
    fun tickStaysPausedWhilePaymentAppInFront() {
        val list = FakeListStore(present = true)
        val config = config()
        val guardian = guardian(list, FakeNotifier(), FakeTile(), FakeWatchdog(), config) { "com.bank" }

        assertTrue(guardian.pause())
        assertFalse(guardian.tick())
        assertFalse(list.present)
        assertTrue(config.pausedForPayment)
    }

    @Test
    fun userDisabledServiceIsNeverResurrected() {
        val list = FakeListStore(present = false)
        val config = config()
        config.paymentGuard = false
        val guardian = guardian(list, FakeNotifier(), FakeTile(), FakeWatchdog(), config) { "com.launcher" }

        assertFalse(guardian.resume())
        assertFalse(guardian.toggle())
        assertFalse(list.present)
        assertEquals(0, list.writes)
    }

    @Test
    fun toggleResumesOurPauseEvenIfGuardTurnedOffMidPause() {
        val list = FakeListStore(present = true)
        val config = config()
        val guardian = guardian(list, FakeNotifier(), FakeTile(), FakeWatchdog(), config) { "com.bank" }

        assertTrue(guardian.pause())
        config.paymentGuard = false

        assertTrue(guardian.toggle())
        assertTrue(list.present)
        assertFalse(config.pausedForPayment)
    }

    @Test
    fun restoreClearsZombiePauseState() {
        val list = FakeListStore(present = false)
        val notifier = FakeNotifier()
        val watchdog = FakeWatchdog()
        val config = config()
        config.keepAccessibility = true
        config.pausedForPayment = true
        config.pausedForPaymentAt = 123L
        val guardian = guardian(list, notifier, FakeTile(), watchdog, config) { null }

        assertTrue(guardian.restore())
        assertTrue(list.present)
        assertFalse(config.pausedForPayment)
        assertEquals(0L, config.pausedForPaymentAt)
        assertEquals(1, watchdog.stops)
        assertEquals(1, notifier.cancels)
    }

    @Test
    fun tickDoesNothingWhenNotPaused() {
        val list = FakeListStore(present = true)
        val guardian = guardian(list, FakeNotifier(), FakeTile(), FakeWatchdog(), config()) { "com.launcher" }

        assertFalse(guardian.tick())
        assertEquals(0, list.writes)
    }

    @Test
    fun serviceEntryHelpersUnderstandShortComponentForm() {
        val long = AccessibilityKeeper.SERVICE
        val short = "dev.lobha.remapper/.service.KeyAccessibilityService"
        val other = "com.other/.service.OtherService"

        // Short-form entry is removed by the long-form service id.
        assertEquals(other, removeServiceEntry("$short:$other", long))
        assertEquals("", removeServiceEntry(short, long))
        // Adding when the short form is already present does not duplicate.
        assertEquals(short, addServiceEntry(short, long))
        // Adding genuinely new service appends the long form once.
        assertEquals("$other:$long", addServiceEntry(other, long))
    }

    @Test
    fun reconcileRestartsWatchdogAndNotificationWhenPauseOutlivedProcess() {
        val list = FakeListStore(present = false)
        val notifier = FakeNotifier()
        val watchdog = FakeWatchdog()
        val config = config()
        config.pausedForPayment = true
        val guardian = guardian(list, notifier, FakeTile(), watchdog, config) { "com.bank" }

        guardian.reconcilePausedState()

        assertEquals(1, notifier.shows)
        assertEquals(1, watchdog.starts)
    }

    @Test
    fun reconcileDoesNothingWhenNotPausedOrServicePresent() {
        val notifier = FakeNotifier()
        val watchdog = FakeWatchdog()
        val off = guardian(FakeListStore(present = false), notifier, FakeTile(), watchdog, config()) { null }
        off.reconcilePausedState()

        val config = config()
        config.pausedForPayment = true
        val on = guardian(FakeListStore(present = true), notifier, FakeTile(), watchdog, config) { null }
        on.reconcilePausedState()

        assertEquals(0, notifier.shows)
        assertEquals(0, watchdog.starts)
    }

    @Test
    fun pauseWithoutUsageAccessDoesNotStartWatchdog() {
        val list = FakeListStore(present = true)
        val watchdog = FakeWatchdog()
        val guardian = guardian(
            list, FakeNotifier(), FakeTile(), watchdog, config(),
            foreground = { null },
            hasForegroundAccess = { false },
        )

        assertTrue(guardian.pause())
        assertFalse(list.present)
        assertEquals(0, watchdog.starts)
    }
}
