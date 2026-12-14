package dev.lobha.remapper.action

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShutterMatcherTest {

    private fun node(
        viewId: String? = null,
        desc: String? = null,
        visible: Boolean = true,
        text: String? = null,
    ) = ShutterNodeSnapshot(
        viewId = viewId,
        contentDescription = desc,
        visibleToUser = visible,
        text = text,
    )

    @Test
    fun knownIdWinsOverEarlierExactLabel() {
        val nodes = listOf(
            node(desc = "take photo"),
            node(viewId = "com.android.camera2:id/shutter_button"),
        )

        assertEquals(1, ShutterMatcher.findIndex(nodes))
    }

    @Test
    fun knownIdsWinInListOrderNotTreePosition() {
        val nodes = listOf(
            node(viewId = "com.android.camera2:id/shutter_button"),
            node(viewId = "com.nothing.camera:id/photo_shutter_button_photo"),
        )

        // The Nothing id precedes the Android one in the known-id list,
        // so it wins despite appearing later in the tree.
        assertEquals(1, ShutterMatcher.findIndex(nodes))
    }

    @Test
    fun invisibleKnownIdNodeIsSkipped() {
        val nodes = listOf(
            node(viewId = "com.nothing.camera:id/photo_shutter_button_photo", visible = false),
            node(desc = "take photo"),
        )

        assertEquals(1, ShutterMatcher.findIndex(nodes))
    }

    @Test
    fun exactLabelMatchesInBreadthFirstOrder() {
        val nodes = listOf(
            node(desc = "unrelated"),
            node(desc = "capture"),
            node(desc = "take photo"),
        )

        assertEquals(1, ShutterMatcher.findIndex(nodes))
    }

    @Test
    fun shutterIdSubstringMatchesImmediatelyOverEarlierLoose() {
        val nodes = listOf(
            node(desc = "shutter button, takes a photo"), // loose only
            node(viewId = "com.example:id/my_shutter"),
        )

        assertEquals(1, ShutterMatcher.findIndex(nodes))
    }

    @Test
    fun captureButtonIdSubstringMatches() {
        val nodes = listOf(node(viewId = "com.example:id/capture_button_main"))

        assertEquals(0, ShutterMatcher.findIndex(nodes))
    }

    @Test
    fun looseFallbackIsFirstLooseMatchWhenNoExactExists() {
        val nodes = listOf(
            node(desc = "just a preview"),
            node(desc = "press to take photo now"), // not loose: no shutter, no listed prefix
            node(desc = "a recording of the scene"), // not loose either
            node(desc = "start video recording"), // loose: startsWith "start video"
        )

        // None are exact; the first loose in BFS order wins.
        assertEquals(3, ShutterMatcher.findIndex(nodes))
    }

    @Test
    fun looseContainsShutterMatches() {
        val nodes = listOf(node(desc = "the big shutter control"))

        assertEquals(0, ShutterMatcher.findIndex(nodes))
    }

    @Test
    fun invisibleNodesNeverMatch() {
        val nodes = listOf(
            node(desc = "take photo", visible = false),
            node(viewId = "com.example:id/shutter", visible = false),
            node(desc = "shutter", visible = false),
        )

        assertNull(ShutterMatcher.findIndex(nodes))
    }

    @Test
    fun descriptionsAreCaseInsensitive() {
        assertEquals(0, ShutterMatcher.findIndex(listOf(node(desc = "Take Photo"))))
        assertEquals(0, ShutterMatcher.findIndex(listOf(node(desc = "TAKE PHOTO NOW"))))
    }

    @Test
    fun noMatchReturnsNull() {
        assertNull(ShutterMatcher.findIndex(emptyList()))
        assertNull(
            ShutterMatcher.findIndex(
                listOf(node(desc = "gallery"), node(viewId = "com.example:id/thumb")),
            ),
        )
    }

    @Test
    fun nodeTextCountsAsLabelWhenDescriptionMissing() {
        // OEM trees that expose the shutter word as text, not description.
        assertEquals(0, ShutterMatcher.findIndex(listOf(node(text = "Take photo"))))
        assertEquals(
            1,
            ShutterMatcher.findIndex(listOf(node(desc = "preview"), node(text = " capture "))),
        )
    }

    @Test
    fun localizedExactLabelsMatch() {
        assertEquals(0, ShutterMatcher.findIndex(listOf(node(desc = "Tomar foto"))))
        assertEquals(0, ShutterMatcher.findIndex(listOf(node(desc = "Prendre une photo"))))
        assertEquals(0, ShutterMatcher.findIndex(listOf(node(desc = "Foto aufnehmen"))))
        assertEquals(0, ShutterMatcher.findIndex(listOf(node(desc = "Tirar foto"))))
        assertEquals(0, ShutterMatcher.findIndex(listOf(node(desc = "\u0627\u0644\u062A\u0642\u0627\u0637 \u0635\u0648\u0631\u0629"))))
    }

    @Test
    fun labelsAreTrimmedBeforeMatching() {
        assertEquals(0, ShutterMatcher.findIndex(listOf(node(desc = "  shutter  "))))
    }

    @Test
    fun nullFieldsAreTolerated() {
        assertEquals(
            1,
            ShutterMatcher.findIndex(listOf(node(), node(desc = "shutter"))),
        )
    }
}
