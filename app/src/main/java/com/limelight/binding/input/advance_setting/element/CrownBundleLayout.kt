package com.limelight.binding.input.advance_setting.element

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Pure Kotlin, platform-adaptive layout solver for the 13-element Gamepad quick bundle.
 * Keeps zero Android imports so every supported form factor can be unit-tested directly on the JVM.
 */
object CrownBundleLayout {

    const val REF_W = 3504f
    const val REF_H = 2190f

    const val KEY_DPAD = "DPAD"
    const val KEY_A = "g4096"
    const val KEY_B = "g8192"
    const val KEY_X = "g16384"
    const val KEY_Y = "g32768"
    const val KEY_LB = "g256"
    const val KEY_LT = "lt"
    const val KEY_RT = "rt"
    const val KEY_RB = "g512"
    const val KEY_BACK = "g32"
    const val KEY_START = "g16"
    const val KEY_LS = "LS"
    const val KEY_RS = "RS"

    private const val MIN_BTN_PX = 50
    private const val MIN_DPAD_PX = 150
    private const val MIN_STICK_PX = 100
    private const val MIN_TRACKPAD_PX = 50

    /** Mirrors [android.graphics.RectF] returned by `EditGridView.computeSafeInsets()`. */
    data class SafeInsets(
        val left: Float = 0f,
        val top: Float = 0f,
        val right: Float = 0f,
        val bottom: Float = 0f,
    )

    enum class PlatformProfile {
        LARGE_TABLET_LANDSCAPE,
        COMPACT_TABLET_LANDSCAPE,
        PHONE_LANDSCAPE,
        PORTRAIT_TABLET,
    }

    private data class RefItem(
        val key: String,
        val cx: Int,
        val cy: Int,
        val w: Int,
        val h: Int,
        val r: Int?,
    )

    /** Exact geometry exported from the user's 13" tablet Default.crown.json (3504x2190). */
    private val USER_REF_GAMEPAD = listOf(
        RefItem(KEY_DPAD, 350, 1250, 300, 300, null),
        RefItem(KEY_A, 3050, 1450, 200, 200, 100),
        RefItem(KEY_B, 3200, 1300, 200, 200, 100),
        RefItem(KEY_X, 2900, 1300, 200, 200, 100),
        RefItem(KEY_Y, 3050, 1150, 200, 200, 100),
        RefItem(KEY_LB, 350, 450, 250, 100, 47),
        RefItem(KEY_LT, 300, 300, 250, 150, 47),
        RefItem(KEY_RT, 3200, 300, 250, 150, 47),
        RefItem(KEY_RB, 3150, 450, 250, 100, 47),
        RefItem(KEY_BACK, 1507, 241, 143, 79, 39),
        RefItem(KEY_START, 1997, 241, 143, 79, 39),
        RefItem(KEY_LS, 450, 1750, 600, 600, 150),
        RefItem(KEY_RS, 3050, 1850, 604, 500, 34),
    )

    private val LEFT_GROUP = setOf(KEY_LT, KEY_LB, KEY_DPAD, KEY_LS)
    private val RIGHT_GROUP = setOf(KEY_RT, KEY_RB, KEY_A, KEY_B, KEY_X, KEY_Y, KEY_RS)
    private val ABXY_GROUP = setOf(KEY_A, KEY_B, KEY_X, KEY_Y)

    fun classifyPlatform(canvasW: Int, canvasH: Int, realDensity: Float): PlatformProfile {
        if (CrownLayoutSlot.isPortraitCanvas(canvasW, canvasH)) {
            return PlatformProfile.PORTRAIT_TABLET
        }
        val d = realDensity.coerceAtLeast(0.5f)
        val shortDp = minOf(canvasW, canvasH) / d
        val longDp = maxOf(canvasW, canvasH) / d
        return when {
            shortDp >= 760f && longDp >= 1100f -> PlatformProfile.LARGE_TABLET_LANDSCAPE
            shortDp >= 520f -> PlatformProfile.COMPACT_TABLET_LANDSCAPE
            else -> PlatformProfile.PHONE_LANDSCAPE
        }
    }

    /**
     * Exact safe bounds matching `EditGridView.computeSafeInsets()` capping and
     * `ElementController.isElementInSafeHazard()` float edge checks.
     */
    fun safeBounds(canvasW: Int, canvasH: Int, safeInsets: SafeInsets): CrownLayoutSlot.Zone {
        val leftInset = safeInsets.left.coerceIn(0f, canvasW * 0.25f)
        val topInset = safeInsets.top.coerceIn(0f, canvasH * 0.20f)
        val rightInset = safeInsets.right.coerceIn(0f, canvasW * 0.25f)
        val bottomInset = safeInsets.bottom.coerceIn(0f, canvasH * 0.15f)
        val safeLeft = ceil(leftInset.toDouble()).toInt().coerceIn(0, canvasW - 1)
        val safeTop = ceil(topInset.toDouble()).toInt().coerceIn(0, canvasH - 1)
        val safeRight = floor((canvasW - rightInset).toDouble()).toInt().coerceIn(safeLeft + 1, canvasW)
        val safeBottom = floor((canvasH - bottomInset).toDouble()).toInt().coerceIn(safeTop + 1, canvasH)
        return CrownLayoutSlot.Zone(safeLeft, safeTop, safeRight, safeBottom)
    }

