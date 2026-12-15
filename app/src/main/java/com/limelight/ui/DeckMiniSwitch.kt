package com.limelight.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import androidx.core.graphics.ColorUtils

/**
 * A 36x22dp on/off switch drawn edge to edge, with no hidden margin around the track,
 * so the space beside it is exactly the padding around it.
 */
class DeckMiniSwitch(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var progress = 0f
    private var animator: ValueAnimator? = null

    var trackOn = 0; var trackOff = 0; var thumbOn = 0; var thumbOff = 0

    var isChecked = false
        private set

    fun setChecked(checked: Boolean, animate: Boolean) {
        isChecked = checked
        animator?.cancel()
        val target = if (checked) 1f else 0f
        if (!animate) {
            progress = target
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(progress, target).apply {
            duration = 180
            addUpdateListener { progress = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension((36 * density + 0.5f).toInt(), (22 * density + 0.5f).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        rect.set(0f, 0f, width.toFloat(), h)
        paint.color = ColorUtils.blendARGB(trackOff, trackOn, progress)
        canvas.drawRoundRect(rect, h / 2, h / 2, paint)
        val inset = 3 * density
        val radius = h / 2 - inset
        val cx = inset + radius + (width - 2 * (inset + radius)) * progress
        paint.color = ColorUtils.blendARGB(thumbOff, thumbOn, progress)
        canvas.drawCircle(cx, h / 2, radius, paint)
    }
}
