/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.element

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

object WheelPadGeometry {
    private const val FULL_CIRCLE_DEGREES = 360.0f

    enum class WheelShape(val wire: String) {
        CIRCLE("circle"),
        SQUARE4("square4");

        companion object {
            @JvmStatic
            fun fromWire(raw: String?): WheelShape =
                if (raw == SQUARE4.wire) SQUARE4 else CIRCLE
        }
    }

    enum class WheelInteraction(val wire: String) {
        HOLD("hold"),
        TOGGLE("toggle");

        companion object {
            @JvmStatic
            fun resolveInteraction(raw: String?): WheelInteraction =
                if (raw == TOGGLE.wire) TOGGLE else HOLD
        }
    }

    @JvmStatic
    fun sweepAngleDegrees(segmentCount: Int): Float {
        if (segmentCount <= 0) {
            throw IllegalArgumentException("segmentCount must be positive")
        }
        return FULL_CIRCLE_DEGREES / segmentCount
    }

    @JvmStatic
    fun rotationOffsetDegrees(segmentCount: Int, alignSegmentEdge: Boolean): Float {
        return if (alignSegmentEdge) sweepAngleDegrees(segmentCount) / 2.0f else 0.0f
    }

    @JvmStatic
    fun segmentStartAngleDegrees(index: Int, segmentCount: Int, alignSegmentEdge: Boolean): Float {
        val sweepAngle = sweepAngleDegrees(segmentCount)
        return (index * sweepAngle) - (sweepAngle / 2.0f) - 90.0f +
                rotationOffsetDegrees(segmentCount, alignSegmentEdge)
    }

    @JvmStatic
    fun segmentIndexForVector(dx: Float, dy: Float, segmentCount: Int, alignSegmentEdge: Boolean): Int {
        val angleFromTop = Math.toDegrees(Math.atan2(dy.toDouble(), dx.toDouble())) + 90.0
        return segmentIndexForAngleFromTop(angleFromTop, segmentCount, alignSegmentEdge)
    }

    @JvmStatic
    fun segmentIndexForAngleFromTop(angleFromTop: Double, segmentCount: Int, alignSegmentEdge: Boolean): Int {
        val sweepAngle = sweepAngleDegrees(segmentCount)
        val adjustedAngle = normalizeDegrees(
            angleFromTop - rotationOffsetDegrees(segmentCount, alignSegmentEdge) + sweepAngle / 2.0f
        )
        return Math.floor(adjustedAngle / sweepAngle).toInt() % segmentCount
    }

    /**
     * Maps a pointer offset ([dx], [dy]) from the menu center to a 4-quadrant index:
     * 0 = top-left, 1 = top-right, 2 = bottom-left, 3 = bottom-right, or -1 if canceled/outside.
     */
    @JvmStatic
    fun quadrantIndexForVector(
        dx: Float,
        dy: Float,
        halfWidth: Float,
        halfHeight: Float,
        centerDeadzoneRadius: Float,
        requireInsideBounds: Boolean,
    ): Int {
        if (hypot(dx.toDouble(), dy.toDouble()) <= centerDeadzoneRadius) return -1
        if (requireInsideBounds && (abs(dx) > halfWidth || abs(dy) > halfHeight)) return -1
        return when {
            dx < 0f && dy < 0f -> 0
            dx >= 0f && dy < 0f -> 1
            dx < 0f && dy >= 0f -> 2
            else -> 3
        }
    }

    /** Clamps an expanded menu center inside a canvas of [canvasW] x [canvasH]. */
    @JvmStatic
    fun clampExpandCenter(
        anchorX: Float,
        anchorY: Float,
        menuDiameter: Float,
        canvasW: Float,
        canvasH: Float,
    ): Pair<Float, Float> {
        val safeW = canvasW.coerceAtLeast(0f)
        val safeH = canvasH.coerceAtLeast(0f)
        val half = menuDiameter.coerceAtLeast(0f) * 0.5f
        val cx = if (menuDiameter >= safeW) safeW * 0.5f else anchorX.coerceIn(half, safeW - half)
        val cy = if (menuDiameter >= safeH) safeH * 0.5f else anchorY.coerceIn(half, safeH - half)
        return cx to cy
    }

    /**
     * Trigger diameter range that keeps both the trigger button and outer wheel diameter
     * within their bounds when scaled together using [wheelToTriggerRatio].
     */
    @JvmStatic
    fun proportionalTriggerRange(
        wheelToTriggerRatio: Float,
        minTrigger: Int,
        maxTrigger: Int,
        minWheel: Int,
        maxWheel: Int,
    ): IntRange {
        val safeMinT = minTrigger.coerceAtLeast(1)
        val safeMaxT = maxTrigger.coerceAtLeast(safeMinT)
        val safeMinW = minWheel.coerceAtLeast(1)
        val safeMaxW = maxWheel.coerceAtLeast(safeMinW)
        if (wheelToTriggerRatio <= 0f || !wheelToTriggerRatio.isFinite()) {
            return safeMinT..safeMaxT
        }
        val minByWheel = ceil(safeMinW / wheelToTriggerRatio.toDouble() - 1e-5).toInt()
        val maxByWheel = floor(safeMaxW / wheelToTriggerRatio.toDouble() + 1e-5).toInt()
        val lo = maxOf(safeMinT, minByWheel)
        val hi = minOf(safeMaxT, maxByWheel)
        return if (lo <= hi) lo..hi else safeMinT..safeMaxT
    }

    /**
     * Scales trigger and outer wheel diameters proportionally from [targetTrigger] and
     * [wheelToTriggerRatio], clamping both so they stop together at either limit.
     */
    @JvmStatic
    fun scaleProportionally(
        targetTrigger: Int,
        wheelToTriggerRatio: Float,
        minTrigger: Int,
        maxTrigger: Int,
        minWheel: Int,
        maxWheel: Int,
    ): Pair<Int, Int> {
        val range = proportionalTriggerRange(
            wheelToTriggerRatio = wheelToTriggerRatio,
            minTrigger = minTrigger,
            maxTrigger = maxTrigger,
            minWheel = minWheel,
            maxWheel = maxWheel,
        )
        val newTrigger = targetTrigger.coerceIn(range.first, range.last)
        val safeRatio = if (wheelToTriggerRatio > 0f && wheelToTriggerRatio.isFinite()) {
            wheelToTriggerRatio
        } else {
            1f
        }
        val safeMinW = minWheel.coerceAtLeast(1)
        val safeMaxW = maxWheel.coerceAtLeast(safeMinW)
        val newWheel = (newTrigger * safeRatio).roundToInt().coerceIn(safeMinW, safeMaxW)
        return newTrigger to newWheel
    }

    private fun normalizeDegrees(degrees: Double): Double {
        val normalized = degrees % FULL_CIRCLE_DEGREES
        return if (normalized < 0.0) normalized + FULL_CIRCLE_DEGREES else normalized
    }
}
