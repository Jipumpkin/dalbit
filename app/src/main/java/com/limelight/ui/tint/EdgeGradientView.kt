package com.limelight.ui.tint

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import androidx.annotation.RequiresApi
import com.limelight.ui.StreamBackdrop
import com.limelight.ui.glass.GlassLook
import com.limelight.ui.glass.GlassSupport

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
        set(value) { field = value; shader = null; maskShader = null; invalidate() }

    /** Under a page of the layout editor rather than the dock or the Control Deck panel. */
    var sheet = false
        set(value) { field = value; shader = null; invalidate() }

    /** Under glass, which has a ground of its own: only as much as makes the picture calmer there. */
    var faint = false
        set(value) { field = value; shader = null; invalidate() }

    private val paint = Paint()
    private val maskPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private var shader: Shader? = null
    private var maskShader: Shader? = null
    private var blurBackdrop: StreamBackdrop? = null
    private var blurActive = false
    private var blurRegistered = false

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Enables or disables feathered [StreamBackdrop] blur behind the dark gradient (Android 12+). */
    fun setBlurBackdrop(backdrop: StreamBackdrop?, active: Boolean) {
        if (Build.VERSION.SDK_INT < 31) return
        val target = backdrop?.takeIf { active && GlassSupport.blur }
        if (blurBackdrop === target && blurActive == (target != null)) return
        unregisterBlur()
        blurBackdrop = target
        blurActive = target != null
        shader = null
        syncBlurRegistration()
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncBlurRegistration()
    }

    override fun onDetachedFromWindow() {
        unregisterBlur()
        super.onDetachedFromWindow()
    }

    private fun syncBlurRegistration() {
        if (Build.VERSION.SDK_INT < 31 || !blurActive || !isAttachedToWindow || blurRegistered) return
        val b = blurBackdrop ?: return
        val haze = GlassLook.haze(DockGlass.BLUR)
        if (haze <= 0f) return
        b.add(this, haze.coerceAtLeast(1f), false, ::invalidate)
        blurRegistered = true
    }

    private fun unregisterBlur() {
        if (Build.VERSION.SDK_INT >= 31 && blurRegistered) {
            blurBackdrop?.remove(this)
            blurRegistered = false
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        shader = null
        maskShader = null
    }

    private fun edgePoints(): FloatArray {
        val w = width.toFloat()
        val h = height.toFloat()
        return when (edge) {
            Edge.BOTTOM -> floatArrayOf(0f, h, 0f, 0f)
            Edge.TOP -> floatArrayOf(0f, 0f, 0f, h)
            Edge.RIGHT -> floatArrayOf(w, 0f, 0f, 0f)
            Edge.LEFT -> floatArrayOf(0f, 0f, w, 0f)
        }
    }

    private fun build(): Shader {
        // Stops from the edge inwards. The sides stay dark further in than the prototype's: its words start
        // where the gradient had already thinned out, and a bright game swallowed them.
        val (alphas, positions) = when {
            // The buttons being edited lie under it, bright and in the way of the words
            sheet && blurActive -> floatArrayOf(0.86f, 0.78f, 0.36f, 0f) to floatArrayOf(0f, SOLID, 0.86f, 1f)
            sheet -> floatArrayOf(0.94f, 0.88f, 0.4f, 0f) to floatArrayOf(0f, SOLID, 0.86f, 1f)
            faint -> floatArrayOf(0.30f, 0.20f, 0f) to floatArrayOf(0f, 0.45f, 1f)
            edge == Edge.BOTTOM -> floatArrayOf(0.78f, 0.5f, 0f) to floatArrayOf(0f, 0.45f, 1f)
            else -> floatArrayOf(0.86f, 0.74f, 0.35f, 0f) to floatArrayOf(0f, SOLID, 0.86f, 1f)
        }
        val colors = IntArray(alphas.size) { i ->
            ((GlassLook.shade(alphas[i]) * 255f).toInt() shl 24)
        }
        val p = edgePoints()
        return LinearGradient(p[0], p[1], p[2], p[3], colors, positions, Shader.TileMode.CLAMP)
    }

    private fun buildMask(): Shader {
        val p = edgePoints()
        return LinearGradient(
            p[0], p[1], p[2], p[3],
            intArrayOf(0xFF000000.toInt(), 0xFF000000.toInt(), 0x99000000.toInt(), 0x00000000),
            floatArrayOf(0f, SOLID, 0.85f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    @RequiresApi(31)
    private fun drawBlurredStream(canvas: Canvas) {
        val b = blurBackdrop ?: return
        if (GlassLook.haze(DockGlass.BLUR) <= 0f) return
        val blurPaint = b.behind(this, canvas, 1f) ?: return
        if (blurPaint.alpha <= 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        val saved = canvas.saveLayer(0f, 0f, w, h, null)
        canvas.clipRect(b.film)
        canvas.drawRect(0f, 0f, w, h, blurPaint)
        maskPaint.shader = maskShader ?: buildMask().also { maskShader = it }
        canvas.drawRect(0f, 0f, w, h, maskPaint)
        canvas.restoreToCount(saved)
        if (b.shown < 1f) postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0) return
        if (Build.VERSION.SDK_INT >= 31 && blurActive) drawBlurredStream(canvas)
        val s = shader ?: build().also { shader = it }
        paint.shader = s
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }

    companion object {
        /** The share of the gradient, from its edge, that words can be read on. */
        const val SOLID = 0.66f
    }
}