    fun gamepadPlacements(
        canvasW: Int,
        canvasH: Int,
        realDensity: Float,
        safeInsets: SafeInsets = SafeInsets(),
    ): Map<String, CrownLayoutSlot.Placement> {
        if (canvasW < 50 || canvasH < 50) return emptyMap()
        val d = realDensity.coerceAtLeast(0.5f)
        val safe = safeBounds(canvasW, canvasH, safeInsets)

        return when (classifyPlatform(canvasW, canvasH, d)) {
            PlatformProfile.LARGE_TABLET_LANDSCAPE ->
                layoutLargeTabletLandscape(canvasW, canvasH, safe, d)
            PlatformProfile.COMPACT_TABLET_LANDSCAPE ->
                layoutCompactTabletInBounds(safe, d, maxSideWidthFraction = 0.30f)
            PlatformProfile.PHONE_LANDSCAPE ->
                layoutCompactHeightInBounds(safe, d, maxSideWidthFraction = 0.28f)
            PlatformProfile.PORTRAIT_TABLET -> {
                val zone = CrownLayoutSlot.portraitControlZone(
                    canvasW = canvasW,
                    canvasH = canvasH,
                    topInsetPx = safe.top,
                    bottomInsetPx = canvasH - safe.bottom,
                    density = d,
                    leftInsetPx = safe.left,
                    rightInsetPx = canvasW - safe.right,
                )
                if (zone.height / d >= 500f) {
                    layoutCompactTabletInBounds(zone, d, maxSideWidthFraction = 0.42f)
                } else {
                    layoutCompactHeightInBounds(zone, d, maxSideWidthFraction = 0.42f)
                }
            }
        }
    }

    private fun clampCenterX(cx: Int, elW: Int, left: Int, right: Int): Int {
        val minCx = ceil(left + elW / 2.0).toInt()
        val maxCx = floor(right - elW / 2.0).toInt()
        return if (minCx <= maxCx) cx.coerceIn(minCx, maxCx) else (left + right) / 2
    }

    private fun clampCenterY(cy: Int, elH: Int, top: Int, bottom: Int): Int {
        val minCy = ceil(top + elH / 2.0).toInt()
        val maxCy = floor(bottom - elH / 2.0).toInt()
        return if (minCy <= maxCy) cy.coerceIn(minCy, maxCy) else (top + bottom) / 2
    }

    private fun elemLeft(p: CrownLayoutSlot.Placement): Float = p.cx - p.w / 2f
    private fun elemTop(p: CrownLayoutSlot.Placement): Float = p.cy - p.h / 2f
    private fun elemRight(p: CrownLayoutSlot.Placement): Float = p.cx + p.w / 2f
    private fun elemBottom(p: CrownLayoutSlot.Placement): Float = p.cy + p.h / 2f

