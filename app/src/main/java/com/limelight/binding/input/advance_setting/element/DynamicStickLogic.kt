package com.limelight.binding.input.advance_setting.element

import kotlin.math.hypot

/**
 * Pure geometry and tracking logic for dynamic (center-following) invisible analog sticks.
 * Kept Android-free so it can be verified directly by JVM unit tests.
 */
object DynamicStickLogic {
    const val DEFAULT_FOLLOW_GAIN_PERCENT = 100
    const val MIN_FOLLOW_GAIN_PERCENT = 30
    const val MAX_FOLLOW_GAIN_PERCENT = 100

    const val DEFAULT_FOLLOW_AT_PERCENT = 100
    const val MIN_FOLLOW_AT_PERCENT = 85
    const val MAX_FOLLOW_AT_PERCENT = 125

    data class StepResult(
        val centerX: Float,
        val centerY: Float,
        val knobX: Float,
        val knobY: Float,
        val clampedDistance: Float,
        /** Normalized deflection ratio in 0.0 .. 1.0 relative to travel. */
        val deflectionRatio: Double,
        /** Normalized horizontal output in -1.0 .. 1.0 (+X = right). */
        val outputX: Float,
        /** Normalized vertical output in -1.0 .. 1.0 (+Y = up, matching Moonlight stick axes). */
        val outputY: Float,
    )

    fun normalizeFollowGain(percent: Int): Int =
        percent.coerceIn(MIN_FOLLOW_GAIN_PERCENT, MAX_FOLLOW_GAIN_PERCENT)

    fun normalizeFollowAt(percent: Int): Int =
        percent.coerceIn(MIN_FOLLOW_AT_PERCENT, MAX_FOLLOW_AT_PERCENT)

    fun readEnabled(raw: Any?): Boolean = when (raw) {
        is Boolean -> raw
        is String -> raw.toBooleanStrictOrNull() ?: false
        is Number -> raw.toInt() != 0
        else -> false
    }

    fun readPercent(raw: Any?, defaultValue: Int, min: Int, max: Int): Int {
        val parsed = when (raw) {
            is Number -> raw.toInt()
            is String -> raw.toIntOrNull() ?: raw.toDoubleOrNull()?.toInt()
            else -> null
        } ?: return defaultValue
        return parsed.coerceIn(min, max)
    }

    /** Padding inside the touch area bounds so the moving stick base stays inside the frame. */
    fun clampPadding(outerRadius: Float, areaWidth: Float, areaHeight: Float): Float {
        val minSide = minOf(areaWidth, areaHeight).coerceAtLeast(0f)
        return minOf(outerRadius.coerceAtLeast(0f) * 0.45f, minSide * 0.25f)
    }

    /**
     * Advances the stick center and knob position for a pointer at ([pointerX], [pointerY]).
     *
     * When [followEnabled] is true and pointer distance exceeds `travel * followAtPercent / 100`,
     * the stick center slides toward the pointer scaled by `followGainPercent / 100` and is clamped
     * inside [areaWidth] x [areaHeight] without jumping backwards if touch began inside the margin.
     */
    fun step(
        pointerX: Float,
        pointerY: Float,
        currentCenterX: Float,
        currentCenterY: Float,
        outerRadius: Float,
        travel: Float,
        areaWidth: Float,
        areaHeight: Float,
        followEnabled: Boolean,
        followGainPercent: Int = DEFAULT_FOLLOW_GAIN_PERCENT,
        followAtPercent: Int = DEFAULT_FOLLOW_AT_PERCENT,
    ): StepResult {
        var centerX = currentCenterX
        var centerY = currentCenterY
        var dx = pointerX - centerX
        var dy = pointerY - centerY
        var dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        val safeTravel = travel.coerceAtLeast(0f)

        if (followEnabled && safeTravel > 0f) {
            val safeAt = normalizeFollowAt(followAtPercent)
            val safeGain = normalizeFollowGain(followGainPercent) / 100f
            val threshold = safeTravel * (safeAt / 100f)
            if (dist > threshold && dist > 0f) {
                val excess = dist - threshold
                val ux = dx / dist
                val uy = dy / dist
                val rawNextX = centerX + ux * excess * safeGain
                val rawNextY = centerY + uy * excess * safeGain

                val safeW = areaWidth.coerceAtLeast(0f)
                val safeH = areaHeight.coerceAtLeast(0f)
                val pad = clampPadding(outerRadius, safeW, safeH)
                val minX = minOf(pad, centerX).coerceAtLeast(0f)
                val maxX = maxOf(safeW - pad, centerX).coerceAtMost(safeW)
                val minY = minOf(pad, centerY).coerceAtLeast(0f)
                val maxY = maxOf(safeH - pad, centerY).coerceAtMost(safeH)

                centerX = rawNextX.coerceIn(minX, maxOf(minX, maxX))
                centerY = rawNextY.coerceIn(minY, maxOf(minY, maxY))

                dx = pointerX - centerX
                dy = pointerY - centerY
                dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            }
        }

        val clampedDist = dist.coerceAtMost(safeTravel)
        val knobX: Float
        val knobY: Float
        val outputX: Float
        val outputY: Float
        if (dist > 0.0001f && safeTravel > 0f) {
            val ratio = clampedDist / dist
            val clampedDx = dx * ratio
            val clampedDy = dy * ratio
            knobX = centerX + clampedDx
            knobY = centerY + clampedDy
            outputX = (clampedDx / safeTravel).coerceIn(-1f, 1f)
            outputY = (-clampedDy / safeTravel).coerceIn(-1f, 1f)
        } else {
            knobX = centerX
            knobY = centerY
            outputX = 0f
            outputY = 0f
        }
        val deflection = if (safeTravel > 0f) (clampedDist / safeTravel).toDouble().coerceIn(0.0, 1.0) else 0.0

        return StepResult(
            centerX = centerX,
            centerY = centerY,
            knobX = knobX,
            knobY = knobY,
            clampedDistance = clampedDist,
            deflectionRatio = deflection,
            outputX = outputX,
            outputY = outputY,
        )
    }
}
