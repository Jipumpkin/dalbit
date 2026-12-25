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
 * The loading panel's ground: a see-through tint over the blurred box art, a light line down its
 * right edge and a soft shadow past it. The view is [shadowWidth] wider than the panel.
 */
class LoadingPanelGround @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    val shadowWidth = (48f * density).toInt()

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

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val panel = (w - shadowWidth).toFloat()
        shadow.shader = LinearGradient(panel, 0f, w.toFloat(), 0f,
            intArrayOf(0x40000000, 0x1A000000, 0), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        val panel = (width - shadowWidth).toFloat()
        canvas.drawRect(0f, 0f, panel, h, fill)
        if (solid < 1f) {
            canvas.drawRect(panel - density, 0f, panel, h, edge)
            canvas.drawRect(panel, 0f, width.toFloat(), h, shadow)
        }
    }

    companion object {
        /** `rgba(26,26,26,.52)` */
        private const val TINT = 0x851A1A1A.toInt()
    }
}
