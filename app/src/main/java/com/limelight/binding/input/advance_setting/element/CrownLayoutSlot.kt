package com.limelight.binding.input.advance_setting.element

import kotlin.math.roundToInt

/**
 * Pure geometry, orientation-slot serialization, default portrait layout (안 A),
 * and cross-screen scaling helpers for Control Deck elements.
 * Kept Android-free for direct JVM unit testing.
 */
object CrownLayoutSlot {
    const val EXTRA_PORTRAIT_LAYOUT = "layoutP"

    const val KEY_REF_W = "refW"
    const val KEY_REF_H = "refH"
    const val KEY_ANCHOR_X = "anchorX"
    const val KEY_ANCHOR_Y = "anchorY"
    const val KEY_REL_W = "relW"
    const val KEY_REL_H = "relH"
    const val KEY_CX = "cx"
    const val KEY_CY = "cy"
    const val KEY_W = "w"
    const val KEY_H = "h"
    const val KEY_R = "r"

    const val MIN_BUTTON_SIDE_DP = 36f

    data class SavedSlot(
        val refW: Int,
        val refH: Int,
        val anchorX: Float,
        val anchorY: Float,
        val relW: Float,
        val relH: Float,
        val cx: Int? = null,
        val cy: Int? = null,
        val w: Int? = null,
        val h: Int? = null,
        val r: Int? = null,
    )

    data class Placement(
        val cx: Int,
        val cy: Int,
        val w: Int,
        val h: Int,
        val radius: Int? = null,
    )

    data class Zone(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
    ) {
        val width: Int get() = (right - left).coerceAtLeast(1)
        val height: Int get() = (bottom - top).coerceAtLeast(1)
    }

    data class ElementInfo(
        val elementId: Long,
        val elementType: Int,
        val role: String?,
        val baseX: Int,
        val baseY: Int,
        val baseW: Int,
        val baseH: Int,
        val baseRadius: Int,
        val landSlot: SavedSlot?,
        val hasPortraitSlot: Boolean,
        val inGroup: Boolean = false,
        val enforceMinDp: Boolean = true,
        val widthMin: Int = 36,
        val widthMax: Int = Int.MAX_VALUE,
        val heightMin: Int = 36,
        val heightMax: Int = Int.MAX_VALUE,
    )

    fun isPortraitCanvas(canvasW: Int, canvasH: Int): Boolean = canvasH > canvasW

    /**
     * In portrait with a landscape video resolution and Control Deck enabled,
     * push the stream container to the top edge so the lower area stays clear for buttons.
     */
    @JvmStatic
    fun shouldAlignStreamTop(
        userAlignTopCenter: Boolean,
        isPortraitWindow: Boolean,
        displayWidth: Int,
        displayHeight: Int,
        controlDeckEnabled: Boolean,
    ): Boolean {
        if (userAlignTopCenter) return true
        return isPortraitWindow && controlDeckEnabled && displayWidth > displayHeight
    }

    fun readSlot(raw: Any?): SavedSlot? {
        val map = raw as? Map<*, *> ?: return null
        val refW = readInt(map[KEY_REF_W]) ?: return null
        val refH = readInt(map[KEY_REF_H]) ?: return null
        val anchorX = readFloat(map[KEY_ANCHOR_X]) ?: return null
        val anchorY = readFloat(map[KEY_ANCHOR_Y]) ?: return null
        val relW = readFloat(map[KEY_REL_W]) ?: return null
        val relH = readFloat(map[KEY_REL_H]) ?: return null
        if (refW <= 0 || refH <= 0) return null
        if (!anchorX.isFinite() || !anchorY.isFinite()) return null
        if (!relW.isFinite() || !relH.isFinite() || relW <= 0f || relH <= 0f) return null
        return SavedSlot(
            refW = refW,
            refH = refH,
            anchorX = anchorX,
            anchorY = anchorY,
            relW = relW,
            relH = relH,
            cx = readInt(map[KEY_CX]),
            cy = readInt(map[KEY_CY]),
            w = readInt(map[KEY_W]),
            h = readInt(map[KEY_H]),
            r = readInt(map[KEY_R]),
        )
    }

