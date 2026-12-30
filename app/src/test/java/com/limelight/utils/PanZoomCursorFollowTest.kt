package com.limelight.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class PanZoomCursorFollowTest {

    @Test
    fun centerCursorAt2xAnd3xCentersViewport() {
        val off2 = PanZoomHandler.computeCursorFollowOffset(
            0.5f, 0.5f, 2.0f, 1000f, 600f, 1000f, 600f, false
        )
        assertEquals(-500f, off2[0], 0.01f)
        assertEquals(-300f, off2[1], 0.01f)

        val off3 = PanZoomHandler.computeCursorFollowOffset(
            0.5f, 0.5f, 3.0f, 1000f, 600f, 1000f, 600f, false
        )
        assertEquals(-1000f, off3[0], 0.01f)
        assertEquals(-600f, off3[1], 0.01f)
    }

    @Test
    fun interiorCursorLandsAtExactViewportCenter() {
        val scale = 2.0f
        val w = 1000f
        val h = 600f
        val cx = 0.35f
        val cy = 0.65f

        val off = PanZoomHandler.computeCursorFollowOffset(cx, cy, scale, w, h, w, h, false)
        val screenX = off[0] + cx * (w * scale)
        val screenY = off[1] + cy * (h * scale)
        assertEquals(w / 2f, screenX, 0.01f)
        assertEquals(h / 2f, screenY, 0.01f)
    }

    @Test
    fun cornerAndEdgeCursorClampsWithinBounds() {
        val topLeft = PanZoomHandler.computeCursorFollowOffset(
            0.0f, 0.0f, 2.5f, 1000f, 600f, 1000f, 600f, false
        )
        assertEquals(0f, topLeft[0], 0.01f)
        assertEquals(0f, topLeft[1], 0.01f)

        val bottomRight = PanZoomHandler.computeCursorFollowOffset(
            1.0f, 1.0f, 2.5f, 1000f, 600f, 1000f, 600f, false
        )
        assertEquals(-1500f, bottomRight[0], 0.01f)
        assertEquals(-900f, bottomRight[1], 0.01f)

        // Out-of-range cursor norms are clamped to [0, 1]
        val overshoot = PanZoomHandler.computeCursorFollowOffset(
            -0.4f, 1.7f, 2.0f, 1000f, 600f, 1000f, 600f, false
        )
        assertEquals(0f, overshoot[0], 0.01f)
        assertEquals(-600f, overshoot[1], 0.01f)
    }

    @Test
    fun scaleOneResetsOffsetToZeroRegardlessOfCursor() {
        val off = PanZoomHandler.computeCursorFollowOffset(
            0.15f, 0.9f, 1.0f, 1000f, 600f, 1000f, 600f, false
        )
        assertEquals(0f, off[0], 0.01f)
        assertEquals(0f, off[1], 0.01f)

        // Letterboxed parent respects isTopMode when child fits inside parent
        val centered = PanZoomHandler.constrainOffset(-100f, -100f, 800f, 400f, 1000f, 600f, false)
        assertEquals(100f, centered[0], 0.01f)
        assertEquals(100f, centered[1], 0.01f)

        val topAligned = PanZoomHandler.constrainOffset(-100f, -100f, 800f, 400f, 1000f, 600f, true)
        assertEquals(100f, topAligned[0], 0.01f)
        assertEquals(0f, topAligned[1], 0.01f)
    }

    @Test
    fun containerToStreamRoundTripsAcrossScales() {
        val w = 1000f
        val h = 600f
        for (scale in floatArrayOf(1.0f, 2.0f, 3.5f)) {
            val off = PanZoomHandler.computeCursorFollowOffset(0.4f, 0.6f, scale, w, h, w, h, false)
            val streamX = 480f
            val streamY = 330f
            val containerX = off[0] + streamX * scale
            val containerY = off[1] + streamY * scale
            val mapped = PanZoomHandler.containerToStream(containerX, containerY, scale, off[0], off[1])
            assertEquals(streamX, mapped[0], 0.01f)
            assertEquals(streamY, mapped[1], 0.01f)
        }
    }

    @Test
    fun anchorDeltaToStreamPreventsFeedbackLoopAndClamps() {
        // Initial touch at container (700, 300) when zoomed 2x at (-500, -300) -> stream (600, 300)
        val anchor = PanZoomHandler.containerToStream(700f, 300f, 2.0f, -500f, -300f)
        assertEquals(600f, anchor[0], 0.01f)
        assertEquals(300f, anchor[1], 0.01f)

        // Stationary finger has zero drift regardless of viewport pan
        val still = PanZoomHandler.anchorDeltaToStream(
            anchor[0], anchor[1], 700f, 300f, 700f, 300f, 2.0f, 1000f, 600f
        )
        assertEquals(600f, still[0], 0.01f)
        assertEquals(300f, still[1], 0.01f)

        // Dragging +100px right on screen at 2x moves +50px in stream space
        val dragged = PanZoomHandler.anchorDeltaToStream(
            anchor[0], anchor[1], 700f, 300f, 800f, 260f, 2.0f, 1000f, 600f
        )
        assertEquals(650f, dragged[0], 0.01f)
        assertEquals(280f, dragged[1], 0.01f)

        // Dragging past stream bounds clamps to [0, width] / [0, height]
        val clamped = PanZoomHandler.anchorDeltaToStream(
            anchor[0], anchor[1], 700f, 300f, 2000f, -1000f, 2.0f, 1000f, 600f
        )
        assertEquals(1000f, clamped[0], 0.01f)
        assertEquals(0f, clamped[1], 0.01f)
    }

    @Test
    fun advanceCursorNormUpdatesAndClamps() {
        val next = PanZoomHandler.advanceCursorNorm(0.5f, 0.5f, 192f, -108f, 1920f, 1080f)
        assertEquals(0.6f, next[0], 0.0001f)
        assertEquals(0.4f, next[1], 0.0001f)

        val clamped = PanZoomHandler.advanceCursorNorm(0.95f, 0.05f, 500f, -500f, 1920f, 1080f)
        assertEquals(1.0f, clamped[0], 0.0001f)
        assertEquals(0.0f, clamped[1], 0.0001f)

        val zeroRef = PanZoomHandler.advanceCursorNorm(0.3f, 0.7f, 100f, 100f, 0f, 0f)
        assertEquals(0.3f, zeroRef[0], 0.0001f)
        assertEquals(0.7f, zeroRef[1], 0.0001f)
    }

    @Test
    fun physicalMouseRelativeAccumulationAndClamping() {
        val streamW = 2560f
        val streamH = 1600f
        var cursor = floatArrayOf(0.5f, 0.5f)

        // Multiple relative mouse packets accumulate smoothly
        for (i in 0 until 5) {
            cursor = PanZoomHandler.advanceCursorNorm(cursor[0], cursor[1], 128f, -80f, streamW, streamH)
        }
        assertEquals(0.75f, cursor[0], 0.0001f)
        assertEquals(0.25f, cursor[1], 0.0001f)

        // Viewport centers on accumulated position at 2x zoom within bounds
        val off = PanZoomHandler.computeCursorFollowOffset(
            cursor[0], cursor[1], 2.0f, 1000f, 600f, 1000f, 600f, false
        )
        assertEquals(-1000f, off[0], 0.01f)
        assertEquals(0f, off[1], 0.01f)

        // Large overshoot clamps to stream edges [0, 1] and viewport stays inside bounds
        cursor = PanZoomHandler.advanceCursorNorm(cursor[0], cursor[1], 4000f, 3000f, streamW, streamH)
        assertEquals(1.0f, cursor[0], 0.0001f)
        assertEquals(1.0f, cursor[1], 0.0001f)
        val clampedOff = PanZoomHandler.computeCursorFollowOffset(
            cursor[0], cursor[1], 2.0f, 1000f, 600f, 1000f, 600f, false
        )
        assertEquals(-1000f, clampedOff[0], 0.01f)
        assertEquals(-600f, clampedOff[1], 0.01f)
    }

    @Test
    fun physicalMouseAbsoluteHoverSyncAndScaleReset() {
        val w = 1000f
        val h = 600f
        // Hover/absolute mouse event at (300, 420) -> norm (0.3, 0.7)
        val normX = PanZoomHandler.clamp(300f / w, 0f, 1f)
        val normY = PanZoomHandler.clamp(420f / h, 0f, 1f)
        val zoomed = PanZoomHandler.computeCursorFollowOffset(normX, normY, 2.5f, w, h, w, h, false)
        assertEquals(w / 2f, zoomed[0] + normX * (w * 2.5f), 0.01f)
        assertEquals(h / 2f, zoomed[1] + normY * (h * 2.5f), 0.01f)

        // Returning to 1.0x resets offset to exact (0, 0)
        val reset = PanZoomHandler.computeCursorFollowOffset(normX, normY, 1.0f, w, h, w, h, false)
        assertEquals(0f, reset[0], 0.01f)
        assertEquals(0f, reset[1], 0.01f)
    }
}
