package com.limelight.ui

import android.content.res.ColorStateList
import android.content.res.Resources
import android.content.res.TypedArray
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.util.TypedValue
import com.limelight.R
import com.limelight.ui.glass.SquirclePath
import com.limelight.ui.glass.squircle
import org.xmlpull.v1.XmlPullParser

/**
 * What a `<shape>` with `<corners>` is, but with continuous corners: `<drawable class="com.limelight.ui.SquircleDrawable">` with
 * `android:color`, `android:radius`, `app:strokeWidth`, `app:strokeColor` and the paddings, all in that one tag. The rim lies
 * inside the bounds and its middle has the radius, as with a `<shape>`.
 */
open class SquircleDrawable private constructor(private var look: Look) : Drawable() {
    /** For the inflater. */
    constructor() : this(Look())

    constructor(color: Int, radiusPx: Float) : this(Look().apply { this.color = color; radius = radiusPx })

    /** Drawables of the same resource share it until one of them is changed. */
    private class Look() : ConstantState() {
        var color = 0
        /** An attribute of the theme that is the colour; 0: none. */
        var colorOf = 0
        var radius = 0f
        var stroke = 0f
        var strokeColor = 0
        var strokeColorOf = 0
        var padding: Rect? = null

        constructor(o: Look) : this() {
            color = o.color
            colorOf = o.colorOf
            radius = o.radius
            stroke = o.stroke
            strokeColor = o.strokeColor
            strokeColorOf = o.strokeColorOf
            padding = o.padding
        }

        override fun newDrawable(): Drawable = SquircleDrawable(this)
        override fun getChangingConfigurations() = 0
        override fun canApplyTheme() = colorOf != 0 || strokeColorOf != 0
    }

    private var own = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = SquirclePath()
    private val around = SquirclePath()
    private var level = 255
    private var filter: ColorFilter? = null
    private var tint: ColorStateList? = null
    private var tintMode = PorterDuff.Mode.SRC_IN
    private var tinted: ColorFilter? = null

    var color: Int
        get() = look.color
        set(value) { change { color = value; colorOf = 0 } }

    fun setStroke(width: Float, color: Int) = change { stroke = width; strokeColor = color; strokeColorOf = 0 }

    private inline fun change(what: Look.() -> Unit) {
        mutate()
        look.what()
        invalidateSelf()
    }

    override fun inflate(r: Resources, parser: XmlPullParser, attrs: AttributeSet, theme: Resources.Theme?) {
        super.inflate(r, parser, attrs, theme)
        val a = theme?.obtainStyledAttributes(attrs, R.styleable.SquircleDrawable, 0, 0) ?: r.obtainAttributes(attrs, R.styleable.SquircleDrawable)
        look = Look().apply {
            colorOf = a.attribute(R.styleable.SquircleDrawable_android_color)
            if (colorOf == 0) color = a.getColor(R.styleable.SquircleDrawable_android_color, 0)
            strokeColorOf = a.attribute(R.styleable.SquircleDrawable_strokeColor)
            if (strokeColorOf == 0) strokeColor = a.getColor(R.styleable.SquircleDrawable_strokeColor, 0)
            radius = a.getDimensionPixelSize(R.styleable.SquircleDrawable_android_radius, 0).toFloat()
            stroke = a.getDimensionPixelSize(R.styleable.SquircleDrawable_strokeWidth, 0).toFloat()
            val p = Rect(a.getDimensionPixelOffset(R.styleable.SquircleDrawable_android_paddingLeft, 0),
                a.getDimensionPixelOffset(R.styleable.SquircleDrawable_android_paddingTop, 0),
                a.getDimensionPixelOffset(R.styleable.SquircleDrawable_android_paddingRight, 0),
                a.getDimensionPixelOffset(R.styleable.SquircleDrawable_android_paddingBottom, 0))
            if (p.left or p.top or p.right or p.bottom != 0) padding = p
        }
        a.recycle()
    }

    /** Which attribute of a theme it asks for, if that is not known yet: resources are read without a theme, which comes in [applyTheme]. */
    private fun TypedArray.attribute(index: Int): Int = peekValue(index)?.takeIf { it.type == TypedValue.TYPE_ATTRIBUTE }?.data ?: 0

    override fun canApplyTheme() = look.canApplyTheme()

    override fun applyTheme(t: Resources.Theme) {
        super.applyTheme(t)
        val value = TypedValue()
        fun of(attribute: Int, now: Int) = if (attribute != 0 && t.resolveAttribute(attribute, value, true)) value.data else now
        look.color = of(look.colorOf, look.color)
        look.strokeColor = of(look.strokeColorOf, look.strokeColor)
        invalidateSelf()
    }

    /** Whoever asks makes others of it, or keeps it to do so. */
    override fun getConstantState(): ConstantState {
        own = false
        return look
    }

    override fun mutate(): Drawable {
        if (!own) look = Look(look)
        own = true
        return this
    }

    override fun getPadding(padding: Rect): Boolean {
        padding.set(look.padding ?: return super.getPadding(padding))
        return true
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val i = look.stroke / 2f
        val path = path.of(b.left + i, b.top + i, b.right - i, b.bottom - i, look.radius)
        paint.colorFilter = filter ?: tinted
        part(canvas, path, look.color, Paint.Style.FILL)
        if (look.stroke > 0f) part(canvas, path, look.strokeColor, Paint.Style.STROKE)
    }

    private fun part(canvas: Canvas, path: android.graphics.Path, color: Int, style: Paint.Style) {
        paint.color = color
        paint.alpha = Color.alpha(color) * level / 255
        if (paint.alpha == 0) return
        paint.style = style
        paint.strokeWidth = look.stroke
        canvas.drawPath(path, paint)
    }

    override fun getOutline(outline: Outline) {
        val b = bounds
        // As dense as what casts the shadow is, if it is all of one kind
        val alike = look.stroke <= 0f || Color.alpha(look.strokeColor) == Color.alpha(look.color)
        outline.squircle(around, b, look.radius)
        outline.alpha = if (Color.alpha(look.color) == 255 && alike) level / 255f else 0f
    }

    override fun setAlpha(alpha: Int) {
        if (level == alpha) return
        level = alpha
        invalidateSelf()
    }

    override fun getAlpha() = level

    override fun setColorFilter(colorFilter: ColorFilter?) {
        filter = colorFilter
        invalidateSelf()
    }

    override fun getColorFilter() = filter

    override fun setTintList(tint: ColorStateList?) {
        this.tint = tint
        tinted()
    }

    override fun setTintMode(tintMode: PorterDuff.Mode?) {
        this.tintMode = tintMode ?: PorterDuff.Mode.SRC_IN
        tinted()
    }

    private fun tinted() {
        tinted = tint?.let { PorterDuffColorFilter(it.getColorForState(state, Color.TRANSPARENT), tintMode) }
        invalidateSelf()
    }

    override fun isStateful() = tint?.isStateful == true

    override fun onStateChange(state: IntArray): Boolean {
        if (tint?.isStateful != true) return false
        tinted()
        return true
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
