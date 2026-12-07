package dev.lobha.remapper

import org.junit.Assert.assertEquals
import org.junit.Test

class ActionCodecTest {

    private val fallback = ActionSpec(ActionType.TORCH)

    @Test
    fun encodesAppParamsIntoTheLegacyFields() {
        val fields = ActionCodec.encode(
            ActionSpec(ActionType.OPEN_APP, ActionParams.App("com.example", "Example")),
        )
        assertEquals("OPEN_APP", fields.type)
        assertEquals("com.example", fields.arg)
        assertEquals("Example", fields.label)
    }

    @Test
    fun encodesSimpleActionsAsBlankFields() {
        val fields = ActionCodec.encode(ActionSpec(ActionType.TORCH))
        assertEquals("TORCH", fields.type)
        assertEquals("", fields.arg)
        assertEquals("", fields.label)
    }

    @Test
    fun decodesAppParams() {
        val spec = ActionCodec.decode("OPEN_APP", "com.example", "Example", fallback)
        assertEquals(ActionType.OPEN_APP, spec.type)
        assertEquals(ActionParams.App("com.example", "Example"), spec.params)
    }

    @Test
    fun decodesAppWithMissingFields() {
        val spec = ActionCodec.decode("OPEN_APP", "", "", fallback)
        assertEquals(ActionParams.App("", ""), spec.params)
        assertEquals("Open an app", spec.display)
    }

    @Test
    fun unknownTypeFallsBack() {
        assertEquals(fallback, ActionCodec.decode("GONE_IN_V2", "x", "y", fallback))
    }

    @Test
    fun emptyTypeFallsBack() {
        assertEquals(fallback, ActionCodec.decode("", "", "", fallback))
    }

    @Test
    fun strayFieldsAreIgnoredForSimpleActions() {
        val spec = ActionCodec.decode("TORCH", "leftover", "leftover", fallback)
        assertEquals(ActionSpec(ActionType.TORCH), spec)
    }

    @Test
    fun everyTypeRoundTrips() {
        ActionType.entries.forEach { type ->
            val params = when (type.picker) {
                Picker.APP -> ActionParams.App("com.example", "Example")
                Picker.NONE -> ActionParams.None
            }
            val spec = ActionSpec(type, params)
            val fields = ActionCodec.encode(spec)
            assertEquals(spec, ActionCodec.decode(fields.type, fields.arg, fields.label, fallback))
        }
    }

    @Test
    fun displayPrefersLabelThenPackageThenType() {
        assertEquals(
            "Example",
            ActionSpec(ActionType.OPEN_APP, ActionParams.App("com.example", "Example")).display,
        )
        assertEquals(
            "com.example",
            ActionSpec(ActionType.OPEN_APP, ActionParams.App("com.example", "")).display,
        )
        assertEquals("Open an app", ActionSpec(ActionType.OPEN_APP).display)
        assertEquals("Toggle flashlight", ActionSpec(ActionType.TORCH).display)
    }
}
