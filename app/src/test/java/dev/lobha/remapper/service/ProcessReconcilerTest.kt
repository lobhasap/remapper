package dev.lobha.remapper.service

import org.junit.Assert.assertEquals
import org.junit.Test

class ProcessReconcilerTest {

    private class Harness(var pref: Boolean = true) {
        val events = mutableListOf<String>()

        val reconciler = ProcessReconciler(
            restoreAccessibility = {
                events += "restore"
                true
            },
            reconcilePaused = { events += "reconcile" },
            gesturesEnabledPref = { pref },
            applyGestures = { events += "sync:$it" },
        )
    }

    @Test
    fun bootRestoresReconcilesThenSyncs() {
        val h = Harness(pref = true)

        h.reconciler.onBoot()

        assertEquals(listOf("restore", "reconcile", "sync:true"), h.events)
    }

    @Test
    fun activityStartSyncsThenReconciles() {
        val h = Harness(pref = false)

        h.reconciler.onActivityStart()

        assertEquals(listOf("sync:false", "reconcile"), h.events)
    }

    @Test
    fun tileListeningReconcilesOnly() {
        val h = Harness()

        h.reconciler.onTileListening()

        assertEquals(listOf("reconcile"), h.events)
    }

    @Test
    fun screenResumeSyncsFromPreference() {
        val h = Harness(pref = true)

        h.reconciler.onScreenResume()

        assertEquals(listOf("sync:true"), h.events)
    }

    @Test
    fun explicitSyncUsesGivenVerdictNotPreference() {
        val h = Harness(pref = false)

        h.reconciler.syncGestures(enabled = true)

        assertEquals(listOf("sync:true"), h.events)
    }
}
