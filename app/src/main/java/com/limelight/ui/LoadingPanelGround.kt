package com.limelight.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import com.limelight.ui.glass.GlassLook

/**
 * The loading panel's ground: a see-through tint over the blurred box art, a light line along its
 * inner edge and a soft shadow past it. In landscape the panel sits on the left and the view is
 * [shadowWidth] wider than the panel; in portrait ([fromBottom] = true) the panel sits on the
 * bottom and the view is [shadowWidth] taller than the panel.
 */
class LoadingPanelGround @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    val shadowWidth = (48f * density).toInt()

    /** True for the portrait bottom-attached panel (edge + shadow on top); false for left-attached. */
    var fromBottom = false
        set(value) {
            if (field == value) return
            field = value
            rebuildShadowShader(width, height)
            invalidate()
        }

    /** Not clearer than this: a bright cover is behind the words. */
    private val tint = if (GlassLook.clear < 0f) GlassLook.tint(TINT) else TINT
    private val fill = Paint().apply { color = tint }
    private val edge = Paint()
    private val shadow = Paint()

    /** 0: the tint. 1: solid [coverColor], with the line and the shadow gone. */
    var solid = 0f
        set(value) { field = value.coerceIn(0f, 1f); refresh() }

    var coverColor = Color.BLACK
        set(value) { field = value; refresh() }

    init {
        refresh()
    }

    private fun refresh() {
        fun mix(a: Int, b: Int) = (a + (b - a) * solid).toInt()
        fill.color = Color.argb(mix(Color.alpha(tint), 255), mix(Color.red(TINT), Color.red(coverColor)),
            mix(Color.green(TINT), Color.green(coverColor)), mix(Color.blue(TINT), Color.blue(coverColor)))
        edge.color = Color.argb(((1f - solid) * 0.16f * 255f).toInt(), 255, 255, 255)
        shadow.alpha = ((1f - solid) * 255f).toInt()
        invalidate()
    }

    private fun rebuildShadowShader(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        shadow.shader = if (fromBottom) {
            val shadowTop = shadowWidth.toFloat()
            LinearGradient(0f, shadowTop, 0f, 0f,
                intArrayOf(0x40000000, 0x1A000000, 0), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        } else {
            val panel = (w - shadowWidth).toFloat()
            LinearGradient(panel, 0f, w.toFloat(), 0f,
                intArrayOf(0x40000000, 0x1A000000, 0), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildShadowShader(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (fromBottom) {
            val shadowTop = shadowWidth.toFloat().coerceAtMost(h)
            canvas.drawRect(0f, shadowTop, w, h, fill)
            if (solid < 1f) {
                canvas.drawRect(0f, shadowTop, w, (shadowTop + density).coerceAtMost(h), edge)
                canvas.drawRect(0f, 0f, w, shadowTop, shadow)
            }
        } else {
            val panel = (w - shadowWidth).coerceAtLeast(0f)
            canvas.drawRect(0f, 0f, panel, h, fill)
            if (solid < 1f) {
                canvas.drawRect((panel - density).coerceAtLeast(0f), 0f, panel, h, edge)
                canvas.drawRect(panel, 0f, w, h, shadow)
            }
        }
    }

    companion object {
        /** `rgba(26,26,26,.52)` */
        private const val TINT = 0x851A1A1A.toInt()
    }
}
