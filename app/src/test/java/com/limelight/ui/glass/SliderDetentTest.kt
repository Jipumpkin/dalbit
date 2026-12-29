package com.limelight.ui.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SliderDetentTest {
    private val travel = 1000f
    private val capture = 18f
    private val release = 36f
    private val detent = SliderDetent(capturePx = capture, releasePx = release)

    @Test fun identicalCaptureAndReleaseAcrossAllFiveCheckpoints() {
        for (cp in SliderCheckpoints) {
            val d = SliderDetent(capturePx = capture, releasePx = release)
            val cpPx = cp * travel

            // Enter from the right (except 1f) or left (at 1f)
            if (cp < 1f) {
                d.start(1f.takeIf { cp + 0.1f > 1f } ?: (cp + 0.1f), travel)
                assertEquals("cp=$cp free just outside capture", (cpPx + capture + 2f) / travel, d.resolve(cpPx + capture + 2f, travel), 0.0001f)
                assertEquals("cp=$cp captures at radius", cp, d.resolve(cpPx + capture, travel), 0.0001f)
                assertEquals("cp=$cp lockedCheckpoint", cp, d.lockedCheckpoint)
                assertEquals("cp=$cp lingers at release edge", cp, d.resolve(cpPx + release, travel), 0.0001f)
                assertEquals("cp=$cp breaks out past release", (cpPx + release + 2f) / travel, d.resolve(cpPx + release + 2f, travel), 0.0001f)
                assertNull("cp=$cp unlocked", d.lockedCheckpoint)
            } else {
                d.start(0.9f, travel)
                assertEquals("cp=1 free just outside capture", (cpPx - capture - 2f) / travel, d.resolve(cpPx - capture - 2f, travel), 0.0001f)
                assertEquals("cp=1 captures at radius", 1f, d.resolve(cpPx - capture, travel), 0.0001f)
                assertEquals("cp=1 lockedCheckpoint", 1f, d.lockedCheckpoint)
                assertEquals("cp=1 lingers at release edge", 1f, d.resolve(cpPx - release, travel), 0.0001f)
                assertEquals("cp=1 breaks out past release", (cpPx - release - 2f) / travel, d.resolve(cpPx - release - 2f, travel), 0.0001f)
                assertNull("cp=1 unlocked", d.lockedCheckpoint)
            }
        }
    }

    @Test fun fastSwipePassesThroughMiddleCheckpointsWithoutSnappingBack() {
        for (cp in floatArrayOf(0.25f, 0.5f, 0.75f)) {
            val d = SliderDetent(capturePx = capture, releasePx = release)
            val cpPx = cp * travel
            d.start((cpPx - 80f) / travel, travel)
            assertEquals((cpPx + 80f) / travel, d.resolve(cpPx + 80f, travel), 0.0001f)
            assertNull(d.lockedCheckpoint)
        }
    }

    @Test fun overscrollPullingBackFromEndsLingersSymmetrically() {
        detent.start(0.9f, travel)
        assertEquals(1f, detent.resolve(travel - 10f, travel), 0.0001f)
        assertEquals(1f, detent.resolve(travel + 60f, travel), 0.0001f)
        assertEquals(1f, detent.resolve(travel - release, travel), 0.0001f)
        assertEquals((travel - release - 4f) / travel, detent.resolve(travel - release - 4f, travel), 0.0001f)

        detent.start(0.1f, travel)
        assertEquals(0f, detent.resolve(10f, travel), 0.0001f)
        assertEquals(0f, detent.resolve(-60f, travel), 0.0001f)
        assertEquals(0f, detent.resolve(release, travel), 0.0001f)
        assertEquals((release + 4f) / travel, detent.resolve(release + 4f, travel), 0.0001f)
    }

    @Test fun snapTapMatchesAllFiveCheckpoints() {
        for (cp in SliderCheckpoints) {
            assertEquals("tap cp=$cp", cp, detent.snapTap(cp * travel, travel), 0.0001f)
        }
        assertEquals(0.12f, detent.snapTap(120f, travel), 0.0001f)
        assertEquals(0.62f, detent.snapTap(620f, travel), 0.0001f)
    }

    @Test fun sliderFillWidthMatchesStartCenterAndEnd() {
        val trackW = 1000f
        val knobW = 100f
        val knobHalf = knobW / 2f
        val trav = trackW - knobW
        assertEquals(0, sliderFillWidth(0f, trackW, knobW))
        for (p in floatArrayOf(0.25f, 0.5f, 0.75f)) {
            assertEquals((knobHalf + p * trav).toInt(), sliderFillWidth(p, trackW, knobW))
        }
        assertEquals(trackW.toInt(), sliderFillWidth(1f, trackW, knobW))
    }
}