    /** Reads the legacy top-level landscape layout keys without altering their schema. */
    fun readLandscapeSlot(extras: Map<String, Any>): SavedSlot? {
        val refW = readInt(extras[KEY_REF_W]) ?: return null
        val refH = readInt(extras[KEY_REF_H]) ?: return null
        val anchorX = readFloat(extras[KEY_ANCHOR_X]) ?: return null
        val anchorY = readFloat(extras[KEY_ANCHOR_Y]) ?: return null
        val relW = readFloat(extras[KEY_REL_W]) ?: return null
        val relH = readFloat(extras[KEY_REL_H]) ?: return null
        if (refW <= 0 || refH <= 0) return null
        if (!anchorX.isFinite() || !anchorY.isFinite()) return null
        if (!relW.isFinite() || !relH.isFinite() || relW <= 0f || relH <= 0f) return null
        return SavedSlot(
            refW = refW,
            refH = refH,
            anchorX = anchorX,
            anchorY = anchorY,
            relW = relW,
            relH = relH,
        )
    }

    fun writeSlot(
        refW: Int,
        refH: Int,
        cx: Int,
        cy: Int,
        w: Int,
        h: Int,
        radius: Int? = null,
    ): MutableMap<String, Any> {
        val shortSide = minOf(refW, refH).toFloat().coerceAtLeast(1f)
        val map = LinkedHashMap<String, Any>(11)
        map[KEY_REF_W] = refW
        map[KEY_REF_H] = refH
        map[KEY_ANCHOR_X] = cx.toFloat() / refW.coerceAtLeast(1)
        map[KEY_ANCHOR_Y] = cy.toFloat() / refH.coerceAtLeast(1)
        map[KEY_REL_W] = w / shortSide
        map[KEY_REL_H] = h / shortSide
        map[KEY_CX] = cx
        map[KEY_CY] = cy
        map[KEY_W] = w
        map[KEY_H] = h
        if (radius != null && radius > 0) map[KEY_R] = radius
        return map
    }

    /** Updates only top-level legacy landscape keys; leaves portrait and feature keys untouched. */
    fun writeLandscapeExtras(
        extras: MutableMap<String, Any>,
        canvasW: Int,
        canvasH: Int,
        cx: Int,
        cy: Int,
        w: Int,
        h: Int,
    ) {
        val shortSide = minOf(canvasW, canvasH).toFloat().coerceAtLeast(1f)
        extras[KEY_REF_W] = canvasW
        extras[KEY_REF_H] = canvasH
        extras[KEY_ANCHOR_X] = cx.toFloat() / canvasW.coerceAtLeast(1)
        extras[KEY_ANCHOR_Y] = cy.toFloat() / canvasH.coerceAtLeast(1)
        extras[KEY_REL_W] = w / shortSide
        extras[KEY_REL_H] = h / shortSide
    }

    /**
     * Scales a button corner radius at draw time so circles stay circular and rounded
     * rectangles keep their visual proportion across screen sizes without mutating DB values.
     */
    fun scaleCornerRadius(
        savedRadius: Int,
        baseW: Int,
        baseH: Int,
        drawnW: Int,
        drawnH: Int,
    ): Float {
        val currMin = minOf(drawnW, drawnH).toFloat().coerceAtLeast(0f)
        if (savedRadius <= 0 || currMin <= 0f) return 0f
        val baseMin = minOf(baseW, baseH).toFloat()
        if (baseMin <= 0f || baseMin == currMin) {
            return savedRadius.toFloat().coerceIn(0f, currMin * 0.5f)
        }
        // Preserve full circles / stadium pills cleanly even when rounded to integer pixels.
        if (savedRadius >= baseMin * 0.49f) {
            return currMin * 0.5f
        }
        return (savedRadius.toFloat() * (currMin / baseMin)).coerceIn(0f, currMin * 0.5f)
    }

