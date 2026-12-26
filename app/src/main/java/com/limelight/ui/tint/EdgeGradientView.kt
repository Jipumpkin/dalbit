package com.limelight.ui.tint

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import com.limelight.ui.glass.GlassLook

/**
 * The black gradient that in-stream overlays sit on instead of a panel (liquid glass redesign):
 * from the bottom edge under the quick menu dock, from the right or left edge under the Control
 * Deck panel, the editor's panel and the inspector (from the bottom or top edge where those are sheets).
 * It draws only; touches pass through.
 */
class EdgeGradientView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    enum class Edge { BOTTOM, TOP, RIGHT, LEFT }

    var edge: Edge = Edge.RIGHT
        set(value) { field = value; shader = null; invalidate() }

    /** Under a page of the layout editor rather than the dock or the Control Deck panel. */
    var sheet = false
        set(value) { field = value; shader = null; invalidate() }

    /** Under glass, which has a ground of its own: only as much as makes the picture calmer there. */
    var faint = false
        set(value) { field = value; shader = null; invalidate() }

    private val paint = Paint()
    private var shader: Shader? = null

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        shader = null
    }

    private fun build(): Shader {
        val w = width.toFloat()
        val h = height.toFloat()
        // Stops from the edge inwards. The sides stay dark further in than the prototype's: its words start
        // where the gradient had already thinned out, and a bright game swallowed them.
        val (alphas, positions) = when {
            // The buttons being edited lie under it, bright and in the way of the words
            sheet -> floatArrayOf(0.94f, 0.88f, 0.4f, 0f) to floatArrayOf(0f, SOLID, 0.86f, 1f)
            faint -> floatArrayOf(0.30f, 0.20f, 0f) to floatArrayOf(0f, 0.45f, 1f)
            edge == Edge.BOTTOM -> floatArrayOf(0.78f, 0.5f, 0f) to floatArrayOf(0f, 0.45f, 1f)
            else -> floatArrayOf(0.86f, 0.74f, 0.35f, 0f) to floatArrayOf(0f, SOLID, 0.86f, 1f)
        }
        val colors = IntArray(alphas.size) { i ->
            ((GlassLook.shade(alphas[i]) * 255f).toInt() shl 24)
        }
        val (x0, y0, x1, y1) = when (edge) {
            Edge.BOTTOM -> listOf(0f, h, 0f, 0f)
            Edge.TOP -> listOf(0f, 0f, 0f, h)
            Edge.RIGHT -> listOf(w, 0f, 0f, 0f)
            Edge.LEFT -> listOf(0f, 0f, w, 0f)
        }
        return LinearGradient(x0, y0, x1, y1, colors, positions, Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0) return
        val s = shader ?: build().also { shader = it }
        paint.shader = s
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }

    companion object {
        /** The share of the gradient, from its edge, that words can be read on. */
        const val SOLID = 0.66f
    }
}
