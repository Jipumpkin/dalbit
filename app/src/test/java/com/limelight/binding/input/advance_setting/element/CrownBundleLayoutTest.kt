package com.limelight.binding.input.advance_setting.element

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt

class CrownBundleLayoutTest {

    private val expectedKeys = setOf(
        CrownBundleLayout.KEY_DPAD,
        CrownBundleLayout.KEY_A,
        CrownBundleLayout.KEY_B,
        CrownBundleLayout.KEY_X,
        CrownBundleLayout.KEY_Y,
        CrownBundleLayout.KEY_LB,
        CrownBundleLayout.KEY_LT,
        CrownBundleLayout.KEY_RT,
        CrownBundleLayout.KEY_RB,
        CrownBundleLayout.KEY_BACK,
        CrownBundleLayout.KEY_START,
        CrownBundleLayout.KEY_LS,
        CrownBundleLayout.KEY_RS,
    )

    private val abxyKeys = setOf(
        CrownBundleLayout.KEY_A,
        CrownBundleLayout.KEY_B,
        CrownBundleLayout.KEY_X,
        CrownBundleLayout.KEY_Y,
    )

    private data class Scenario(
        val name: String,
        val w: Int,
        val h: Int,
        val density: Float,
        val insets: CrownBundleLayout.SafeInsets,
        val expectedProfile: CrownBundleLayout.PlatformProfile,
        val checkExactRef: Boolean = false,
        val minAbxyDp: Float = 36f,
    )

    private val scenarios = listOf(
        Scenario(
            name = "tab13_land_default",
            w = 3504, h = 2190, density = 2.4625f,
            insets = CrownBundleLayout.SafeInsets(74f, 0f, 74f, 74f),
            expectedProfile = CrownBundleLayout.PlatformProfile.LARGE_TABLET_LANDSCAPE,
            checkExactRef = true,
        ),
        Scenario(
            name = "tab13_land_extreme_insets",
            w = 3504, h = 2190, density = 2.4625f,
            insets = CrownBundleLayout.SafeInsets(200f, 80f, 200f, 140f),
            expectedProfile = CrownBundleLayout.PlatformProfile.LARGE_TABLET_LANDSCAPE,
        ),
        Scenario(
            name = "tab11_land",
            w = 2560, h = 1600, density = 2.0f,
            insets = CrownBundleLayout.SafeInsets(60f, 0f, 60f, 60f),
            expectedProfile = CrownBundleLayout.PlatformProfile.LARGE_TABLET_LANDSCAPE,
        ),
        Scenario(
            name = "tab8_land_low_dpi",
            w = 1280, h = 800, density = 1.33125f,
            insets = CrownBundleLayout.SafeInsets(40f, 0f, 40f, 40f),
            expectedProfile = CrownBundleLayout.PlatformProfile.COMPACT_TABLET_LANDSCAPE,
        ),
        Scenario(
            name = "tab8_land_hi_dpi",
            w = 2560, h = 1600, density = 2.5f,
            insets = CrownBundleLayout.SafeInsets(75f, 0f, 75f, 75f),
            expectedProfile = CrownBundleLayout.PlatformProfile.COMPACT_TABLET_LANDSCAPE,
        ),
        Scenario(
            name = "fold_unfolded_land",
            w = 2176, h = 1812, density = 2.625f,
            insets = CrownBundleLayout.SafeInsets(79f, 0f, 79f, 79f),
            expectedProfile = CrownBundleLayout.PlatformProfile.COMPACT_TABLET_LANDSCAPE,
        ),
        Scenario(
            name = "phone_2400x1080_left_cutout",
            w = 2400, h = 1080, density = 2.625f,
            insets = CrownBundleLayout.SafeInsets(136f, 0f, 79f, 79f),
            expectedProfile = CrownBundleLayout.PlatformProfile.PHONE_LANDSCAPE,
            minAbxyDp = 42f,
        ),
        Scenario(
            name = "phone_2400x1080_right_cutout",
            w = 2400, h = 1080, density = 2.625f,
            insets = CrownBundleLayout.SafeInsets(79f, 0f, 136f, 79f),
            expectedProfile = CrownBundleLayout.PlatformProfile.PHONE_LANDSCAPE,
            minAbxyDp = 42f,
        ),
        Scenario(
            name = "phone_1560x720",
            w = 1560, h = 720, density = 1.75f,
            insets = CrownBundleLayout.SafeInsets(90f, 0f, 52f, 52f),
            expectedProfile = CrownBundleLayout.PlatformProfile.PHONE_LANDSCAPE,
            minAbxyDp = 42f,
        ),
        Scenario(
            name = "phone_1920x1080",
            w = 1920, h = 1080, density = 3.0f,
            insets = CrownBundleLayout.SafeInsets(120f, 0f, 72f, 72f),
            expectedProfile = CrownBundleLayout.PlatformProfile.PHONE_LANDSCAPE,
        ),
        Scenario(
            name = "fold_folded_land",
            w = 2316, h = 904, density = 2.625f,
            insets = CrownBundleLayout.SafeInsets(120f, 0f, 79f, 79f),
            expectedProfile = CrownBundleLayout.PlatformProfile.PHONE_LANDSCAPE,
        ),
        Scenario(
            name = "tab13_port",
            w = 2190, h = 3504, density = 2.4625f,
            insets = CrownBundleLayout.SafeInsets(74f, 60f, 74f, 74f),
            expectedProfile = CrownBundleLayout.PlatformProfile.PORTRAIT_TABLET,
        ),
        Scenario(
            name = "tab8_port",
            w = 800, h = 1280, density = 1.33125f,
            insets = CrownBundleLayout.SafeInsets(40f, 32f, 40f, 40f),
            expectedProfile = CrownBundleLayout.PlatformProfile.PORTRAIT_TABLET,
        ),
        Scenario(
            name = "fold_unfolded_port",
            w = 1812, h = 2176, density = 2.625f,
            insets = CrownBundleLayout.SafeInsets(79f, 60f, 79f, 79f),
            expectedProfile = CrownBundleLayout.PlatformProfile.PORTRAIT_TABLET,
        ),
    )

