package com.limelight.ui.tint

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.rectangle
import androidx.graphics.shapes.toPath
import com.limelight.ui.glass.GlassLook
import com.limelight.ui.glass.liquid.PressFeel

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
 * No blur: that takes a copy of the stream, which only the quick menu has ([DockGlass]).
 *
 * [radiusPx] < 0 makes a capsule (fully round ends, not squircle, as the kit's pills).
 */
class TintDrawable(
    /** As the kit has it. A surface with a rim is drawn as clear as [GlassLook] says. */
    fillColor: Int = DEFAULT_FILL,
    private val radiusPx: Float,
    private val rimColor: Int = 0x1FFFFFFF,
    private val sheenColor: Int = 0x29FFFFFF,
) : Drawable() {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GlassLook.line(Color(rimColor)).toArgb(); style = Paint.Style.STROKE }
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1; style = Paint.Style.STROKE }
    private val path = Path()
    private var density = 1f

    var fillColor: Int = fillColor
        set(value) { field = value; invalidateSelf() }

    fun setDensity(density: Float) {
        this.density = density
        rim.strokeWidth = GlassLook.lineWide(0.5f) * density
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
        fill.color = if (rimColor != 0) GlassLook.tint(fillColor) else fillColor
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
        fillColor = alpha shl 24 or (fillColor and 0xFFFFFF)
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
 * The ground of something to press inside a tint surface: [fill] at rest, [hover] over it under a mouse pointer, light around the
 * finger while it is pressed ([TintPress]), and a white ring while the keyboard or a gamepad is on it (a view that is focusable,
 * but not in touch mode, is only ever focused then). [card]: there is text on it, or it is as large as a row.
 */
class TintPressDrawable(
    fill: Int,
    private val hover: Int,
    private val radiusPx: Float,
    private val density: Float,
    private val card: Boolean = false,
) : Drawable() {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill }
    private val hoverPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = hover }
    private val glow by lazy(LazyThreadSafetyMode.NONE) { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1 } }
    private val finger by lazy(LazyThreadSafetyMode.NONE) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            // `smoothstep`, which the light of the other screens fades with
            shader = RadialGradient(0f, 0f, 1f, IntArray(FADE.size) { ((FADE[it] * 255).toInt() shl 24) or 0xFFFFFF },
                null, Shader.TileMode.CLAMP)
        }
    }
    private val place = Matrix()
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = -1
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
    }
    private val path = Path()
    private val ringPath = Path()
    private var down = false
    private var hovered = false
    private var focused = false
    private var x = Float.NaN
    private var y = 0f

    /** Told when a press begins and ends. */
    internal var onPress: ((Boolean) -> Unit)? = null

    /** How far it is pressed. */
    internal var level = 0f
        set(value) { if (field != value) { field = value; invalidateSelf() } }

    /** The one in use out of several: it gets a ring in the accent colour. */
    var chosen = false
        set(value) { field = value; invalidateSelf() }

    var fill: Int
        get() = fillPaint.color
        set(value) { fillPaint.color = value; invalidateSelf() }

    override fun isStateful() = true

    override fun onStateChange(state: IntArray): Boolean {
        var d = false
        var h = false
        var f = false
        for (s in state) when (s) {
            android.R.attr.state_pressed -> d = true
            android.R.attr.state_hovered -> h = true
            android.R.attr.state_focused -> f = true
        }
        if (d != down) {
            down = d
            onPress?.invoke(d)
        }
        if (h == hovered && f == focused) return false
        hovered = h
        focused = f
        invalidateSelf()
        return true
    }

    /** Where the finger is. */
    override fun setHotspot(x: Float, y: Float) {
        this.x = x
        this.y = y
        if (level > 0f) invalidateSelf()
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
        if (hovered) canvas.drawPath(path, hoverPaint)
        if (level > 0f) {
            glow.alpha = ((if (card) PressFeel.CardGlow else PressFeel.Glow) * level * 255).toInt().coerceIn(0, 255)
            canvas.drawPath(path, glow)
            val b = bounds
            val reach = minOf(b.width(), b.height()) * if (card) 4f else PressFeel.Reach
            place.setScale(reach, reach)
            // The confirm key says nothing of where
            place.postTranslate(if (x.isNaN()) b.exactCenterX() else x.coerceIn(b.left.toFloat(), b.right.toFloat()),
                if (x.isNaN()) b.exactCenterY() else y.coerceIn(b.top.toFloat(), b.bottom.toFloat()))
            finger.shader.setLocalMatrix(place)
            finger.alpha = ((if (card) PressFeel.CardFinger else PressFeel.Finger) * level * 255).toInt().coerceIn(0, 255)
            canvas.drawPath(path, finger)
        }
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

    private companion object {
        /** From the finger outwards. */
        val FADE = floatArrayOf(1f, 0.844f, 0.5f, 0.156f, 0f)
    }
}
