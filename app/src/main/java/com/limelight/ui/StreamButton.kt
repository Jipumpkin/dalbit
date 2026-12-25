// No reference: the look is ui-prototype/build/src/Overlay.html's; the dragging was in Game.java.
package com.limelight.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.limelight.ui.tint.Tint
import com.limelight.ui.tint.TintDrawable
import com.limelight.ui.tint.TintPress
import com.limelight.ui.tint.TintPressDrawable
import kotlin.math.abs
import kotlin.math.roundToInt

/** The round buttons that float over the stream, and the notice next to them. */
object StreamButton {
    private const val FILL = 0xB81E1E1E.toInt()

    @JvmStatic
    fun paint(button: View, on: Boolean) {
        val fill = if (on) Tint.ACCENT else FILL
        val now = (button.background as? LayerDrawable)?.getDrawable(0) as? TintDrawable
        if (now != null) {
            now.fillColor = fill
            return
        }
        val press = TintPressDrawable(0, Tint.PRESS, -1f, button.resources.displayMetrics.density)
        // The drawables bring a padding of their own, which is none
        val pad = intArrayOf(button.paddingLeft, button.paddingTop, button.paddingRight, button.paddingBottom)
        button.background = LayerDrawable(arrayOf(TintDrawable.create(button.context, -1f, fill), press))
        button.setPadding(pad[0], pad[1], pad[2], pad[3])
        if (Build.VERSION.SDK_INT >= 26) button.defaultFocusHighlightEnabled = false
        TintPress(button, press, TintPress.HIGH, TintPress.WIDE)
    }

    /** A tap runs [onTap]; a drag moves the button, and it never ends up off the screen. */
    @SuppressLint("ClickableViewAccessibility")
    @JvmStatic
    fun setUp(button: View, idleAlpha: Float, onTap: Runnable) {
        val slop = 5f
        var startX = 0f
        var startY = 0f
        var fromX = 0f
        var fromY = 0f
        var moving = false
        button.alpha = idleAlpha
        button.setOnClickListener { onTap.run() }
        button.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    // Fully visible while touched
                    view.alpha = 1f
                    view.drawableHotspotChanged(event.x, event.y)
                    view.isPressed = true
                    startX = event.rawX
                    startY = event.rawY
                    fromX = view.x
                    fromY = view.y
                    moving = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startX
                    val dy = event.rawY - startY
                    if (abs(dx) > slop || abs(dy) > slop) moving = true
                    if (moving) place(view, fromX + dx, fromY + dy)
                }
                MotionEvent.ACTION_UP -> {
                    view.alpha = idleAlpha
                    view.isPressed = false
                    if (!moving) view.performClick()
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.alpha = idleAlpha
                    view.isPressed = false
                }
            }
            true
        }
        // The screen turned or was resized
        (button.parent as? View)?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> place(button, button.x, button.y) }
    }

    private fun place(view: View, x: Float, y: Float) {
        val parent = view.parent as? ViewGroup ?: return
        if (view.width == 0) return
        view.x = x.coerceIn(0f, maxOf(0f, (parent.width - view.width).toFloat()))
        view.y = y.coerceIn(0f, maxOf(0f, (parent.height - view.height).toFloat()))
    }

    /** The poor connection notice as a pill. */
    @JvmStatic
    fun paintNotice(text: TextView) {
        val d = text.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).roundToInt()
        text.background = TintDrawable.create(text.context, 20f, 0xD11E1E1E.toInt())
        text.setTextColor(Color.WHITE)
        text.textSize = 13f
        text.setPadding(dp(16), dp(10), dp(16), dp(10))
    }
}
