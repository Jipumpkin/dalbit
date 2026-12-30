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
 * The loading panel as it widens over the screen: one solid block from one edge whose leading
 * boundary is feathered, so the cover reads as a single shape with a soft edge, not a block with
 * a band stuck to it.
 */
class SoftEdgeCover @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class Direction {
        FROM_LEFT,
        FROM_RIGHT,
        FROM_BOTTOM,
        FROM_TOP,
    }

    /** Which edge the solid cover grows from. */
    var direction = Direction.FROM_LEFT
        set(value) { field = value; invalidate() }

    /** Span of the solid part, in pixels from the starting edge along [direction]. */
    var solidWidth = 0f
        set(value) { field = value; invalidate() }

    /** Width of the feathered boundary past the solid part. 0 draws a sharp edge. */
    var feather = 0f
        set(value) { field = value; invalidate() }

    /** Grow from the right edge instead of the left (compatibility wrapper for [direction]). */
    var fromRight: Boolean
        get() = direction == Direction.FROM_RIGHT
        set(value) { direction = if (value) Direction.FROM_RIGHT else Direction.FROM_LEFT }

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
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val vertical = direction == Direction.FROM_BOTTOM || direction == Direction.FROM_TOP
        val span = if (vertical) h else w
        val solid = solidWidth.coerceAtLeast(0f)

        canvas.save()
        when (direction) {
            Direction.FROM_RIGHT -> canvas.scale(-1f, 1f, w / 2f, 0f)
            Direction.FROM_BOTTOM -> canvas.scale(1f, -1f, 0f, h / 2f)
            Direction.FROM_LEFT, Direction.FROM_TOP -> Unit
        }
        if (vertical) {
            if (solid > 0f) canvas.drawRect(0f, 0f, w, minOf(solid, span), solidPaint)
            if (feather >= 1f && solid < span) {
                edgeMatrix.setScale(feather, 1f)
                edgeMatrix.postRotate(90f)
                edgeMatrix.postTranslate(0f, solid)
                edgePaint.shader.setLocalMatrix(edgeMatrix)
                canvas.drawRect(0f, solid, w, minOf(solid + feather, span), edgePaint)
            }
        } else {
            if (solid > 0f) canvas.drawRect(0f, 0f, minOf(solid, span), h, solidPaint)
            if (feather >= 1f && solid < span) {
                edgeMatrix.setScale(feather, 1f)
                edgeMatrix.postTranslate(solid, 0f)
                edgePaint.shader.setLocalMatrix(edgeMatrix)
                canvas.drawRect(solid, 0f, minOf(solid + feather, span), h, edgePaint)
            }
        }
        canvas.restore()
    }
}
