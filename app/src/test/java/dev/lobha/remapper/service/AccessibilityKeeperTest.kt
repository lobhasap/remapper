package dev.lobha.remapper.service

import org.junit.Assert.assertEquals
import org.junit.Test

class AccessibilityKeeperTest {

    private val service = AccessibilityKeeper.SERVICE

    @Test
    fun addsToAnEmptyList() {
        assertEquals(service, addServiceEntry(null, service))
        assertEquals(service, addServiceEntry("", service))
        assertEquals(service, addServiceEntry(":", service))
    }

    @Test
    fun keepsExistingServices() {
        assertEquals(
            "a/b:$service",
            addServiceEntry("a/b", service),
        )
    }

    @Test
    fun doesNotDuplicate() {
        assertEquals(
            "a/b:$service",
            addServiceEntry("a/b:$service", service),
        )
        assertEquals(service, addServiceEntry(service, service))
    }

    @Test
    fun cleansEmptyEntries() {
        assertEquals(
            "a/b:$service",
            addServiceEntry("a/b:", service),
        )
        assertEquals(
            "a/b:$service",
            addServiceEntry(":a/b::", service),
        )
    }

    @Test
    fun removesOnlyTheTargetService() {
        assertEquals(
            "a/b:c/d",
            removeServiceEntry("a/b:$service:c/d", service),
        )
        assertEquals(
            "",
            removeServiceEntry(service, service),
        )
    }

    @Test
    fun removalIsANoOpWhenAbsent() {
        assertEquals(
            "a/b:c/d",
            removeServiceEntry("a/b:c/d", service),
        )
        assertEquals("", removeServiceEntry(null, service))
        assertEquals("", removeServiceEntry("", service))
        assertEquals("", removeServiceEntry("::", service))
    }
}
