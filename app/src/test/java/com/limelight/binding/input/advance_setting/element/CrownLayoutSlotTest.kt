package com.limelight.binding.input.advance_setting.element

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.limelight.preferences.PreferenceConfiguration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrownLayoutSlotTest {
    private val eps = 1e-4f
    private val gson = Gson()

    @Test fun landscapeAndPortraitSlotsRoundTripWithoutLosingY2Keys() {
        val extras = mutableMapOf<String, Any>(
            Element.CROWN_EXTRA_STICK_FOLLOW to true,
            Element.CROWN_EXTRA_STICK_FOLLOW_GAIN to 75,
            Element.CROWN_EXTRA_STICK_FOLLOW_AT to 110,
        )
        // Save legacy landscape coordinates
        CrownLayoutSlot.writeLandscapeExtras(extras, 3504, 2190, 600, 1500, 420, 320)
        // Save separate portrait coordinates
        extras[CrownLayoutSlot.EXTRA_PORTRAIT_LAYOUT] =
            CrownLayoutSlot.writeSlot(2190, 3504, 480, 2700, 520, 420, radius = 140)

        val json = gson.toJson(extras)
        val type = object : TypeToken<MutableMap<String, Any>>() {}.type
        val parsed: MutableMap<String, Any> = gson.fromJson(json, type)

        // Legacy landscape keys untouched
        val land = CrownLayoutSlot.readLandscapeSlot(parsed)
        assertNotNull(land)
        assertEquals(3504, land!!.refW)
        assertEquals(2190, land.refH)
        assertEquals(600f / 3504f, land.anchorX, eps)
        assertEquals(1500f / 2190f, land.anchorY, eps)

        // Portrait slot preserved separately
        val portrait = CrownLayoutSlot.readSlot(parsed[CrownLayoutSlot.EXTRA_PORTRAIT_LAYOUT])
        assertNotNull(portrait)
        assertEquals(2190, portrait!!.refW)
        assertEquals(3504, portrait.refH)
        assertEquals(480, portrait.cx)
        assertEquals(2700, portrait.cy)
        assertEquals(520, portrait.w)
        assertEquals(420, portrait.h)
        assertEquals(140, portrait.r)

        // Updating landscape again must preserve portrait and Y2 keys
        CrownLayoutSlot.writeLandscapeExtras(parsed, 3504, 2190, 700, 1480, 420, 320)
        val portraitAfter = CrownLayoutSlot.readSlot(parsed[CrownLayoutSlot.EXTRA_PORTRAIT_LAYOUT])
        assertEquals(480, portraitAfter!!.cx)
        assertEquals(2700, portraitAfter.cy)
        assertTrue(DynamicStickLogic.readEnabled(parsed[Element.CROWN_EXTRA_STICK_FOLLOW]))
        assertEquals(
            75,
            DynamicStickLogic.readPercent(
                parsed[Element.CROWN_EXTRA_STICK_FOLLOW_GAIN],
                DynamicStickLogic.DEFAULT_FOLLOW_GAIN_PERCENT,
                DynamicStickLogic.MIN_FOLLOW_GAIN_PERCENT,
                DynamicStickLogic.MAX_FOLLOW_GAIN_PERCENT
            )
        )
        assertEquals(
            110,
            DynamicStickLogic.readPercent(
                parsed[Element.CROWN_EXTRA_STICK_FOLLOW_AT],
                DynamicStickLogic.DEFAULT_FOLLOW_AT_PERCENT,
                DynamicStickLogic.MIN_FOLLOW_AT_PERCENT,
                DynamicStickLogic.MAX_FOLLOW_AT_PERCENT
            )
        )
    }

    @Test fun legacyExtrasWithoutPortraitSlotReturnNullAndParseSafely() {
        val legacyJson = """{"refW":3504,"refH":2190,"anchorX":0.85,"anchorY":0.7,"relW":0.06,"relH":0.06}"""
        val type = object : TypeToken<MutableMap<String, Any>>() {}.type
        val parsed: MutableMap<String, Any> = gson.fromJson(legacyJson, type)

        assertNotNull(CrownLayoutSlot.readLandscapeSlot(parsed))
        assertNull(CrownLayoutSlot.readSlot(parsed[CrownLayoutSlot.EXTRA_PORTRAIT_LAYOUT]))
        assertNull(CrownLayoutSlot.readLandscapeSlot(emptyMap()))
    }

    @Test fun sameCanvasReturnsExactStoredCoordinates() {
        val slot = CrownLayoutSlot.SavedSlot(
            refW = 2190, refH = 3504,
            anchorX = 0.25f, anchorY = 0.80f,
            relW = 0.20f, relH = 0.15f,
            cx = 547, cy = 2803, w = 438, h = 329, r = 123
        )
        val p = CrownLayoutSlot.resolvePlacementFromSlot(
            slot = slot,
            canvasW = 2190, canvasH = 3504,
            realDensity = 2.4625f,
            enforceMinDp = true,
            widthMin = 50, widthMax = 2190,
            heightMin = 50, heightMax = 3504,
        )
        assertEquals(547, p.cx)
        assertEquals(2803, p.cy)
        assertEquals(438, p.w)
        assertEquals(329, p.h)
        assertEquals(123, p.radius)
    }

    @Test fun streamTopAlignmentBranchesByOrientationResolutionAndDeckState() {
        // Portrait + landscape video + Control Deck ON -> top-aligned
        assertTrue(CrownLayoutSlot.shouldAlignStreamTop(false, true, 1920, 1080, true))
        assertTrue(CrownLayoutSlot.shouldAlignStreamTop(false, true, 1920, 1200, true))
        // Portrait + inverted portrait video -> centered (fills screen)
        assertFalse(CrownLayoutSlot.shouldAlignStreamTop(false, true, 1200, 1920, true))
        assertFalse(CrownLayoutSlot.shouldAlignStreamTop(false, true, 1080, 1080, true))
        // Portrait + Control Deck OFF -> centered
        assertFalse(CrownLayoutSlot.shouldAlignStreamTop(false, true, 1920, 1080, false))
        // Landscape -> centered unless user explicitly turned on alignDisplayTopCenter
        assertFalse(CrownLayoutSlot.shouldAlignStreamTop(false, false, 1920, 1080, true))
        assertTrue(CrownLayoutSlot.shouldAlignStreamTop(true, false, 1920, 1080, false))
        assertTrue(CrownLayoutSlot.shouldAlignStreamTop(true, true, 1200, 1920, false))
    }

    @Test fun smallScreenEnforces36dpMinimumAndNearestEdgeAnchoring() {
        // 13" tablet (3504x2190) button 100x100 near right edge moved to phone (1560x720, density=1.75)
        val slot = CrownLayoutSlot.SavedSlot(
            refW = 3504, refH = 2190,
            anchorX = 0.90f, anchorY = 0.70f,
            relW = 100f / 2190f, relH = 100f / 2190f,
        )
        val phone = CrownLayoutSlot.resolvePlacementFromSlot(
            slot = slot,
            canvasW = 1560, canvasH = 720,
            realDensity = 1.75f,
            enforceMinDp = true,
            widthMin = 50, widthMax = 780,
            heightMin = 50, heightMax = 360,
        )
        val minPx = kotlin.math.round(36f * 1.75f).toInt()
        assertEquals(minPx, phone.w)
        assertEquals(minPx, phone.h)

        // Check right-edge spacing matches scaled edge margin instead of stretching to 20:9
        val scale = 720f / 2190f
        val expectedCx = Math.round(1560f - (1f - 0.90f) * 3504f * scale)
        assertEquals(expectedCx, phone.cx)

        // Rectangular pill keeps aspect ratio while bumping shorter side to 36dp
        val pill = CrownLayoutSlot.SavedSlot(
            refW = 3504, refH = 2190,
            anchorX = 0.02f, anchorY = 0.05f,
            relW = 180f / 2190f, relH = 90f / 2190f,
        )
        val pillPhone = CrownLayoutSlot.resolvePlacementFromSlot(
            slot = pill,
            canvasW = 1560, canvasH = 720,
            realDensity = 1.75f,
            enforceMinDp = true,
            widthMin = 50, widthMax = 780,
            heightMin = 50, heightMax = 360,
        )
        assertEquals(minPx, pillPhone.h)
        assertTrue(pillPhone.w >= minPx * 2 - 2 && pillPhone.w <= minPx * 2 + 2)
        // Clamped inside left/top edge so bumped button never clips off-screen
        assertTrue(pillPhone.cx >= pillPhone.w / 2)
        assertTrue(pillPhone.cy >= pillPhone.h / 2)
    }

    @Test fun cornerRadiusScalesAtDrawTimePreservingCirclesAndRoundedRects() {
        // Circle 100x100 r=50 scaled up to 148x148 stays a full circle (r=74)
        assertEquals(74f, CrownLayoutSlot.scaleCornerRadius(50, 100, 100, 148, 148), eps)
        // Circle scaled down to 64x64 stays a full circle (r=32)
        assertEquals(32f, CrownLayoutSlot.scaleCornerRadius(50, 100, 100, 64, 64), eps)
        // Rounded rect 180x100 r=28 scaled down to 90x50 keeps proportion (r=14)
        assertEquals(14f, CrownLayoutSlot.scaleCornerRadius(28, 180, 100, 90, 50), eps)
        // Same size returns exact saved radius unchanged
        assertEquals(28f, CrownLayoutSlot.scaleCornerRadius(28, 180, 100, 180, 100), eps)
        assertEquals(0f, CrownLayoutSlot.scaleCornerRadius(0, 100, 100, 148, 148), eps)
    }

    @Test fun defaultPortraitGamepadHasNoOverlapsAndStaysInBoundsAcrossTabletsAndFoldable() {
        data class Screen(val name: String, val w: Int, val h: Int, val d: Float)
        val screens = listOf(
            Screen("tab13p", 2190, 3504, 2.4625f),
            Screen("tab8p", 800, 1280, 1.33125f),
            Screen("foldp", 1812, 2176, 2.625f),
        )
        for (s in screens) {
            val zone = CrownLayoutSlot.portraitControlZone(s.w, s.h, density = s.d)
            val placements = CrownLayoutSlot.portraitGamepadPlacements(zone, s.d, s.d)
            assertEquals("${s.name} gamepad count", 13, placements.size)
            val minSide = kotlin.math.round(36f * s.d).toInt()
            val entries = placements.entries.toList()
            for ((role, p) in entries) {
                assertTrue("${s.name} $role width >= 36dp (${p.w} < $minSide)", p.w >= minSide)
                assertTrue("${s.name} $role height >= 36dp (${p.h} < $minSide)", p.h >= minSide)
                val l = p.cx - p.w / 2
                val r = p.cx + p.w / 2
                val t = p.cy - p.h / 2
                val b = p.cy + p.h / 2
                assertTrue("${s.name} $role left >= 0 ($l)", l >= 0)
                assertTrue("${s.name} $role right <= ${s.w} ($r)", r <= s.w)
                assertTrue("${s.name} $role top >= ${zone.top} ($t < ${zone.top})", t >= zone.top)
                assertTrue("${s.name} $role bottom <= ${s.h} ($b)", b <= s.h)
            }
            for (i in entries.indices) {
                for (j in i + 1 until entries.size) {
                    val (r1, a) = entries[i]
                    val (r2, b) = entries[j]
                    val overlapX = minOf(a.cx + a.w / 2, b.cx + b.w / 2) - maxOf(a.cx - a.w / 2, b.cx - b.w / 2)
                    val overlapY = minOf(a.cy + a.h / 2, b.cy + b.h / 2) - maxOf(a.cy - a.h / 2, b.cy - b.h / 2)
                    assertFalse(
                        "${s.name}: $r1 overlaps $r2 (ox=$overlapX, oy=$overlapY)",
                        overlapX > 0 && overlapY > 0
                    )
                }
            }
        }
    }

    @Test fun customElementsAndDynamicStickMapIntoPortraitZoneWithoutHijackingGamepadSlots() {
        val landSlot = CrownLayoutSlot.SavedSlot(3504, 2190, 0.2f, 0.7f, 0.5f, 0.35f)
        val perf = CrownLayoutSlot.ElementInfo(
            elementId = 1L,
            elementType = Element.ELEMENT_TYPE_SIMPLIFY_PERFORMANCE,
            role = null,
            baseX = 1752, baseY = 120, baseW = 360, baseH = 70, baseRadius = 19,
            landSlot = CrownLayoutSlot.SavedSlot(3504, 2190, 0.5f, 0.055f, 0.16f, 0.03f),
            hasPortraitSlot = false,
        )
        val dynamicStick = CrownLayoutSlot.ElementInfo(
            elementId = 2L,
            elementType = Element.ELEMENT_TYPE_INVISIBLE_ANALOG_STICK,
            role = null, // must never claim visible LS slot
            baseX = 700, baseY = 1530, baseW = 1095, baseH = 766, baseRadius = 160,
            landSlot = landSlot,
            hasPortraitSlot = false,
            widthMin = 100, widthMax = 2190,
            heightMin = 100, heightMax = 3504,
        )
        val visibleLs = CrownLayoutSlot.ElementInfo(
            elementId = 3L,
            elementType = Element.ELEMENT_TYPE_ANALOG_STICK,
            role = "LS",
            baseX = 560, baseY = 1480, baseW = 280, baseH = 280, baseRadius = 140,
            landSlot = CrownLayoutSlot.SavedSlot(3504, 2190, 0.16f, 0.68f, 0.12f, 0.12f),
            hasPortraitSlot = false,
            widthMin = 100, widthMax = 2190,
            heightMin = 100, heightMax = 3504,
        )
        val zone = CrownLayoutSlot.portraitControlZone(2190, 3504, density = 2.4625f)
        val map = CrownLayoutSlot.computeDefaultPortraitPlacements(
            listOf(perf, dynamicStick, visibleLs), 2190, 3504, density = 2.4625f, realDensity = 2.4625f
        )
        // Performance bar stays near top
        assertTrue(map.getValue(1L).cy < zone.top)
        // Dynamic stick stays inside lower zone
        assertTrue(map.getValue(2L).cy >= zone.top)
        // Visible LS still receives standard 안 A LS placement
        val expectedLs = CrownLayoutSlot.portraitGamepadPlacements(zone, 2.4625f, 2.4625f).getValue("LS")
        assertEquals(expectedLs, map.getValue(3L))
    }

    @Test fun squarishScreenDetectionMatchesFoldableThreshold() {
        assertTrue(PreferenceConfiguration.isSquarishScreen(1812, 2176)) // ~1.20 foldable
        assertFalse(PreferenceConfiguration.isSquarishScreen(2190, 3504)) // ~1.60 13" tablet
        assertFalse(PreferenceConfiguration.isSquarishScreen(1560, 720)) // ~2.17 phone
    }
}
