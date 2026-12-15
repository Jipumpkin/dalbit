package com.limelight.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

/**
 * The loading panel as it widens over the screen: one solid block from the left edge whose right
 * boundary is feathered, so the cover reads as a single shape with a soft edge, not a block with
 * a band stuck to it.
 */
class SoftEdgeCover @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    /** Width of the solid part, in pixels from the left edge. */
    var solidWidth = 0f
        set(value) { field = value; invalidate() }

    /** Width of the feathered boundary past the solid part. 0 draws a sharp edge. */
    var feather = 0f
        set(value) { field = value; invalidate() }

    /** Grow from the right edge instead of the left. */
    var fromRight = false
        set(value) { field = value; invalidate() }

    var color = Color.BLACK
        set(value) { field = value; rebuildShader(); invalidate() }

    private val solidPaint = Paint()
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgeMatrix = Matrix()

    init {
        rebuildShader()
    }

    private fun rebuildShader() {
        solidPaint.color = color
        // A smooth fall-off over 0..1 (smoothstep), so the edge has no visible band lines
        val steps = 9
        val colors = IntArray(steps)
        val positions = FloatArray(steps)
        for (i in 0 until steps) {
            val x = i / (steps - 1f)
            val s = x * x * (3f - 2f * x)
            colors[i] = Color.argb(((1f - s) * Color.alpha(color)).toInt(),
                Color.red(color), Color.green(color), Color.blue(color))
            positions[i] = x
        }
        edgePaint.shader = LinearGradient(0f, 0f, 1f, 0f, colors, positions, Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        if (fromRight) canvas.scale(-1f, 1f, width / 2f, 0f)
        val h = height.toFloat()
        val solid = solidWidth.coerceAtLeast(0f)
        if (solid > 0f) canvas.drawRect(0f, 0f, minOf(solid, width.toFloat()), h, solidPaint)
        if (feather >= 1f && solid < width) {
            edgeMatrix.setScale(feather, 1f)
            edgeMatrix.postTranslate(solid, 0f)
            edgePaint.shader.setLocalMatrix(edgeMatrix)
            canvas.drawRect(solid, 0f, minOf(solid + feather, width.toFloat()), h, edgePaint)
        }
    }
}