    private fun layoutLargeTabletLandscape(
        canvasW: Int,
        canvasH: Int,
        safe: CrownLayoutSlot.Zone,
        realDensity: Float,
    ): Map<String, CrownLayoutSlot.Placement> {
        val isExactRef = canvasW == REF_W.toInt() && canvasH == REF_H.toInt()
        val unit = minOf(canvasW / REF_W, canvasH / REF_H)
        val dp = { v: Float -> (v * realDensity).roundToInt() }

        val minBtn = if (isExactRef) MIN_BTN_PX else maxOf(ceil(CrownLayoutSlot.MIN_BUTTON_SIDE_DP * realDensity).toInt(), MIN_BTN_PX)
        val minDpad = if (isExactRef) MIN_DPAD_PX else maxOf(ceil(88f * realDensity).toInt(), MIN_DPAD_PX)
        val minStick = if (isExactRef) MIN_STICK_PX else maxOf(ceil(110f * realDensity).toInt(), MIN_STICK_PX)
        val minTrackpad = if (isExactRef) MIN_TRACKPAD_PX else maxOf(ceil(110f * realDensity).toInt(), MIN_TRACKPAD_PX)

        val map = LinkedHashMap<String, CrownLayoutSlot.Placement>(USER_REF_GAMEPAD.size)
        for (ref in USER_REF_GAMEPAD) {
            val rawW = if (isExactRef) ref.w else (ref.w * unit).roundToInt().coerceAtLeast(1)
            val rawH = if (isExactRef) ref.h else (ref.h * unit).roundToInt().coerceAtLeast(1)
            val (w, h) = when (ref.key) {
                KEY_DPAD -> maxOf(rawW, minDpad) to maxOf(rawH, minDpad)
                KEY_LS -> maxOf(rawW, minStick) to maxOf(rawH, minStick)
                KEY_RS -> maxOf(rawW, minTrackpad) to maxOf(rawH, minTrackpad)
                else -> maxOf(rawW, minBtn) to maxOf(rawH, minBtn)
            }
            val cx = if (isExactRef) ref.cx else (canvasW * (ref.cx / REF_W)).roundToInt()
            val cy = if (isExactRef) ref.cy else (canvasH * (ref.cy / REF_H)).roundToInt()
            val r = ref.r?.let { refR ->
                if (isExactRef) {
                    refR
                } else {
                    val scale = minOf(w.toFloat() / ref.w, h.toFloat() / ref.h)
                    (refR * scale).roundToInt().coerceIn(1, minOf(w, h) / 2)
                }
            }
            map[ref.key] = CrownLayoutSlot.Placement(cx, cy, w, h, r)
        }

        // Fast path: preserve exact user-crafted pixels on 3504x2190 when nothing crosses safeInsets.
        val allInside = map.values.all { p ->
            elemLeft(p) >= safe.left &&
                elemTop(p) >= safe.top &&
                elemRight(p) <= safe.right &&
                elemBottom(p) <= safe.bottom
        }
        if (allInside) return map

        val minGap = maxOf(4, dp(6f))

        // Shift left and right groups inward as cohesive units.
        val leftMin = LEFT_GROUP.minOf { elemLeft(map.getValue(it)) }
        val shiftLeftRight = maxOf(0, ceil((safe.left - leftMin).toDouble()).toInt())
        if (shiftLeftRight > 0) {
            for (k in LEFT_GROUP) {
                val p = map.getValue(k)
                map[k] = p.copy(cx = p.cx + shiftLeftRight)
            }
        }

        val rightMax = RIGHT_GROUP.maxOf { elemRight(map.getValue(it)) }
        val shiftRightLeft = maxOf(0, ceil((rightMax - safe.right).toDouble()).toInt())
        if (shiftRightLeft > 0) {
            for (k in RIGHT_GROUP) {
                val p = map.getValue(k)
                map[k] = p.copy(cx = p.cx - shiftRightLeft)
            }
        }

        // Shift top elements down if needed, keeping LT->LB and RT->RB vertical gaps.
        fun pushDown(key: String, minTop: Float) {
            val p = map.getValue(key)
            val delta = ceil((minTop - elemTop(p)).toDouble()).toInt()
            if (delta > 0) map[key] = p.copy(cy = p.cy + delta)
        }

        pushDown(KEY_BACK, safe.top.toFloat())
        pushDown(KEY_START, safe.top.toFloat())
        pushDown(KEY_LT, safe.top.toFloat())
        pushDown(KEY_RT, safe.top.toFloat())
        pushDown(KEY_LB, elemBottom(map.getValue(KEY_LT)) + minGap)
        pushDown(KEY_RB, elemBottom(map.getValue(KEY_RT)) + minGap)

        // Shift bottom elements up if needed, pushing DPAD and ABXY diamond up together.
        fun pushUp(key: String, maxBottom: Float) {
            val p = map.getValue(key)
            val delta = ceil((elemBottom(p) - maxBottom).toDouble()).toInt()
            if (delta > 0) map[key] = p.copy(cy = p.cy - delta)
        }

        pushUp(KEY_LS, safe.bottom.toFloat())
        pushUp(KEY_RS, safe.bottom.toFloat())

        val dpadMaxBottom = elemTop(map.getValue(KEY_LS)) - minGap
        pushUp(KEY_DPAD, dpadMaxBottom)

        val rsTop = elemTop(map.getValue(KEY_RS)) - minGap
        val abxyMaxBottom = ABXY_GROUP.maxOf { elemBottom(map.getValue(it)) }
        val abxyUp = maxOf(0, ceil((abxyMaxBottom - rsTop).toDouble()).toInt())
        if (abxyUp > 0) {
            for (k in ABXY_GROUP) {
                val p = map.getValue(k)
                map[k] = p.copy(cy = p.cy - abxyUp)
            }
        }

        // Guard against LB touching DPAD or RB touching Y after vertical compression.
        val lbBottom = elemBottom(map.getValue(KEY_LB)) + minGap
        val dpadTop = elemTop(map.getValue(KEY_DPAD))
        if (dpadTop < lbBottom) {
            val deficit = ceil((lbBottom - dpadTop).toDouble()).toInt()
            val dpad = map.getValue(KEY_DPAD)
            val ls = map.getValue(KEY_LS)
            val maxShrink = maxOf(0, ls.h - minStick)
            val shrink = minOf(deficit, maxShrink)
            if (shrink > 0) {
                val newLsH = ls.h - shrink
                val newLsR = ls.radius?.coerceIn(10, minOf(ls.w, newLsH) / 2)
                map[KEY_LS] = ls.copy(cy = ls.cy + shrink / 2, h = newLsH, radius = newLsR)
            }
            val pushDownDpad = minOf(deficit, maxOf(0, (elemTop(map.getValue(KEY_LS)) - minGap - elemBottom(dpad)).toInt()))
            if (pushDownDpad > 0) {
                map[KEY_DPAD] = dpad.copy(cy = dpad.cy + pushDownDpad)
            }
        }

        val rbBottom = elemBottom(map.getValue(KEY_RB)) + minGap
        val abxyTop = ABXY_GROUP.minOf { elemTop(map.getValue(it)) }
        if (abxyTop < rbBottom) {
            val deficit = ceil((rbBottom - abxyTop).toDouble()).toInt()
            val rs = map.getValue(KEY_RS)
            val maxShrink = maxOf(0, rs.h - minTrackpad)
            val shrink = minOf(deficit, maxShrink)
            if (shrink > 0) {
                val newRsH = rs.h - shrink
                val newRsR = rs.radius?.coerceIn(1, minOf(rs.w, newRsH) / 2)
                map[KEY_RS] = rs.copy(cy = rs.cy + shrink / 2, h = newRsH, radius = newRsR)
            }
            val abxyBottomNow = ABXY_GROUP.maxOf { elemBottom(map.getValue(it)) }
            val room = maxOf(0, (elemTop(map.getValue(KEY_RS)) - minGap - abxyBottomNow).toInt())
            val pushDownAbxy = minOf(deficit, room)
            if (pushDownAbxy > 0) {
                for (k in ABXY_GROUP) {
                    val p = map.getValue(k)
                    map[k] = p.copy(cy = p.cy + pushDownAbxy)
                }
            }
        }

        // Final strict clamp to safe bounds so odd sizes never miss by 0.5px.
        for ((k, p) in map) {
            val cx = clampCenterX(p.cx, p.w, safe.left, safe.right)
            val cy = clampCenterY(p.cy, p.h, safe.top, safe.bottom)
            map[k] = p.copy(cx = cx, cy = cy)
        }
        return map
    }

