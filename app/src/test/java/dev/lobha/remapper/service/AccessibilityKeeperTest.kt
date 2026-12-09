package dev.lobha.remapper.service

import org.junit.Assert.assertEquals
import org.junit.Test

class AccessibilityKeeperTest {

    private val service = AccessibilityKeeper.SERVICE

    @Test
    fun addsToAnEmptyList() {
        assertEquals(service, AccessibilityKeeper.enabledServicesWith(null, service))
        assertEquals(service, AccessibilityKeeper.enabledServicesWith("", service))
        assertEquals(service, AccessibilityKeeper.enabledServicesWith(":", service))
    }

    @Test
    fun keepsExistingServices() {
        assertEquals(
            "a/b:$service",
            AccessibilityKeeper.enabledServicesWith("a/b", service),
        )
    }

    @Test
    fun doesNotDuplicate() {
        assertEquals(
            "a/b:$service",
            AccessibilityKeeper.enabledServicesWith("a/b:$service", service),
        )
        assertEquals(service, AccessibilityKeeper.enabledServicesWith(service, service))
    }

    @Test
    fun cleansEmptyEntries() {
        assertEquals(
            "a/b:$service",
            AccessibilityKeeper.enabledServicesWith("a/b:", service),
        )
        assertEquals(
            "a/b:$service",
            AccessibilityKeeper.enabledServicesWith(":a/b::", service),
        )
    }

    @Test
    fun removesOnlyTheTargetService() {
        assertEquals(
            "a/b:c/d",
            AccessibilityKeeper.enabledServicesWithout("a/b:$service:c/d", service),
        )
        assertEquals(
            "",
            AccessibilityKeeper.enabledServicesWithout(service, service),
        )
    }

    @Test
    fun removalIsANoOpWhenAbsent() {
        assertEquals(
            "a/b:c/d",
            AccessibilityKeeper.enabledServicesWithout("a/b:c/d", service),
        )
        assertEquals("", AccessibilityKeeper.enabledServicesWithout(null, service))
        assertEquals("", AccessibilityKeeper.enabledServicesWithout("", service))
        assertEquals("", AccessibilityKeeper.enabledServicesWithout("::", service))
    }
}
