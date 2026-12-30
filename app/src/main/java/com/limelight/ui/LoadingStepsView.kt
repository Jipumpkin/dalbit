package com.limelight.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import com.limelight.R
import com.limelight.ui.glass.SquirclePath
import kotlin.math.roundToInt

/**
 * 4-stage connection progress dots shown alongside the pixel-D mark on the loading panel
 * (proposal A in ui-prototype/x1/loading.html).
 *
 * Dots use continuous squircle capsules (`radius = -1f` on [SquirclePath]) so completed/pending
 * dots are circles (8dp) and the active dot is a pill (24dp × 8dp).
 */
class LoadingStepsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val dotSizePx = DOT_DP * density
    private val activeWidthPx = ACTIVE_DP * density
    private val gapPx = GAP_DP * density

    private val doneColor = ContextCompat.getColor(context, R.color.loading_ink)
    private val currColor = Color.WHITE
    private val todoColor = TODO_COLOR

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paths = Array(STEP_COUNT) { SquirclePath() }
    private val curWidths = FloatArray(STEP_COUNT) { if (it == 0) activeWidthPx else dotSizePx }
    private val curColors = IntArray(STEP_COUNT) { if (it == 0) currColor else todoColor }
    private val fromWidths = FloatArray(STEP_COUNT)
    private val fromColors = IntArray(STEP_COUNT)
    private val toWidths = FloatArray(STEP_COUNT)
    private val toColors = IntArray(STEP_COUNT)

    private var animator: ValueAnimator? = null
    private val ease = DecelerateInterpolator()

    /** Current step index (0..[STEP_COUNT]). At [STEP_COUNT], all dots are marked done. */
    var currentStep = 0
        private set

    fun reset() {
        animator?.cancel()
        animator = null
        currentStep = 0
        applyTargets(0)
        for (i in 0 until STEP_COUNT) {
            curWidths[i] = toWidths[i]
            curColors[i] = toColors[i]
        }
        invalidate()
    }

    /** Advances the indicator to [step] (0..[STEP_COUNT]); never moves backwards. */
    fun setStep(step: Int, animate: Boolean = true) {
        val target = step.coerceIn(0, STEP_COUNT)
        if (target <= currentStep) return
        currentStep = target
        for (i in 0 until STEP_COUNT) {
            fromWidths[i] = curWidths[i]
            fromColors[i] = curColors[i]
        }
        applyTargets(target)
        animator?.cancel()
        animator = null
        if (!animate || !DalbitLoaderView.animationsEnabled(context)) {
            for (i in 0 until STEP_COUNT) {
                curWidths[i] = toWidths[i]
                curColors[i] = toColors[i]
            }
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = TRANSITION_MS
            interpolator = ease
            addUpdateListener { va ->
                val t = va.animatedValue as Float
                for (i in 0 until STEP_COUNT) {
                    curWidths[i] = fromWidths[i] + (toWidths[i] - fromWidths[i]) * t
                    curColors[i] = blend(fromColors[i], toColors[i], t)
                }
                invalidate()
            }
            start()
        }
    }

    private fun applyTargets(step: Int) {
        for (i in 0 until STEP_COUNT) {
            when {
                i < step -> {
                    toWidths[i] = dotSizePx
                    toColors[i] = doneColor
                }
                i == step && step < STEP_COUNT -> {
                    toWidths[i] = activeWidthPx
                    toColors[i] = currColor
                }
                else -> {
                    toWidths[i] = dotSizePx
                    toColors[i] = todoColor
                }
            }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val totalW = ((STEP_COUNT - 1) * dotSizePx + activeWidthPx + (STEP_COUNT - 1) * gapPx).roundToInt()
        val totalH = dotSizePx.roundToInt()
        setMeasuredDimension(resolveSize(totalW, widthMeasureSpec), resolveSize(totalH, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        var usedW = (STEP_COUNT - 1) * gapPx
        for (i in 0 until STEP_COUNT) usedW += curWidths[i]
        // Keep the dots right-aligned so the edge stays anchored even when all 4 collapse to 8dp
        var x = (width - usedW).coerceAtLeast(0f)
        val top = (height - dotSizePx) / 2f
        val bottom = top + dotSizePx
        for (i in 0 until STEP_COUNT) {
            val w = curWidths[i]
            paint.color = curColors[i]
            val path = paths[i].of(x, top, x + w, bottom, -1f)
            canvas.drawPath(path, paint)
            x += w + gapPx
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (!isShown) {
            animator?.cancel()
            animator = null
        }
    }

    companion object {
        const val STEP_COUNT = 4
        private const val DOT_DP = 8f
        private const val ACTIVE_DP = 24f
        private const val GAP_DP = 6f
        private const val TRANSITION_MS = 250L
        /** `rgba(255,255,255,0.22)` */
        private const val TODO_COLOR = 0x38FFFFFF

        private fun blend(from: Int, to: Int, t: Float): Int {
            val a = (Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * t).roundToInt()
            val r = (Color.red(from) + (Color.red(to) - Color.red(from)) * t).roundToInt()
            val g = (Color.green(from) + (Color.green(to) - Color.green(from)) * t).roundToInt()
            val b = (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t).roundToInt()
            return Color.argb(a, r, g, b)
        }
    }
}