    /**
     * Resolves runtime placement from a saved orientation slot for a canvas of [canvasW] x [canvasH].
     * On the exact basis canvas with saved pixel coords, returns exact stored values verbatim.
     * On a different canvas size, applies proportional scaling with a 36dp minimum floor and
     * nearest-edge / corner anchoring.
     */
    fun resolvePlacementFromSlot(
        slot: SavedSlot,
        canvasW: Int,
        canvasH: Int,
        realDensity: Float,
        enforceMinDp: Boolean,
        widthMin: Int,
        widthMax: Int,
        heightMin: Int,
        heightMax: Int,
        baseRadius: Int = 0,
        baseWidthForRadius: Int = 0,
    ): Placement {
        if (slot.refW == canvasW && slot.refH == canvasH &&
            slot.cx != null && slot.cy != null && slot.w != null && slot.h != null
        ) {
            val exactRadius = (slot.r ?: baseRadius).takeIf { it > 0 }
            return Placement(slot.cx, slot.cy, slot.w, slot.h, exactRadius)
        }

        val shortOld = minOf(slot.refW, slot.refH).toFloat().coerceAtLeast(1f)
        val shortNew = minOf(canvasW, canvasH).toFloat().coerceAtLeast(1f)
        val scale = shortNew / shortOld

        var targetW = (slot.relW * shortNew).roundToInt().coerceAtLeast(1)
        var targetH = (slot.relH * shortNew).roundToInt().coerceAtLeast(1)

        if (enforceMinDp && realDensity > 0f && realDensity.isFinite()) {
            val minSidePx = (MIN_BUTTON_SIDE_DP * realDensity).roundToInt().coerceAtLeast(1)
            val smallest = minOf(targetW, targetH)
            if (smallest < minSidePx) {
                val bump = minSidePx.toFloat() / smallest.toFloat()
                targetW = (targetW * bump).roundToInt()
                targetH = (targetH * bump).roundToInt()
            }
        }

        val capW = minOf(widthMax, canvasW).coerceAtLeast(1)
        val capH = minOf(heightMax, canvasH).coerceAtLeast(1)
        val floorW = widthMin.coerceAtMost(capW).coerceAtLeast(1)
        val floorH = heightMin.coerceAtMost(capH).coerceAtLeast(1)
        val finalW = targetW.coerceIn(floorW, capW)
        val finalH = targetH.coerceIn(floorH, capH)

        val cx = resolveNearestEdgeAxis(slot.anchorX, slot.refW, canvasW, finalW, scale)
        val cy = resolveNearestEdgeAxis(slot.anchorY, slot.refH, canvasH, finalH, scale)

        val radiusRef = slot.r ?: baseRadius
        val wRef = (slot.w ?: baseWidthForRadius).coerceAtLeast(1)
        val scaledRadius = if (radiusRef > 0) {
            (radiusRef.toFloat() * finalW / wRef).roundToInt().coerceAtLeast(10)
        } else {
            null
        }
        return Placement(cx, cy, finalW, finalH, scaledRadius)
    }

    private fun resolveNearestEdgeAxis(
        anchor: Float,
        oldSize: Int,
        newSize: Int,
        itemSize: Int,
        scale: Float,
    ): Int {
        val cell = (anchor * 3f).toInt().coerceIn(0, 2)
        val raw = when (cell) {
            0 -> (anchor * oldSize * scale).roundToInt()
            2 -> (newSize - (1f - anchor) * oldSize * scale).roundToInt()
            else -> (newSize / 2f + (anchor - 0.5f) * oldSize * scale).roundToInt()
        }
        val half = itemSize / 2
        return if (newSize > itemSize) raw.coerceIn(half, newSize - (itemSize - half)) else newSize / 2
    }

    /**
     * Lower control region below a top-aligned 16:9 video in portrait (안 A).
     */
    fun portraitControlZone(
        canvasW: Int,
        canvasH: Int,
        topInsetPx: Int = 0,
        bottomInsetPx: Int = 0,
        density: Float = 2f,
        leftInsetPx: Int = 0,
        rightInsetPx: Int = 0,
    ): Zone {
        val safeDensity = density.coerceAtLeast(0.5f)
        val videoBottom = topInsetPx + (canvasW * 9f / 16f).roundToInt()
        val gap = (12f * safeDensity).roundToInt()
        val padX = (12f * safeDensity).roundToInt().coerceAtMost(canvasW / 12)
        val padBottom = maxOf(bottomInsetPx, (12f * safeDensity).roundToInt())
        val left = maxOf(leftInsetPx, padX).coerceAtMost((canvasW - 1).coerceAtLeast(0))
        val right = (canvasW - maxOf(rightInsetPx, padX)).coerceAtLeast(left + 1)
        val minTop = maxOf(topInsetPx, (canvasH * 0.36f).roundToInt())
        val maxTop = (canvasH * 0.54f).roundToInt()
        val top = (videoBottom + gap).coerceIn(minTop, maxOf(minTop, maxTop))
        val bottomLimit = (canvasH - bottomInsetPx).coerceAtLeast(top + 1).coerceAtMost(canvasH)
        val bottom = (canvasH - padBottom).coerceAtLeast(top + (120f * safeDensity).roundToInt()).coerceAtMost(bottomLimit)
        return Zone(left, top, right, bottom)
    }

