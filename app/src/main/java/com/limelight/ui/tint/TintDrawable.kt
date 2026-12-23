package com.limelight.ui.tint

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.rectangle
import androidx.graphics.shapes.toPath

/** An iOS-like rounded rectangle; [radius] < 0 makes a capsule (fully round ends, as the kit's pills). */
internal fun squircle(path: Path, left: Float, top: Float, right: Float, bottom: Float, radius: Float) {
    path.reset()
    val w = right - left
    val h = bottom - top
    if (w <= 0f || h <= 0f) return
    val r = if (radius < 0f) minOf(w, h) / 2f else minOf(radius, w / 2f, h / 2f)
    if (radius < 0f || r <= 0f) {
        path.addRoundRect(left, top, right, bottom, r, r, Path.Direction.CW)
        return
    }
    // Smoothing 0.6 gives iOS-like continuous corners.
    RoundedPolygon.rectangle(
        width = w,
        height = h,
        rounding = CornerRounding(r, smoothing = 0.6f),
        centerX = (left + right) / 2f,
        centerY = (top + bottom) / 2f,
    ).toPath(path)
}

/**
 * The in-stream tint surface of the liquid glass redesign (`.tint` in the prototype kit): a
 * translucent dark fill, a 0.5 px light rim and a 1 px sheen on the top edge, with squircle corners.
 * No blur: glass can't sample the stream's SurfaceView.
 *
 * [radiusPx] < 0 makes a capsule (fully round ends, not squircle, as the kit's pills).
 */
class TintDrawable(
    fillColor: Int = DEFAULT_FILL,
    private val radiusPx: Float,
    private val rimColor: Int = 0x1FFFFFFF,
    private val sheenColor: Int = 0x29FFFFFF,
) : Drawable() {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor; style = Paint.Style.FILL }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = rimColor; style = Paint.Style.STROKE }
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1; style = Paint.Style.STROKE }
    private val path = Path()
    private var density = 1f

    var fillColor: Int
        get() = fill.color
        set(value) { fill.color = value; invalidateSelf() }

    fun setDensity(density: Float) {
        this.density = density
        rim.strokeWidth = 0.5f * density
        sheen.strokeWidth = 1f * density
        path.reset()
        invalidateSelf()
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        buildPath(bounds)
    }

    private fun buildPath(b: Rect) {
        // Half a line in, so the rim is drawn whole
        val i = rim.strokeWidth / 2f
        squircle(path, b.left + i, b.top + i, b.right - i, b.bottom - i, if (radiusPx < 0f) radiusPx else maxOf(0f, radiusPx - i))
        // The sheen is the rim's top part, fading out where the corners turn down
        val fade = minOf(if (radiusPx < 0f) b.height() / 2f else radiusPx, 14f * density)
        sheen.shader = if (fade > 0f) LinearGradient(0f, b.top.toFloat(), 0f, b.top + fade,
            sheenColor, sheenColor and 0xFFFFFF, Shader.TileMode.CLAMP) else null
    }

    override fun draw(canvas: Canvas) {
        if (path.isEmpty) buildPath(bounds)
        canvas.drawPath(path, fill)
        if (rimColor != 0) canvas.drawPath(path, rim)
        if (sheenColor != 0) canvas.drawPath(path, sheen)
    }

    override fun getOutline(outline: Outline) {
        val b = bounds
        val r = if (radiusPx < 0f) minOf(b.width(), b.height()) / 2f else radiusPx
        outline.setRoundRect(b, r)
    }

    override fun setAlpha(alpha: Int) {
        fill.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fill.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        /** `rgba(30,30,30,.82)` */
        const val DEFAULT_FILL = 0xD11E1E1E.toInt()

        fun create(context: android.content.Context, radiusDp: Float, fillColor: Int = DEFAULT_FILL): TintDrawable {
            val d = context.resources.displayMetrics.density
            return TintDrawable(fillColor, if (radiusDp < 0f) -1f else radiusDp * d).apply { setDensity(d) }
        }

        /** `.card` in the kit: a faint light squircle inside a tint surface, with no rim or sheen. */
        fun card(context: android.content.Context, radiusDp: Float, fillColor: Int = 0x12FFFFFF): TintDrawable {
            val d = context.resources.displayMetrics.density
            return TintDrawable(fillColor, if (radiusDp < 0f) -1f else radiusDp * d, 0, 0).apply { setDensity(d) }
        }
    }
}

/**
 * The ground of something to press inside a tint surface: [fill] at rest, [pressed] added under a finger
 * or a mouse pointer, and a white ring while the keyboard or a gamepad is on it (a view that is
 * focusable, but not in touch mode, is only ever focused then).
 */
class TintPressDrawable(
    fill: Int,
    private val pressed: Int,
    private val radiusPx: Float,
    private val density: Float,
) : Drawable() {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill }
    private val pressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pressed }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = -1
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
    }
    private val path = Path()
    private val ringPath = Path()
    private var down = false
    private var focused = false

    /** The one in use out of several: it gets a ring in the accent colour. */
    var chosen = false
        set(value) { field = value; invalidateSelf() }

    var fill: Int
        get() = fillPaint.color
        set(value) { fillPaint.color = value; invalidateSelf() }

    override fun isStateful() = true

    override fun onStateChange(state: IntArray): Boolean {
        var d = false
        var f = false
        for (s in state) when (s) {
            android.R.attr.state_pressed, android.R.attr.state_hovered -> d = true
            android.R.attr.state_focused -> f = true
        }
        if (d == down && f == focused) return false
        down = d
        focused = f
        invalidateSelf()
        return true
    }

    override fun onBoundsChange(bounds: Rect) {
        val l = bounds.left.toFloat()
        val t = bounds.top.toFloat()
        val r = bounds.right.toFloat()
        val b = bounds.bottom.toFloat()
        squircle(path, l, t, r, b, radiusPx)
        val i = ring.strokeWidth / 2f
        squircle(ringPath, l + i, t + i, r - i, b - i, if (radiusPx < 0f) radiusPx else maxOf(0f, radiusPx - i))
    }

    override fun draw(canvas: Canvas) {
        if (fillPaint.alpha != 0) canvas.drawPath(path, fillPaint)
        if (down) canvas.drawPath(path, pressPaint)
        if (chosen || focused) {
            ring.color = if (focused) -1 else Tint.ACCENT
            canvas.drawPath(ringPath, ring)
        }
    }

    override fun getOutline(outline: Outline) {
        val b = bounds
        outline.setRoundRect(b, if (radiusPx < 0f) minOf(b.width(), b.height()) / 2f else radiusPx)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