    /**
     * Compact-height landscape layout (smartphones 20:9 / 19.5:9 / 16:9, folded foldables,
     * and short portrait zones like foldable unfolded portrait).
     * Places LT/LB and RT/RB side-by-side on the top row so DPAD + LS and ABXY + RS have
     * generous ergonomic space below without shrinking buttons under 36dp.
     */
    internal fun layoutCompactHeightInBounds(
        bounds: CrownLayoutSlot.Zone,
        realDensity: Float,
        maxSideWidthFraction: Float,
    ): Map<String, CrownLayoutSlot.Placement> {
        val d = realDensity.coerceAtLeast(0.5f)
        fun dp(v: Float): Int = (v * d).roundToInt()

        val minBtn = maxOf(ceil(CrownLayoutSlot.MIN_BUTTON_SIDE_DP * d).toInt(), MIN_BTN_PX)
        val minDpad = maxOf(ceil(88f * d).toInt(), MIN_DPAD_PX)
        val minStick = maxOf(ceil(110f * d).toInt(), MIN_STICK_PX)
        val minTrackpad = maxOf(ceil(110f * d).toInt(), MIN_TRACKPAD_PX)

        val padX = dp(8f).coerceAtMost((bounds.width * 0.02f).roundToInt())
        val padY = dp(6f).coerceAtMost((bounds.height * 0.02f).roundToInt())
        val innerLeft = bounds.left + padX
        val innerTop = bounds.top + padY
        val innerRight = (bounds.right - padX).coerceAtLeast(innerLeft + 1)
        val innerBottom = (bounds.bottom - padY).coerceAtLeast(innerTop + 1)
        val w = innerRight - innerLeft
        val h = innerBottom - innerTop

        // --- Top row: LT + LB | BACK + START | RB + RT ---
        val shoulderH = (h * 0.112f).roundToInt().coerceIn(minBtn, maxOf(minBtn, dp(44f)))
        var ltW = (w * 0.088f).roundToInt().coerceIn(maxOf(minBtn, dp(56f)), maxOf(minBtn, dp(76f)))
        var lbW = (w * 0.084f).roundToInt().coerceIn(maxOf(minBtn, dp(54f)), maxOf(minBtn, dp(72f)))
        var shoulderGap = dp(8f).coerceAtLeast(4)
        val pillH = minOf((h * 0.10f).roundToInt(), dp(38f)).coerceAtLeast(minBtn)
        var pillW = (w * 0.072f).roundToInt().coerceIn(maxOf(minBtn, dp(50f)), maxOf(minBtn, dp(64f)))
        var pillGap = (w * 0.06f).roundToInt().coerceIn(dp(16f), dp(48f))
        val sideToCenterGap = dp(12f).coerceAtLeast(4)

        val requiredTopW = 2 * (ltW + shoulderGap + lbW) + (2 * pillW + pillGap) + 2 * sideToCenterGap
        if (requiredTopW > w) {
            val minTopItems = 2 * (minBtn + 4 + minBtn) + 2 * minBtn + 4 + 2 * 4
            val avail = (w - 2 * 4).coerceAtLeast(minTopItems)
            val flexScale = ((avail - 2 * (4 + minBtn * 2) - (2 * minBtn + 4)).coerceAtLeast(0)).toFloat() /
                ((requiredTopW - 2 * 4 - 2 * (4 + minBtn * 2) - (2 * minBtn + 4)).coerceAtLeast(1))
            ltW = (minBtn + ((ltW - minBtn) * flexScale).roundToInt()).coerceAtLeast(minBtn)
            lbW = (minBtn + ((lbW - minBtn) * flexScale).roundToInt()).coerceAtLeast(minBtn)
            pillW = (minBtn + ((pillW - minBtn) * flexScale).roundToInt()).coerceAtLeast(minBtn)
            shoulderGap = (4 + ((shoulderGap - 4) * flexScale).roundToInt()).coerceAtLeast(4)
            pillGap = (4 + ((pillGap - 4) * flexScale).roundToInt()).coerceAtLeast(4)
        }

        val topRowH = maxOf(shoulderH, pillH)
        val shoulderCy = clampCenterY(innerTop + topRowH / 2, shoulderH, innerTop, innerBottom)
        val pillCy = clampCenterY(innerTop + topRowH / 2, pillH, innerTop, innerBottom)
        val centerX = (innerLeft + innerRight) / 2

        val ltCx = clampCenterX(innerLeft + ltW / 2, ltW, innerLeft, innerRight)
        val lbCx = clampCenterX(ltCx + (ltW - ltW / 2) + shoulderGap + lbW / 2, lbW, innerLeft, innerRight)
        val rtCx = clampCenterX(innerRight - (rtRightHalf(ltW)), ltW, innerLeft, innerRight)
        val rbCx = clampCenterX(rtCx - ltW / 2 - shoulderGap - (lbW - lbW / 2), lbW, innerLeft, innerRight)

        val backCx = clampCenterX(centerX - pillGap / 2 - (pillW - pillW / 2), pillW, innerLeft, innerRight)
        val startCx = clampCenterX(centerX + (pillGap - pillGap / 2) + pillW / 2, pillW, innerLeft, innerRight)

        // --- Lower body: Left (DPAD above LS), Right (ABXY diamond above RS) ---
        val rowGap = dp(10f).coerceAtLeast(4)
        val innerGap = dp(10f).coerceAtLeast(4)
        val bodyTop = maxOf(shoulderCy + shoulderH / 2, pillCy + pillH / 2) + rowGap
        val bodyH = (innerBottom - bodyTop).coerceAtLeast(1)

        // Left column (DPAD above LS)
        val dpadMaxByHeight = (bodyH - innerGap - minStick).coerceAtLeast(minDpad)
        val dpadSize = (bodyH * 0.34f).roundToInt()
            .coerceIn(minDpad, maxOf(minDpad, minOf(dp(116f), dpadMaxByHeight)))
        val lsHMax = maxOf(minStick, minOf(dp(200f), bodyH - dpadSize - innerGap))
        val lsH = (bodyH - dpadSize - innerGap).coerceIn(minStick, lsHMax)
        var lsW = minOf((w * maxSideWidthFraction).roundToInt(), maxOf(lsH, dp(180f)))
            .coerceIn(minStick, maxOf(minStick, dp(210f)))

        // Right column (ABXY diamond above RS trackpad)
        var abxySize = (bodyH * 0.16f).roundToInt()
            .coerceIn(maxOf(minBtn, dp(42f)), maxOf(minBtn, dp(54f)))
        var abxyOffset = (abxySize * 0.78f).roundToInt()
        var abxySpan = abxySize + abxyOffset * 2
        if (abxySpan + innerGap + minTrackpad > bodyH) {
            val maxSpan = (bodyH - innerGap - minTrackpad).coerceAtLeast(minBtn)
            val reduced = (maxSpan / (1f + 2f * 0.78f)).toInt().coerceAtLeast(minBtn)
            abxySize = reduced
            abxyOffset = maxOf((abxySize * 0.72f).roundToInt(), (abxySize * 0.71f).roundToInt() + 1)
            abxySpan = abxySize + abxyOffset * 2
            if (abxySpan + innerGap + minTrackpad > bodyH) {
                abxyOffset = ((maxSpan - abxySize) / 2).coerceAtLeast(ceil(abxySize * 0.7072).toInt())
                abxySpan = abxySize + abxyOffset * 2
            }
        }
        val rsHMax = maxOf(minTrackpad, minOf(dp(185f), bodyH - abxySpan - innerGap))
        val rsH = (bodyH - abxySpan - innerGap).coerceIn(minTrackpad, rsHMax)
        var rsW = minOf((w * maxSideWidthFraction).roundToInt(), (rsH * 604f / 500f).roundToInt())
            .coerceIn(minTrackpad, maxOf(minTrackpad, dp(224f)))

        // Guarantee horizontal gap between LS and RS (and between DPAD / ABXY clusters).
        val minCenterGap = dp(16f).coerceAtLeast(6)
        val maxCombinedW = (w - minCenterGap).coerceAtLeast(minStick + minTrackpad)
        if (lsW + rsW > maxCombinedW) {
            val excess = lsW + rsW - maxCombinedW
            val lsRoom = (lsW - minStick).coerceAtLeast(0)
            val rsRoom = (rsW - minTrackpad).coerceAtLeast(0)
            val totalRoom = (lsRoom + rsRoom).coerceAtLeast(1)
            val cutLs = minOf(lsRoom, (excess.toLong() * lsRoom / totalRoom).toInt())
            val cutRs = minOf(rsRoom, excess - cutLs)
            lsW -= cutLs
            rsW -= cutRs
        }

        val lsCx = clampCenterX(innerLeft + lsW / 2, lsW, innerLeft, innerRight)
        val lsCy = clampCenterY(innerBottom - (lsH - lsH / 2), lsH, bodyTop, innerBottom)
        val dpadRawCy = (lsCy - lsH / 2) - innerGap - (dpadSize - dpadSize / 2)
        val dpadCy = clampCenterY(
            dpadRawCy,
            dpadSize,
            bodyTop,
            (lsCy - lsH / 2 - innerGap).coerceAtLeast(bodyTop + dpadSize)
        )
        val dpadCx = clampCenterX(innerLeft + dpadSize / 2, dpadSize, innerLeft, innerRight)

        val rsCx = clampCenterX(innerRight - (rsW - rsW / 2), rsW, innerLeft, innerRight)
        val rsCy = clampCenterY(innerBottom - (rsH - rsH / 2), rsH, bodyTop, innerBottom)
        val abxyCx = clampCenterX(
            minOf(innerRight - (abxySpan - abxySpan / 2), rsCx),
            abxySpan,
            innerLeft,
            innerRight
        )
        val abxyBottomTarget = (rsCy - rsH / 2) - innerGap
        val abxyCy = clampCenterY(
            abxyBottomTarget - (abxySpan - abxySpan / 2),
            abxySpan,
            bodyTop,
            abxyBottomTarget.coerceAtLeast(bodyTop + abxySpan)
        )

        val ltR = (minOf(ltW, shoulderH) * 47f / 150f).roundToInt().coerceIn(1, minOf(ltW, shoulderH) / 2)
        val lbR = (minOf(lbW, shoulderH) * 47f / 100f).roundToInt().coerceIn(1, minOf(lbW, shoulderH) / 2)
        val pillR = pillH / 2
        val faceR = abxySize / 2
        val lsR = (minOf(lsW, lsH) * 150f / 600f).roundToInt().coerceIn(10, minOf(lsW, lsH) / 2)
        val rsR = (minOf(rsW, rsH) * 34f / 500f).roundToInt().coerceIn(8, minOf(rsW, rsH) / 2)

        return linkedMapOf(
            KEY_DPAD to CrownLayoutSlot.Placement(dpadCx, dpadCy, dpadSize, dpadSize, null),
            KEY_A to CrownLayoutSlot.Placement(abxyCx, abxyCy + abxyOffset, abxySize, abxySize, faceR),
            KEY_B to CrownLayoutSlot.Placement(abxyCx + abxyOffset, abxyCy, abxySize, abxySize, faceR),
            KEY_X to CrownLayoutSlot.Placement(abxyCx - abxyOffset, abxyCy, abxySize, abxySize, faceR),
            KEY_Y to CrownLayoutSlot.Placement(abxyCx, abxyCy - abxyOffset, abxySize, abxySize, faceR),
            KEY_LB to CrownLayoutSlot.Placement(lbCx, shoulderCy, lbW, shoulderH, lbR),
            KEY_LT to CrownLayoutSlot.Placement(ltCx, shoulderCy, ltW, shoulderH, ltR),
            KEY_RT to CrownLayoutSlot.Placement(rtCx, shoulderCy, ltW, shoulderH, ltR),
            KEY_RB to CrownLayoutSlot.Placement(rbCx, shoulderCy, lbW, shoulderH, lbR),
            KEY_BACK to CrownLayoutSlot.Placement(backCx, pillCy, pillW, pillH, pillR),
            KEY_START to CrownLayoutSlot.Placement(startCx, pillCy, pillW, pillH, pillR),
            KEY_LS to CrownLayoutSlot.Placement(lsCx, lsCy, lsW, lsH, lsR),
            KEY_RS to CrownLayoutSlot.Placement(rsCx, rsCy, rsW, rsH, rsR),
        )
    }