    /**
     * Staggered 안 A gamepad layout for the given portrait zone.
     * Verified non-overlapping on 13" portrait, 8" portrait, and foldable unfolded portrait.
     */
    fun portraitGamepadPlacements(
        zone: Zone,
        density: Float,
        realDensity: Float,
    ): Map<String, Placement> {
        val d = density.coerceAtLeast(0.5f)
        val minSide = (MIN_BUTTON_SIDE_DP * realDensity.coerceAtLeast(0.5f)).roundToInt().coerceAtLeast(1)
        val w = zone.width
        val h = zone.height

        fun dp(v: Float): Int = (v * d).roundToInt()
        fun clampCenterX(cx: Int, elW: Int): Int =
            cx.coerceIn(zone.left + elW / 2, maxOf(zone.left + elW / 2, zone.right - (elW - elW / 2)))
        fun clampCenterY(cy: Int, elH: Int): Int =
            cy.coerceIn(zone.top + elH / 2, maxOf(zone.top + elH / 2, zone.bottom - (elH - elH / 2)))

        val shoulderH = minOf((h * 0.105f).roundToInt(), dp(48f)).coerceAtLeast(minSide)
        val shoulderW = minOf((w * 0.19f).roundToInt(), dp(104f)).coerceAtLeast(minOf(w / 5, maxOf(minSide, dp(58f))))
        val pillH = minOf((shoulderH * 0.80f).roundToInt(), dp(38f)).coerceAtLeast(minSide)
        val pillW = minOf((w * 0.15f).roundToInt(), dp(80f)).coerceAtLeast(minOf(w / 6, maxOf(minSide, dp(54f))))

        val shoulderY = clampCenterY(zone.top + shoulderH / 2 + dp(6f), shoulderH)
        val pillY = clampCenterY(shoulderY + shoulderH / 2 + pillH / 2 + dp(12f), pillH)

        // Reserve space for shoulder row above and bottom margin below.
        val bodyTop = pillY + pillH / 2 + dp(8f)
        val bodyH = (zone.bottom - bodyTop).coerceAtLeast(minSide * 4)

        val stickSize = minOf((w * 0.25f).roundToInt(), (bodyH * 0.43f).roundToInt(), dp(148f))
            .coerceAtLeast(minOf(w / 3, maxOf(minSide * 2, dp(76f))))
        val dpadSize = minOf((w * 0.20f).roundToInt(), (bodyH * 0.36f).roundToInt(), dp(116f))
            .coerceAtLeast(minOf(w / 3, maxOf(minSide * 2, dp(68f))))
        val rsSize = (stickSize * 0.80f).roundToInt().coerceAtLeast(minOf(w / 3, maxOf(minSide * 2, dp(64f))))
        val faceSize = minOf((stickSize * 0.42f).roundToInt(), (bodyH * 0.18f).roundToInt(), dp(56f))
            .coerceAtLeast(minSide)
        val faceOffset = (faceSize * 1.05f).roundToInt()

        val midRowY = clampCenterY(bodyTop + (bodyH * 0.30f).roundToInt(), maxOf(stickSize, faceSize + faceOffset * 2))
        val lowRowY = clampCenterY(
            maxOf(
                bodyTop + (bodyH * 0.78f).roundToInt(),
                midRowY + maxOf(stickSize / 2, faceOffset + faceSize / 2) + maxOf(dpadSize, rsSize) / 2 + dp(10f)
            ),
            maxOf(dpadSize, rsSize)
        )

        val leftStickX = clampCenterX(zone.left + (w * 0.17f).roundToInt(), stickSize)
        val rightClusterX = clampCenterX(zone.left + (w * 0.83f).roundToInt(), faceSize + faceOffset * 2)
        val dpadX = clampCenterX(zone.left + (w * 0.36f).roundToInt(), dpadSize)
        val rightStickX = clampCenterX(zone.left + (w * 0.64f).roundToInt(), rsSize)

        val out = LinkedHashMap<String, Placement>(13)
        out["lt"] = Placement(clampCenterX(zone.left + (w * 0.11f).roundToInt(), shoulderW), shoulderY, shoulderW, shoulderH, minOf(dp(14f), shoulderH / 2))
        out["g256"] = Placement(clampCenterX(zone.left + (w * 0.33f).roundToInt(), shoulderW), shoulderY, shoulderW, shoulderH, minOf(dp(14f), shoulderH / 2))
        out["g512"] = Placement(clampCenterX(zone.left + (w * 0.67f).roundToInt(), shoulderW), shoulderY, shoulderW, shoulderH, minOf(dp(14f), shoulderH / 2))
        out["rt"] = Placement(clampCenterX(zone.left + (w * 0.89f).roundToInt(), shoulderW), shoulderY, shoulderW, shoulderH, minOf(dp(14f), shoulderH / 2))

        out["g32"] = Placement(clampCenterX(zone.left + (w * 0.42f).roundToInt(), pillW), pillY, pillW, pillH, pillH / 2)
        out["g16"] = Placement(clampCenterX(zone.left + (w * 0.58f).roundToInt(), pillW), pillY, pillW, pillH, pillH / 2)

        out["LS"] = Placement(leftStickX, midRowY, stickSize, stickSize, stickSize / 2)
        out["DPAD"] = Placement(dpadX, lowRowY, dpadSize, dpadSize, null)
        out["RS"] = Placement(rightStickX, lowRowY, rsSize, rsSize, rsSize / 2)

        val fr = faceSize / 2
        out["g4096"] = Placement(rightClusterX, midRowY + faceOffset, faceSize, faceSize, fr) // A
        out["g8192"] = Placement(rightClusterX + faceOffset, midRowY, faceSize, faceSize, fr) // B
        out["g16384"] = Placement(rightClusterX - faceOffset, midRowY, faceSize, faceSize, fr) // X
        out["g32768"] = Placement(rightClusterX, midRowY - faceOffset, faceSize, faceSize, fr) // Y
        return out
    }

