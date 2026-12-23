/*
 * Ported from DELOS-STREAM (DELOS-android, shell/StreamMenuSwipe.kt), GPL-3.0.
 * Modified for Dalbit in 2026-12: the swipe starts in the middle of the width only.
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.ui

import kotlin.math.abs

/** Where the swipe that opens the quick menu may start, in pixels (left and top inclusive). */
internal data class SwipeZone(val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * The swipe up that opens the quick menu. It starts in a band above the bottom edge, not at the edge
 * itself: the strip the system keeps there for its gesture bar stays out of it. The sides stay out too:
 * that is where thumbs move a stick, the camera or the trackpad's cursor.
 */
internal object StreamMenuSwipe {
    /** The band's share of the height and of the width, and how far up from the start the swipe has to go. */
    const val BAND = .18f
    const val WIDTH = .5f
    const val DISTANCE = .12f

    /** The least the strip at the edge measures: immersive apps often are told of no gesture inset. */
    const val MIN_DEAD_EDGE_DP = 24

    fun zone(width: Int, height: Int, gestureInset: Int, minDeadEdge: Int): SwipeZone {
        val h = height.toFloat()
        val bottom = (h - maxOf(gestureInset, minDeadEdge)).coerceAtLeast(0f)
        val side = width * (1f - WIDTH) / 2f
        return SwipeZone(side, (h * (1f - BAND)).coerceAtMost(bottom), width - side, bottom)
    }

    fun starts(zone: SwipeZone, x: Float, y: Float): Boolean =
        y >= zone.top && y < zone.bottom && x >= zone.left && x < zone.right

    /** Up by [DISTANCE] of the height from the start, and more up than sideways. */
    fun opens(startX: Float, startY: Float, x: Float, y: Float, height: Int): Boolean {
        val up = startY - y
        return up >= height * DISTANCE && up > abs(x - startX)
    }
}

/** Lets touches through until they turn out to be the swipe, and only then takes them. */
internal class StreamMenuSwipeGesture {
    enum class Decision { PASS, CAPTURE, CONSUME }

    private var candidate = false
    private var captured = false
    private var startX = 0f
    private var startY = 0f

    fun down(zone: SwipeZone, x: Float, y: Float) {
        candidate = StreamMenuSwipe.starts(zone, x, y)
        captured = false
        startX = x
        startY = y
    }

    /** The touch is not the swipe after all: something on the screen took it, or a second finger came. */
    fun dismiss(): Decision {
        candidate = false
        return if (captured) Decision.CONSUME else Decision.PASS
    }

    fun move(x: Float, y: Float, height: Int): Decision {
        if (captured) return Decision.CONSUME
        if (!candidate || !StreamMenuSwipe.opens(startX, startY, x, y, height)) return Decision.PASS
        captured = true
        return Decision.CAPTURE
    }

    fun end(): Decision {
        val decision = if (captured) Decision.CONSUME else Decision.PASS
        candidate = false
        captured = false
        return decision
    }
}