    /**
     * 4-row vertical stack faithful to the user's 13" layout (LT > LB > DPAD > LS,
     * RT > RB > ABXY > RS, BACK/START top-center) for 8" tablets, unfolded foldables,
     * and tall tablet portrait control zones.
     */
    internal fun layoutCompactTabletInBounds(
        bounds: CrownLayoutSlot.Zone,
        realDensity: Float,
        maxSideWidthFraction: Float,
    ): Map<String, CrownLayoutSlot.Placement> {
        val d = realDensity.coerceAtLeast(0.5f)
        fun dp(v: Float): Int = (v * d).roundToInt()

        val minBtn = maxOf(ceil(CrownLayoutSlot.MIN_BUTTON_SIDE_DP * d).toInt(), MIN_BTN_PX)
        val minDpad = maxOf(ceil(88f * d).toInt(), MIN_DPAD_PX)
        val minStick = maxOf(ceil(110f * d).toInt(), MIN_STICK_PX)
        val minTrackpad = maxOf(ceil(110f * d).toInt(), MIN_TRACKPAD_PX)

        val padX = dp(10f).coerceAtMost((bounds.width * 0.02f).roundToInt())
        val padY = dp(8f).coerceAtMost((bounds.height * 0.018f).roundToInt())
        val innerLeft = bounds.left + padX
        val innerTop = bounds.top + padY
        val innerRight = (bounds.right - padX).coerceAtLeast(innerLeft + 1)
        val innerBottom = (bounds.bottom - padY).coerceAtLeast(innerTop + 1)
        val w = innerRight - innerLeft
        val h = innerBottom - innerTop

        // --- Shoulders (LT over LB, RT over RB) + BACK/START ---
        val ltH = (h * 0.088f).roundToInt().coerceIn(maxOf(minBtn, dp(46f)), maxOf(minBtn, dp(56f)))
        val lbH = (h * 0.068f).roundToInt().coerceIn(minBtn, maxOf(minBtn, dp(42f)))
        var shoulderW = (w * 0.105f).roundToInt().coerceIn(maxOf(minBtn, dp(76f)), maxOf(minBtn, dp(102f)))
        val shoulderStackGap = dp(6f).coerceAtLeast(4)
        val staggerX = dp(12f).coerceAtMost((w * 0.02f).roundToInt())

        val pillH = (h * 0.064f).roundToInt().coerceIn(minBtn, maxOf(minBtn, dp(40f)))
        var pillW = (pillH * 143f / 79f).roundToInt().coerceIn(maxOf(minBtn, dp(56f)), maxOf(minBtn, dp(72f)))
        var pillGap = (w * 0.08f).roundToInt().coerceIn(dp(16f), dp(80f))
        val sideToCenterGap = dp(12f).coerceAtLeast(4)

        val requiredTopW = 2 * shoulderW + (2 * pillW + pillGap) + 2 * sideToCenterGap
        if (requiredTopW > w) {
            val flexScale = (w - 2 * shoulderW - 2 * minBtn - 4 - 2 * 4).coerceAtLeast(0).toFloat() /
                (requiredTopW - 2 * shoulderW - 2 * minBtn - 4 - 2 * 4).coerceAtLeast(1)
            pillW = (minBtn + ((pillW - minBtn) * flexScale).roundToInt()).coerceAtLeast(minBtn)
            pillGap = (4 + ((pillGap - 4) * flexScale).roundToInt()).coerceAtLeast(4)
            if (2 * shoulderW + (2 * pillW + pillGap) + 8 > w) {
                shoulderW = ((w - (2 * pillW + pillGap) - 8) / 2).coerceAtLeast(minBtn)
            }
        }

        val ltCx = clampCenterX(innerLeft + shoulderW / 2, shoulderW, innerLeft, innerRight)
        val lbCx = clampCenterX(ltCx + staggerX, shoulderW, innerLeft, innerRight)
        val rtCx = clampCenterX(innerRight - rtRightHalf(shoulderW), shoulderW, innerLeft, innerRight)
        val rbCx = clampCenterX(rtCx - staggerX, shoulderW, innerLeft, innerRight)

        val ltCy = clampCenterY(innerTop + ltH / 2, ltH, innerTop, innerBottom)
        val lbCy = clampCenterY(ltCy + (ltH - ltH / 2) + shoulderStackGap + lbH / 2, lbH, innerTop, innerBottom)
        val pillCy = clampCenterY(innerTop + pillH / 2, pillH, innerTop, innerBottom)
        val centerX = (innerLeft + innerRight) / 2
        val backCx = clampCenterX(centerX - pillGap / 2 - (pillW - pillW / 2), pillW, innerLeft, innerRight)
        val startCx = clampCenterX(centerX + (pillGap - pillGap / 2) + pillW / 2, pillW, innerLeft, innerRight)

        // --- Lower body below LB / RB ---
        val bodyGap = dp(10f).coerceAtLeast(4)
        val innerGap = dp(10f).coerceAtLeast(4)
        val bodyTop = lbCy + (lbH - lbH / 2) + bodyGap
        val bodyH = (innerBottom - bodyTop).coerceAtLeast(1)

        // Left column: DPAD above LS
        val dpadMaxByHeight = (bodyH - innerGap - minStick).coerceAtLeast(minDpad)
        val dpadSize = (bodyH * 0.27f).roundToInt()
            .coerceIn(minDpad, maxOf(minDpad, minOf(dp(124f), maxOf(minDpad, dpadMaxByHeight))))
        val lsHMax = maxOf(minStick, minOf(dp(224f), bodyH - dpadSize - innerGap))
        val lsH = (bodyH - dpadSize - innerGap).coerceIn(minStick, lsHMax)
        var lsW = minOf((w * maxSideWidthFraction).roundToInt(), lsH)
            .coerceIn(minStick, maxOf(minStick, dp(224f)))

        // Right column: ABXY diamond above RS trackpad
        var abxySize = (bodyH * 0.145f).roundToInt()
            .coerceIn(maxOf(minBtn, dp(56f)), maxOf(minBtn, dp(72f)))
        var abxyOffset = (abxySize * 0.75f).roundToInt()
        var abxySpan = abxySize + abxyOffset * 2
        if (abxySpan + innerGap + minTrackpad > bodyH) {
            val maxSpan = (bodyH - innerGap - minTrackpad).coerceAtLeast(minBtn)
            abxySize = (maxSpan / (1f + 2f * 0.75f)).toInt().coerceAtLeast(minBtn)
            abxyOffset = maxOf((abxySize * 0.75f).roundToInt(), ceil(abxySize * 0.7072).toInt())
            abxySpan = abxySize + abxyOffset * 2
            if (abxySpan + innerGap + minTrackpad > bodyH) {
                abxyOffset = ((maxSpan - abxySize) / 2).coerceAtLeast(ceil(abxySize * 0.7072).toInt())
                abxySpan = abxySize + abxyOffset * 2
            }
        }
        val rsHMax = maxOf(minTrackpad, minOf(dp(196f), bodyH - abxySpan - innerGap))
        val rsH = (bodyH - abxySpan - innerGap).coerceIn(minTrackpad, rsHMax)
        var rsW = minOf((w * maxSideWidthFraction).roundToInt(), (rsH * 604f / 500f).roundToInt())
            .coerceIn(minTrackpad, maxOf(minTrackpad, dp(236f)))

        // Ensure comfortable center gap between LS and RS.
        val minCenterGap = dp(20f).coerceAtLeast(8)
        val maxCombinedW = (w - minCenterGap).coerceAtLeast(minStick + minTrackpad)
        if (lsW + rsW > maxCombinedW) {
            val excess = lsW + rsW - maxCombinedW
            val lsRoom = (lsW - minStick).coerceAtLeast(0)
            val rsRoom = (rsW - minTrackpad).coerceAtLeast(0)
            val totalRoom = (lsRoom + rsRoom).coerceAtLeast(1)
            val cutLs = minOf(lsRoom, (excess.toLong() * lsRoom / totalRoom).toInt())
            val cutRs = minOf(rsRoom, excess - cutLs)
            lsW -= cutLs
            rsW -= cutRs
        }

        val lsCx = clampCenterX(innerLeft + lsW / 2, lsW, innerLeft, innerRight)
        val lsCy = clampCenterY(innerBottom - (lsH - lsH / 2), lsH, bodyTop, innerBottom)
        val dpadTopLimit = (lsCy - lsH / 2 - innerGap).coerceAtLeast(bodyTop + dpadSize)
        val dpadCy = clampCenterY(dpadTopLimit - (dpadSize - dpadSize / 2), dpadSize, bodyTop, dpadTopLimit)
        val dpadCx = clampCenterX(innerLeft + (lsW / 2).coerceAtLeast(dpadSize / 2), dpadSize, innerLeft, innerRight)

        val rsCx = clampCenterX(innerRight - (rsW - rsW / 2), rsW, innerLeft, innerRight)
        val rsCy = clampCenterY(innerBottom - (rsH - rsH / 2), rsH, bodyTop, innerBottom)
        val abxyCx = clampCenterX(
            minOf(innerRight - (abxySpan - abxySpan / 2), rsCx),
            abxySpan,
            innerLeft,
            innerRight
        )
        val abxyBottomTarget = (rsCy - rsH / 2) - innerGap
        val abxyCy = clampCenterY(
            abxyBottomTarget - (abxySpan - abxySpan / 2),
            abxySpan,
            bodyTop,
            abxyBottomTarget.coerceAtLeast(bodyTop + abxySpan)
        )

        val ltR = (minOf(shoulderW, ltH) * 47f / 150f).roundToInt().coerceIn(1, minOf(shoulderW, ltH) / 2)
        val lbR = (minOf(shoulderW, lbH) * 47f / 100f).roundToInt().coerceIn(1, minOf(shoulderW, lbH) / 2)
        val pillR = pillH / 2
        val faceR = abxySize / 2
        val lsR = (minOf(lsW, lsH) * 150f / 600f).roundToInt().coerceIn(10, minOf(lsW, lsH) / 2)
        val rsR = (minOf(rsW, rsH) * 34f / 500f).roundToInt().coerceIn(8, minOf(rsW, rsH) / 2)

        return linkedMapOf(
            KEY_DPAD to CrownLayoutSlot.Placement(dpadCx, dpadCy, dpadSize, dpadSize, null),
            KEY_A to CrownLayoutSlot.Placement(abxyCx, abxyCy + abxyOffset, abxySize, abxySize, faceR),
            KEY_B to CrownLayoutSlot.Placement(abxyCx + abxyOffset, abxyCy, abxySize, abxySize, faceR),
            KEY_X to CrownLayoutSlot.Placement(abxyCx - abxyOffset, abxyCy, abxySize, abxySize, faceR),
            KEY_Y to CrownLayoutSlot.Placement(abxyCx, abxyCy - abxyOffset, abxySize, abxySize, faceR),
            KEY_LB to CrownLayoutSlot.Placement(lbCx, lbCy, shoulderW, lbH, lbR),
            KEY_LT to CrownLayoutSlot.Placement(ltCx, ltCy, shoulderW, ltH, ltR),
            KEY_RT to CrownLayoutSlot.Placement(rtCx, ltCy, shoulderW, ltH, ltR),
            KEY_RB to CrownLayoutSlot.Placement(rbCx, lbCy, shoulderW, lbH, lbR),
            KEY_BACK to CrownLayoutSlot.Placement(backCx, pillCy, pillW, pillH, pillR),
            KEY_START to CrownLayoutSlot.Placement(startCx, pillCy, pillW, pillH, pillR),
            KEY_LS to CrownLayoutSlot.Placement(lsCx, lsCy, lsW, lsH, lsR),
            KEY_RS to CrownLayoutSlot.Placement(rsCx, rsCy, rsW, rsH, rsR),
        )
    }

    private fun rtRightHalf(elW: Int): Int = elW - elW / 2
}