    /**
     * Computes default portrait (안 A) runtime placements for elements that do not yet
     * have a saved portrait slot ([EXTRA_PORTRAIT_LAYOUT]). Never mutates saved data.
     */
    fun computeDefaultPortraitPlacements(
        elements: List<ElementInfo>,
        canvasW: Int,
        canvasH: Int,
        topInsetPx: Int = 0,
        bottomInsetPx: Int = 0,
        density: Float = 2f,
        realDensity: Float = density,
    ): Map<Long, Placement> {
        if (canvasW <= 0 || canvasH <= 0 || elements.isEmpty()) return emptyMap()
        val zone = portraitControlZone(canvasW, canvasH, topInsetPx, bottomInsetPx, density)
        val gamepadSlots = portraitGamepadPlacements(zone, density, realDensity)
        val claimedRoles = HashSet<String>()
        val result = LinkedHashMap<Long, Placement>()

        for (el in elements) {
            if (el.hasPortraitSlot) continue
            // SimplifyPerformance stays in the top bar region instead of overlapping bottom buttons.
            if (el.elementType == Element.ELEMENT_TYPE_SIMPLIFY_PERFORMANCE) {
                val ax = el.landSlot?.anchorX ?: 0.5f
                val w = el.baseW.coerceIn(1, canvasW)
                val h = el.baseH.coerceIn(1, canvasH)
                val cx = (ax * canvasW).roundToInt().coerceIn(w / 2, maxOf(w / 2, canvasW - (w - w / 2)))
                val topY = (topInsetPx + h / 2 + (8f * density).roundToInt()).coerceAtMost(canvasH - h / 2)
                result[el.elementId] = Placement(cx, topY, w, h, null)
                continue
            }

            // Use staggered 안 A template for the first occurrence of each standard gamepad control.
            val role = el.role
            if (!el.inGroup && role != null && role in gamepadSlots && claimedRoles.add(role)) {
                val preset = gamepadSlots.getValue(role)
                result[el.elementId] = preset
                continue
            }

            // Generic fallback for custom buttons, dynamic sticks, groups, and duplicate roles:
            // map proportionally into the bottom control zone below the video.
            val slot = el.landSlot
            val shortRef = slot?.let { minOf(it.refW, it.refH).toFloat() }?.coerceAtLeast(1f)
                ?: minOf(canvasW, canvasH).toFloat().coerceAtLeast(1f)
            val zoneScale = minOf(
                zone.width.toFloat() / maxOf(slot?.refW ?: canvasW, 1),
                zone.height.toFloat() / maxOf(slot?.refH ?: canvasH, 1)
            ).coerceIn(0.45f, 1.35f)
            val isInvisibleStick = el.elementType == Element.ELEMENT_TYPE_INVISIBLE_ANALOG_STICK ||
                el.elementType == Element.ELEMENT_TYPE_INVISIBLE_DIGITAL_STICK

            var targetW = if (slot != null) {
                if (isInvisibleStick) (slot.relW * shortRef * zoneScale).roundToInt()
                else (slot.relW * minOf(canvasW, canvasH).toFloat() * 0.85f).roundToInt()
            } else {
                (el.baseW * zoneScale).roundToInt()
            }
            var targetH = if (slot != null) {
                if (isInvisibleStick) (slot.relH * shortRef * zoneScale).roundToInt()
                else (slot.relH * minOf(canvasW, canvasH).toFloat() * 0.85f).roundToInt()
            } else {
                (el.baseH * zoneScale).roundToInt()
            }

            targetW = targetW.coerceAtLeast(1)
            targetH = targetH.coerceAtLeast(1)
            if (el.enforceMinDp && realDensity > 0f && realDensity.isFinite()) {
                val minSidePx = (MIN_BUTTON_SIDE_DP * realDensity).roundToInt().coerceAtLeast(1)
                val smallest = minOf(targetW, targetH)
                if (smallest < minSidePx) {
                    val bump = minSidePx.toFloat() / smallest.toFloat()
                    targetW = (targetW * bump).roundToInt()
                    targetH = (targetH * bump).roundToInt()
                }
            }

            val capW = minOf(el.widthMax, if (isInvisibleStick) zone.width else canvasW).coerceAtLeast(1)
            val capH = minOf(el.heightMax, if (isInvisibleStick) zone.height else canvasH).coerceAtLeast(1)
            val floorW = el.widthMin.coerceAtMost(capW).coerceAtLeast(1)
            val floorH = el.heightMin.coerceAtMost(capH).coerceAtLeast(1)
            val finalW = targetW.coerceIn(floorW, capW)
            val finalH = targetH.coerceIn(floorH, capH)

            val ax = (slot?.anchorX ?: (el.baseX.toFloat() / maxOf(canvasW, 1))).coerceIn(0f, 1f)
            val ay = (slot?.anchorY ?: (el.baseY.toFloat() / maxOf(canvasH, 1))).coerceIn(0f, 1f)
            val cx = (zone.left + ax * zone.width).roundToInt()
                .coerceIn(finalW / 2, maxOf(finalW / 2, canvasW - (finalW - finalW / 2)))
            val cy = (zone.top + ay * zone.height).roundToInt()
                .coerceIn(finalH / 2, maxOf(finalH / 2, canvasH - (finalH - finalH / 2)))

            val radius = if (el.baseRadius > 0 && el.baseW > 0) {
                (el.baseRadius.toFloat() * finalW / el.baseW)
                    .roundToInt()
                    .coerceIn(10, maxOf(10, minOf(finalW, finalH) / 2))
            } else {
                null
            }
            result[el.elementId] = Placement(cx, cy, finalW, finalH, radius)
        }
        return result
    }

    private fun readInt(raw: Any?): Int? = when (raw) {
        is Number -> raw.toInt()
        is String -> raw.toIntOrNull() ?: raw.toDoubleOrNull()?.toInt()
        else -> null
    }

    private fun readFloat(raw: Any?): Float? = when (raw) {
        is Number -> raw.toFloat()
        is String -> raw.toFloatOrNull()
        else -> null
    }
}