    @Test fun classifyPlatformMatchesSupportedFormFactors() {
        for (s in scenarios) {
            assertEquals(
                "${s.name} platform classification",
                s.expectedProfile,
                CrownBundleLayout.classifyPlatform(s.w, s.h, s.density)
            )
        }
    }

    @Test fun gamepadPlacementsRespectSafeInsetsMinSizesAndNoOverlaps() {
        for (s in scenarios) {
            val map = CrownBundleLayout.gamepadPlacements(s.w, s.h, s.density, s.insets)
            assertEquals("${s.name} key set", expectedKeys, map.keys)

            val safe = CrownBundleLayout.safeBounds(s.w, s.h, s.insets)
            val min36dp = ceil(CrownLayoutSlot.MIN_BUTTON_SIDE_DP * s.density).toInt()
            val minAbxyPx = (s.minAbxyDp * s.density).toInt()
            val videoBottom = if (s.h > s.w) {
                safe.top + (s.w * 9f / 16f).roundToInt()
            } else {
                0
            }

            for ((key, p) in map) {
                val l = p.cx - p.w / 2f
                val t = p.cy - p.h / 2f
                val r = l + p.w
                val b = t + p.h

                // Exact ElementController.isElementInSafeHazard predicate
                assertTrue("${s.name} $key left $l < ${s.insets.left}", l >= s.insets.left)
                assertTrue("${s.name} $key top $t < ${s.insets.top}", t >= s.insets.top)
                assertTrue("${s.name} $key right $r > ${s.w - s.insets.right}", r <= s.w - s.insets.right)
                assertTrue("${s.name} $key bottom $b > ${s.h - s.insets.bottom}", b <= s.h - s.insets.bottom)

                // Element constructor pixel minimums
                when (key) {
                    CrownBundleLayout.KEY_DPAD -> {
                        assertTrue("${s.name} DPAD w >= 150 (${p.w})", p.w >= 150)
                        assertTrue("${s.name} DPAD h >= 150 (${p.h})", p.h >= 150)
                    }
                    CrownBundleLayout.KEY_LS -> {
                        assertTrue("${s.name} LS w >= 100 (${p.w})", p.w >= 100)
                        assertTrue("${s.name} LS h >= 100 (${p.h})", p.h >= 100)
                    }
                    else -> {
                        assertTrue("${s.name} $key w >= 50 (${p.w})", p.w >= 50)
                        assertTrue("${s.name} $key h >= 50 (${p.h})", p.h >= 50)
                    }
                }

                // Physical 36dp minimum for all non-exact-13"-reference profiles
                val isExact13Ref = s.w == CrownBundleLayout.REF_W.toInt() && s.h == CrownBundleLayout.REF_H.toInt()
                if (!isExact13Ref) {
                    assertTrue("${s.name} $key w >= 36dp (${p.w} < $min36dp)", p.w >= min36dp)
                    assertTrue("${s.name} $key h >= 36dp (${p.h} < $min36dp)", p.h >= min36dp)
                }
                if (key in abxyKeys) {
                    assertTrue("${s.name} $key >= ${s.minAbxyDp}dp (${p.w} < $minAbxyPx)", p.w >= minAbxyPx)
                }
                if (s.h > s.w) {
                    assertTrue(
                        "${s.name} $key top $t must be below 16:9 video bottom $videoBottom",
                        t >= videoBottom
                    )
                }
            }

            // Pairwise non-overlap check: circles for ABXY pairs, AABB for all others.
            val entries = map.entries.toList()
            for (i in entries.indices) {
                for (j in i + 1 until entries.size) {
                    val (k1, a) = entries[i]
                    val (k2, b) = entries[j]
                    if (k1 in abxyKeys && k2 in abxyKeys) {
                        val dist = hypot((a.cx - b.cx).toDouble(), (a.cy - b.cy).toDouble())
                        val minDist = (a.w + b.w) / 2.0
                        assertTrue(
                            "${s.name}: circular overlap $k1/$k2 (dist=$dist < $minDist)",
                            dist >= minDist
                        )
                    } else {
                        val ox = minOf(a.cx + a.w / 2f, b.cx + b.w / 2f) - maxOf(a.cx - a.w / 2f, b.cx - b.w / 2f)
                        val oy = minOf(a.cy + a.h / 2f, b.cy + b.h / 2f) - maxOf(a.cy - a.h / 2f, b.cy - b.h / 2f)
                        assertFalse(
                            "${s.name}: AABB overlap $k1/$k2 (ox=$ox, oy=$oy)",
                            ox > 0f && oy > 0f
                        )
                    }
                }
            }
        }
    }

