// The look is the prototype ui-prototype/build/src/BatteryCharge.html on the tint of the other parts over the stream. The spring is
// ui/glass/WindowMotion.kt's, as in TintMotion.kt.
package com.limelight.ui.tint

import android.graphics.Rect
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.limelight.R
import com.limelight.ui.glass.NoticeLook
import com.limelight.ui.glass.WindowMotion.Calm
import kotlin.math.ceil

/**
 * A short notice in the middle at the top of the stream, what `NoticePill` is on the other screens. It takes no focus, and only its ×
 * takes a finger: everything else goes on to the game. What is [inTheWay] when it comes it stands below. With [glass] it is of that:
 * the tint until there is a picture of the game.
 */
internal class TintNotice(private val root: FrameLayout, private val glass: DockGlass? = null, private val inTheWay: () -> List<View>) {
    private val density = root.resources.displayMetrics.density
    private val there = Calm(0.003)
    var pill: View? = null
        private set
    private var pane: DockPane? = null
    private val ticker = Ticker(root.context) { t ->
        there.step(t, TintFeel.response(there.to == 1.0))
        draw()
        if (Build.VERSION.SDK_INT >= 31) glass?.moves(!there.still)
        !there.still
    }

    private fun dp(v: Int) = (v * density).toInt()

    /** @return where its title is, for one that changes */
    fun show(lead: View, title: CharSequence, text: CharSequence, onClose: () -> Unit): TextView {
        val ui = TintUi.over(root.context)
        val name = ui.text(title, 15f, bold = true)
        val view = ui.line(NoticeLook.Gap).apply {
            minimumHeight = dp(NoticeLook.High)
            setPadding(dp(NoticeLook.Start), dp(6), dp(NoticeLook.End), dp(6))
            addView(lead)
            addView(ui.column(2).apply {
                addView(name)
                addView(ui.text(text, 13f, Tint.TEXT2))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(ui.roundButton(R.drawable.gl_ic_x, context.getString(R.string.game_menu_close), sizeDp = NoticeLook.Close, onClick = onClose).apply {
                isFocusable = false
                if (Build.VERSION.SDK_INT >= 26) focusable = View.NOT_FOCUSABLE
            })
        }
        put(view, -1f, full = true)
        return name
    }

    /** Only [text], as small as it can be, behind an [icon] if there is one. */
    fun say(text: CharSequence, detail: CharSequence?, icon: Int?, color: Int) {
        val ui = TintUi.over(root.context)
        put(ui.line(10).apply {
            minimumHeight = dp(NoticeLook.StreamShortHigh)
            setPadding(dp(18), dp(6), dp(18), dp(6))
            if (icon != null) addView(ui.icon(icon, 18, color))
            addView(ui.column(2).apply {
                addView(ui.text(text, 14f, bold = true).apply { if (Build.VERSION.SDK_INT >= 23) breakStrategy = android.text.Layout.BREAK_STRATEGY_BALANCED })
                if (detail != null) addView(ui.text(detail, 12f, Tint.TEXT2).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }, NoticeLook.StreamShortHigh / 2f, full = false) // A pill with one line, and no rounder than that with more
    }

    /** In the place of the last one. [full]: as wide as a notice gets, not only as its words need. */
    private fun put(view: View, radiusDp: Float, full: Boolean) {
        clear()
        if (glass == null || Build.VERSION.SDK_INT < 31) view.background = TintDrawable.create(root.context, radiusDp)
        val most = minOf(dp(NoticeLook.Width), root.width - 2 * dp(NoticeLook.Side))
        view.measure(MeasureSpec.makeMeasureSpec(most, if (full) MeasureSpec.EXACTLY else MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        if (!full) tighten(view, most)
        val width = view.measuredWidth
        root.addView(view, FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = clear(width, view.measuredHeight)
        })
        pill = view
        if (glass != null && Build.VERSION.SDK_INT >= 31) pane = DockPane(glass, view, if (radiusDp < 0f) radiusDp else radiusDp * density).also {
            root.addView(it, root.indexOfChild(view))
            glass.open(it::invalidate)
        }
        there.to = 1.0
        there.near = 0.003
        draw()
        ticker.go()
    }

    /** A text that breaks takes all the room there is: only as much as its lines need. */
    private fun tighten(view: View, most: Int) {
        fun texts(v: View): List<TextView> = if (v is ViewGroup) (0 until v.childCount).flatMap { texts(v.getChildAt(it)) } else listOfNotNull(v as? TextView)
        for (text in texts(view)) text.layout?.let { l -> if (l.lineCount > 1) text.maxWidth = ceil((0 until l.lineCount).maxOf(l::getLineWidth)).toInt() + 1 }
        view.measure(MeasureSpec.makeMeasureSpec(most, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
    }

    fun hide() {
        if (pill == null) return
        there.to = 0.0
        there.near = 0.02
        ticker.go()
    }

    /** At once, for when the screen under it goes away. */
    fun drop() {
        ticker.stop()
        there.to = 0.0
        there.settle()
        draw()
    }

    private fun draw() {
        val view = pill ?: return
        if (there.still && there.x == 0.0) {
            clear()
            if (Build.VERSION.SDK_INT >= 31) glass?.close()
            return
        }
        view.alpha = there.x.toFloat()
        view.translationY = -dp(NoticeLook.Drop) * (1 - there.x).toFloat()
        pane?.let {
            it.translationY = view.translationY
            it.level = view.alpha
        }
    }

    private fun clear() {
        pill?.let(root::removeView)
        pane?.let(root::removeView)
        pill = null
        pane = null
    }

    /** How far from the top there is room for it. */
    private fun clear(width: Int, height: Int): Int {
        val at = IntArray(2)
        root.getLocationInWindow(at)
        val (x0, y0) = at
        val others = inTheWay().filter { it.isShown && it.width > 0 && it.scaleX > 0f }.map {
            it.getLocationInWindow(at)
            Rect(at[0] - x0, at[1] - y0, at[0] - x0 + it.width, at[1] - y0 + it.height)
        }
        return below(others, (root.width - width) / 2, width, height, dp(NoticeLook.StreamTop), dp(8), root.height / 3)
    }

    companion object {
        /** The first place from [top] down that keeps [gap] from all of [others]; [top] itself if that is lower than [most]. */
        fun below(others: List<Rect>, left: Int, width: Int, height: Int, top: Int, gap: Int, most: Int): Int {
            var y = top
            for (one in others.sortedBy { it.top }) {
                if (one.left < left + width + gap && one.right > left - gap && one.top < y + height + gap && one.bottom > y - gap) y = one.bottom + gap
            }
            return if (y > most) top else y
        }
    }
}
