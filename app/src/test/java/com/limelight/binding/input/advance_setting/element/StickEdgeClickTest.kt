package com.limelight.binding.input.advance_setting.element

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StickEdgeClickTest {
    private val edge = StickEdgeClick()

    @Test fun disabledNeverEngages() {
        assertFalse(edge.update(enabled = false, ratio = 1.0))
        assertFalse(edge.isActive)
    }

    @Test fun engagesAtThresholdAndHoldsThroughHysteresis() {
        assertFalse(edge.update(enabled = true, ratio = 0.0))
        assertFalse(edge.update(enabled = true, ratio = 0.949))
        assertFalse(edge.isActive)

        // Exact engage threshold
        assertTrue(edge.update(enabled = true, ratio = 0.95))
        assertTrue(edge.isActive)

        // Staying active does not re-fire
        assertFalse(edge.update(enabled = true, ratio = 1.0))
        assertTrue(edge.isActive)

        // Hysteresis band [0.85, 0.95) stays engaged
        assertFalse(edge.update(enabled = true, ratio = 0.90))
        assertTrue(edge.isActive)
        assertFalse(edge.update(enabled = true, ratio = 0.85))
        assertTrue(edge.isActive)

        // Strictly below 0.85 releases
        assertTrue(edge.update(enabled = true, ratio = 0.849))
        assertFalse(edge.isActive)

        // Re-engaging requires reaching 0.95 again
        assertFalse(edge.update(enabled = true, ratio = 0.92))
        assertFalse(edge.isActive)
        assertTrue(edge.update(enabled = true, ratio = 0.96))
        assertTrue(edge.isActive)
    }

    @Test fun releaseAndDisableClearActiveState() {
        assertTrue(edge.update(enabled = true, ratio = 1.0))
        assertTrue(edge.release())
        assertFalse(edge.isActive)
        assertFalse(edge.release())

        assertTrue(edge.update(enabled = true, ratio = 1.0))
        assertTrue(edge.update(enabled = false, ratio = 1.0))
        assertFalse(edge.isActive)
    }

    @Test fun legacyExtrasJsonDefaultsToDisabled() {
        val gson = Gson()
        val type = object : TypeToken<MutableMap<String, Any>>() {}.type

        // Pre-W2 JSON payloads lack the edgeClick key entirely
        val emptyMap = gson.fromJson<MutableMap<String, Any>>("{}", type)
        assertFalse(StickEdgeClick.readEnabled(emptyMap[Element.CROWN_EXTRA_EDGE_CLICK]))

        val legacyMap = gson.fromJson<MutableMap<String, Any>>(
            """{"materialPreset":"frosted_glass","glassOpacity":100,"refW":2560,"refH":1600}""",
            type
        )
        assertFalse(StickEdgeClick.readEnabled(legacyMap[Element.CROWN_EXTRA_EDGE_CLICK]))
        assertEquals(100.0, legacyMap[Element.CROWN_EXTRA_GLASS_OPACITY])

        // Explicit values parse safely
        val enabledMap = gson.fromJson<MutableMap<String, Any>>(
            """{"edgeClick":true,"glassOpacity":80}""",
            type
        )
        assertTrue(StickEdgeClick.readEnabled(enabledMap[Element.CROWN_EXTRA_EDGE_CLICK]))
        assertTrue(StickEdgeClick.readEnabled("true"))
        assertTrue(StickEdgeClick.readEnabled(1))
        assertFalse(StickEdgeClick.readEnabled("false"))
        assertFalse(StickEdgeClick.readEnabled(0))
        assertFalse(StickEdgeClick.readEnabled("invalid"))
        assertFalse(StickEdgeClick.readEnabled(null))

        // Round-trip keeps legacy fields intact
        val roundTrip = gson.fromJson<MutableMap<String, Any>>(gson.toJson(enabledMap), type)
        assertTrue(StickEdgeClick.readEnabled(roundTrip[Element.CROWN_EXTRA_EDGE_CLICK]))
        assertEquals(80.0, roundTrip[Element.CROWN_EXTRA_GLASS_OPACITY])
    }
}
