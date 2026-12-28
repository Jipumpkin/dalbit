// After ui-prototype/build/src/Editor.html and EditorSel.html (`.cap-bar`); scrolling and dragging are the old editor bars'.
package com.limelight.ui.tint

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.drawable.InsetDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.limelight.R
import com.limelight.ui.glass.SquirclePath
import com.limelight.ui.glass.squircle
import kotlin.math.hypot

/**
 * `.cap-bar` in the kit: a capsule of things to press, all in one line. Wider than [maxWidthPx], what is
 * between the grip and the [pinned] end scrolls sideways. What is pressed looks 44dp high but answers over
 * the bar's whole height.
 */
@SuppressLint("ViewConstructor")
class TintBar(private val ui: TintUi) : LinearLayout(ui.context) {
    private val line = ui.line(2)
    private val scroller = HorizontalScrollView(ui.context)
    private val inset = ui.dp(4)
    private var into: LinearLayout = line
    private val edge = SquirclePath()
    private val place = Rect()

    /** The most room there is; 0: as much as the parent gives. */
    var maxWidthPx = 0
        set(value) { if (field != value) { field = value; requestLayout() } }

    init {
        orientation = HORIZONTAL
        // Less see-through than a panel: the buttons being laid out are right behind it
        background = TintDrawable.create(context, -1f, 0xEB1E1E1E.toInt())
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                place.set(0, 0, view.width, view.height)
                outline.squircle(edge, place, -1f)
            }
        }
        clipToOutline = true
        // Between two items a press goes nowhere, least of all to the button behind the bar
        isClickable = true
        isFocusable = false
        setPadding(inset, 0, inset, 0)
        scroller.isHorizontalScrollBarEnabled = false
        scroller.overScrollMode = OVER_SCROLL_NEVER
        scroller.isFocusable = false
        scroller.isHorizontalFadingEdgeEnabled = true
        scroller.setFadingEdgeLength(ui.dp(14))
        scroller.addView(line, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(HEIGHT)))
        addView(scroller, LayoutParams(LayoutParams.WRAP_CONTENT, ui.dp(HEIGHT), 1f))
    }

    /** Before Android 13 a view is not cut along such an outline. */
    override fun dispatchDraw(canvas: Canvas) {
        if (Build.VERSION.SDK_INT >= 33) return super.dispatchDraw(canvas)
        val saved = canvas.save()
        canvas.clipPath(edge.of(0f, 0f, width.toFloat(), height.toFloat(), -1f))
        super.dispatchDraw(canvas)
        canvas.restoreToCount(saved)
    }

    /** What [add] puts on the bar stays at its end instead of scrolling. */
    fun pinned(add: () -> Unit) {
        into = this
        add()
        into = line
    }

    private fun put(view: View, widthPx: Int) =
        into.addView(view, LayoutParams(widthPx, if (into === this) ui.dp(HEIGHT) else LayoutParams.MATCH_PARENT))

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val room = MeasureSpec.getSize(widthMeasureSpec)
        val most = if (maxWidthPx in 1 until room) maxWidthPx else room
        super.onMeasure(MeasureSpec.makeMeasureSpec(most, MeasureSpec.AT_MOST), heightMeasureSpec)
    }

    /** One thing on the bar. */
    inner class Item internal constructor(val view: View, private val ground: TintPressDrawable, private val label: TextView?,
                                          private val fill: Int) {
        /** Its mode is on, or what it opens is open. */
        var on = false
            set(value) {
                field = value
                ground.fill = if (value) ON else fill
                label?.paint?.isFakeBoldText = value
                label?.invalidate()
                view.isSelected = value
            }
        var enabled: Boolean
            get() = view.isEnabled
            set(value) { ui.usable(view, value) }
        var shown: Boolean
            get() = view.visibility == VISIBLE
            set(value) { view.visibility = if (value) VISIBLE else GONE }
    }

    /** The bar cuts off what is outside it, so what is on it only grows up to its edge. */
    private fun press(view: View, fill: Int, highDp: Float = 4f, onClick: () -> Unit): TintPressDrawable {
        ui.pressable(view, fill, -1f, true, highDp, onClick = onClick)
        val ground = view.background as TintPressDrawable
        // Drawn smaller than it is; the inset would otherwise become the view's padding
        val pad = intArrayOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)
        view.background = InsetDrawable(ground, 0, inset, 0, inset)
        view.setPadding(pad[0], pad[1], pad[2], pad[3])
        return ground
    }

    /** `.cap-item`: a word, with a mark in front of it or not. */
    fun text(label: CharSequence, icon: Int = 0, ink: Int = Tint.TEXT, accent: Boolean = false, onClick: () -> Unit): Item {
        val words = ui.text(label, 15f, ink, accent).apply { maxLines = 1 }
        val view = ui.line(6).apply {
            gravity = Gravity.CENTER
            minimumWidth = ui.dp(48)
            val side = ui.dp(if (ui.compact) 11 else 14)
            setPadding(side, 0, side, 0)
            if (icon != 0) addView(ui.icon(icon, 16, ink))
            addView(words)
        }
        val fill = if (accent) Tint.ACCENT else 0
        val item = Item(view, press(view, fill, onClick = onClick), words, fill)
        put(view, LayoutParams.WRAP_CONTENT)
        return item
    }

    /** `.ib` on the bar: only a mark, said aloud as [description]. */
    fun mark(icon: Int, description: CharSequence, ink: Int = Tint.TEXT, onClick: () -> Unit): Item {
        val view = ui.line().apply {
            gravity = Gravity.CENTER
            contentDescription = description
            addView(ui.icon(icon, 18, ink))
        }
        ViewCompat.setTooltipText(view, description)
        val item = Item(view, press(view, 0, onClick = onClick), null, 0)
        put(view, ui.dp(48))
        return item
    }

    /** Anything else, such as a count or a slider. */
    fun <T : View> add(view: T, widthDp: Int = 0): T {
        put(view, if (widthDp > 0) ui.dp(widthDp) else LayoutParams.WRAP_CONTENT)
        return view
    }

    /** The dots at the front that move the bar. [onTap]: what a press without moving does. */
    @SuppressLint("ClickableViewAccessibility")
    fun grip(description: CharSequence, onTap: (() -> Unit)?, onDrag: (Float, Float) -> Unit): Item {
        val view = ui.line().apply {
            gravity = Gravity.CENTER
            contentDescription = description
            addView(ui.icon(R.drawable.gl_ic_grid, 16, Tint.TEXT3))
        }
        val item = Item(view, press(view, 0, 0f) { onTap?.invoke() }, null, 0)
        if (onTap == null) {
            // Nothing to do without moving it, so no stop for a keyboard
            view.isFocusable = false
        }
        view.setOnTouchListener(DragToMove(view, onDrag))
        addView(view, 0, LayoutParams(ui.dp(48), ui.dp(HEIGHT)))
        return item
    }

    /** Only the grip and what is pinned stay, or all comes back. */
    fun fold(folded: Boolean) {
        scroller.visibility = if (folded) GONE else VISIBLE
    }

    val firstItem: View? get() = getFocusables(FOCUS_FORWARD).firstOrNull()

    private class DragToMove(private val view: View, private val onDrag: (Float, Float) -> Unit) : OnTouchListener {
        private val slop = ViewConfiguration.get(view.context).scaledTouchSlop.toFloat()
        private var downX = 0f
        private var downY = 0f
        private var lastX = 0f
        private var lastY = 0f
        private var moving = false

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    lastX = downX
                    lastY = downY
                    moving = false
                    view.isPressed = true
                    // The bar itself scrolls sideways; a finger on the dots moves it instead
                    view.parent.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!moving && hypot(event.rawX - downX, event.rawY - downY) > slop) {
                        moving = true
                        lastX = event.rawX
                        lastY = event.rawY
                    }
                    if (moving) {
                        onDrag(event.rawX - lastX, event.rawY - lastY)
                        lastX = event.rawX
                        lastY = event.rawY
                    }
                }
                MotionEvent.ACTION_UP -> {
                    view.isPressed = false
                    if (!moving) view.performClick()
                }
                MotionEvent.ACTION_CANCEL -> view.isPressed = false
            }
            return true
        }
    }

    companion object {
        /** The bar's height; 44 of it is drawn when an item is pressed. */
        const val HEIGHT = 52
        /** `.cap-bar .on` */
        const val ON = 0x33FFFFFF
    }
}
