package com.limelight.ui.tint

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.rectangle
import androidx.graphics.shapes.toPath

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
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = sheenColor; style = Paint.Style.STROKE }
    private val path = Path()
    private var density = 1f

    var fillColor: Int
        get() = fill.color
        set(value) { fill.color = value; invalidateSelf() }

    fun setDensity(density: Float) {
        this.density = density
        rim.strokeWidth = 0.5f * density
        sheen.strokeWidth = 1f * density
        invalidateSelf()
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        buildPath(bounds)
    }

    private fun buildPath(b: Rect) {
        path.reset()
        if (b.isEmpty) return
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        if (radiusPx < 0f) {
            val r = minOf(w, h) / 2f
            path.addRoundRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), r, r, Path.Direction.CW)
            return
        }
        val r = minOf(radiusPx, w / 2f, h / 2f)
        // Smoothing 0.6 gives iOS-like continuous corners.
        val shape = RoundedPolygon.rectangle(
            width = w,
            height = h,
            rounding = CornerRounding(r, smoothing = 0.6f),
            centerX = b.exactCenterX(),
            centerY = b.exactCenterY(),
        )
        shape.toPath(path)
    }

    override fun draw(canvas: Canvas) {
        if (path.isEmpty) buildPath(bounds)
        canvas.drawPath(path, fill)
        canvas.drawPath(path, rim)
        // The sheen: the rim's top part only.
        val save = canvas.save()
        canvas.clipRect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.top + 6f * density)
        canvas.drawPath(path, sheen)
        canvas.restoreToCount(save)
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