    @Test fun exactUserReferencePreservedOn13InchTabletLandscape() {
        val map = CrownBundleLayout.gamepadPlacements(
            canvasW = 3504,
            canvasH = 2190,
            realDensity = 2.4625f,
            safeInsets = CrownBundleLayout.SafeInsets(74f, 0f, 74f, 74f),
        )
        assertEquals(CrownLayoutSlot.Placement(350, 1250, 300, 300, null), map[CrownBundleLayout.KEY_DPAD])
        assertEquals(CrownLayoutSlot.Placement(3050, 1450, 200, 200, 100), map[CrownBundleLayout.KEY_A])
        assertEquals(CrownLayoutSlot.Placement(3200, 1300, 200, 200, 100), map[CrownBundleLayout.KEY_B])
        assertEquals(CrownLayoutSlot.Placement(2900, 1300, 200, 200, 100), map[CrownBundleLayout.KEY_X])
        assertEquals(CrownLayoutSlot.Placement(3050, 1150, 200, 200, 100), map[CrownBundleLayout.KEY_Y])
        assertEquals(CrownLayoutSlot.Placement(350, 450, 250, 100, 47), map[CrownBundleLayout.KEY_LB])
        assertEquals(CrownLayoutSlot.Placement(300, 300, 250, 150, 47), map[CrownBundleLayout.KEY_LT])
        assertEquals(CrownLayoutSlot.Placement(3200, 300, 250, 150, 47), map[CrownBundleLayout.KEY_RT])
        assertEquals(CrownLayoutSlot.Placement(3150, 450, 250, 100, 47), map[CrownBundleLayout.KEY_RB])
        assertEquals(CrownLayoutSlot.Placement(1507, 241, 143, 79, 39), map[CrownBundleLayout.KEY_BACK])
        assertEquals(CrownLayoutSlot.Placement(1997, 241, 143, 79, 39), map[CrownBundleLayout.KEY_START])
        assertEquals(CrownLayoutSlot.Placement(450, 1750, 600, 600, 150), map[CrownBundleLayout.KEY_LS])
        assertEquals(CrownLayoutSlot.Placement(3050, 1850, 604, 500, 34), map[CrownBundleLayout.KEY_RS])
    }
}
