package com.limelight.binding.input.advance_setting.element

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test fun customThresholdsAndZeroHysteresis() {
        assertFalse(edge.update(enabled = true, ratio = 0.79, engagePercent = 80, releasePercent = 60))
        assertTrue(edge.update(enabled = true, ratio = 0.80, engagePercent = 80, releasePercent = 60))
        assertFalse(edge.update(enabled = true, ratio = 0.60, engagePercent = 80, releasePercent = 60))
        assertTrue(edge.update(enabled = true, ratio = 0.59, engagePercent = 80, releasePercent = 60))

        // Zero hysteresis (release == enter)
        assertTrue(edge.update(enabled = true, ratio = 0.75, engagePercent = 75, releasePercent = 75))
        assertTrue(edge.update(enabled = true, ratio = 0.749, engagePercent = 75, releasePercent = 75))

        // Out > in is normalized so release never exceeds enter
        assertTrue(edge.update(enabled = true, ratio = 0.70, engagePercent = 70, releasePercent = 95))
        assertTrue(edge.update(enabled = true, ratio = 0.69, engagePercent = 70, releasePercent = 95))
    }

    @Test fun normalizeThresholdsEnforcesBoundsAndOrder() {
        assertEquals(50 to 30, StickEdgeClick.normalizeThresholds(10, 5))
        assertEquals(100 to 100, StickEdgeClick.normalizeThresholds(120, 120))
        assertEquals(70 to 70, StickEdgeClick.normalizeThresholds(70, 90))
        assertEquals(95 to 85, StickEdgeClick.normalizeThresholds(95, 85))
    }

    @Test fun keyResolutionDefaultsToStickSideAndAllowsCustomOverride() {
        assertEquals("g64", StickEdgeClick.defaultKey("LS"))
        assertEquals("g128", StickEdgeClick.defaultKey("RS"))
        assertEquals("g64", StickEdgeClick.defaultKey(null))

        assertEquals("g64", StickEdgeClick.resolveKey(null, "LS"))
        assertEquals("g128", StickEdgeClick.resolveKey("", "RS"))
        assertEquals("g128", StickEdgeClick.resolveKey("null", "RS"))
        assertEquals("k59", StickEdgeClick.resolveKey("k59", "LS"))
        assertEquals("k59", StickEdgeClick.resolveKey("k59", "RS"))

        assertNull(StickEdgeClick.readCustomKey(null))
        assertNull(StickEdgeClick.readCustomKey("  "))
        assertEquals("k59", StickEdgeClick.readCustomKey("k59"))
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

    @Test fun legacyAndW2ExtrasJsonRemainBackwardCompatible() {
        val gson = Gson()
        val type = object : TypeToken<MutableMap<String, Any>>() {}.type

        // Pre-W2 JSON payloads lack all edgeClick keys
        val emptyMap = gson.fromJson<MutableMap<String, Any>>("{}", type)
        assertFalse(StickEdgeClick.readEnabled(emptyMap[Element.CROWN_EXTRA_EDGE_CLICK]))
        assertEquals("g64", StickEdgeClick.resolveKey(StickEdgeClick.readCustomKey(emptyMap[Element.CROWN_EXTRA_EDGE_CLICK_VALUE]), "LS"))
        assertEquals(95, StickEdgeClick.readPercent(emptyMap[Element.CROWN_EXTRA_EDGE_CLICK_IN], StickEdgeClick.DEFAULT_IN_PERCENT, StickEdgeClick.MIN_IN_PERCENT))
        assertEquals(85, StickEdgeClick.readPercent(emptyMap[Element.CROWN_EXTRA_EDGE_CLICK_OUT], StickEdgeClick.DEFAULT_OUT_PERCENT, StickEdgeClick.MIN_OUT_PERCENT))

        // W2 JSON payload with only edgeClick: true falls back to L3/R3 and 95/85
        val w2OnlyMap = gson.fromJson<MutableMap<String, Any>>(
            """{"edgeClick":true,"materialPreset":"frosted_glass","glassOpacity":100}""",
            type
        )
        assertTrue(StickEdgeClick.readEnabled(w2OnlyMap[Element.CROWN_EXTRA_EDGE_CLICK]))
        assertEquals("g128", StickEdgeClick.resolveKey(StickEdgeClick.readCustomKey(w2OnlyMap[Element.CROWN_EXTRA_EDGE_CLICK_VALUE]), "RS"))
        assertEquals(95, StickEdgeClick.readPercent(w2OnlyMap[Element.CROWN_EXTRA_EDGE_CLICK_IN], StickEdgeClick.DEFAULT_IN_PERCENT, StickEdgeClick.MIN_IN_PERCENT))
        assertEquals(85, StickEdgeClick.readPercent(w2OnlyMap[Element.CROWN_EXTRA_EDGE_CLICK_OUT], StickEdgeClick.DEFAULT_OUT_PERCENT, StickEdgeClick.MIN_OUT_PERCENT))
        assertEquals(100.0, w2OnlyMap[Element.CROWN_EXTRA_GLASS_OPACITY])

        // Full custom payload round-trips cleanly and clamps bad numbers
        val customMap = gson.fromJson<MutableMap<String, Any>>(
            """{"edgeClick":true,"edgeClickValue":"k59","edgeClickIn":82,"edgeClickOut":64,"glassOpacity":80}""",
            type
        )
        assertTrue(StickEdgeClick.readEnabled(customMap[Element.CROWN_EXTRA_EDGE_CLICK]))
        assertEquals("k59", StickEdgeClick.readCustomKey(customMap[Element.CROWN_EXTRA_EDGE_CLICK_VALUE]))
        val (safeIn, safeOut) = StickEdgeClick.normalizeThresholds(
            StickEdgeClick.readPercent(customMap[Element.CROWN_EXTRA_EDGE_CLICK_IN], StickEdgeClick.DEFAULT_IN_PERCENT, StickEdgeClick.MIN_IN_PERCENT),
            StickEdgeClick.readPercent(customMap[Element.CROWN_EXTRA_EDGE_CLICK_OUT], StickEdgeClick.DEFAULT_OUT_PERCENT, StickEdgeClick.MIN_OUT_PERCENT)
        )
        assertEquals(82, safeIn)
        assertEquals(64, safeOut)

        val roundTrip = gson.fromJson<MutableMap<String, Any>>(gson.toJson(customMap), type)
        assertEquals("k59", StickEdgeClick.readCustomKey(roundTrip[Element.CROWN_EXTRA_EDGE_CLICK_VALUE]))
        assertEquals(80.0, roundTrip[Element.CROWN_EXTRA_GLASS_OPACITY])

        // Out-of-range and malformed values are clamped / defaulted safely
        assertEquals(100, StickEdgeClick.readPercent(150, StickEdgeClick.DEFAULT_IN_PERCENT, StickEdgeClick.MIN_IN_PERCENT))
        assertEquals(30, StickEdgeClick.readPercent(5, StickEdgeClick.DEFAULT_OUT_PERCENT, StickEdgeClick.MIN_OUT_PERCENT))
        assertEquals(95, StickEdgeClick.readPercent("bad", StickEdgeClick.DEFAULT_IN_PERCENT, StickEdgeClick.MIN_IN_PERCENT))
    }
}
