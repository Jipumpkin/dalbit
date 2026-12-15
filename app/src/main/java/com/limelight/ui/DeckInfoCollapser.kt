package com.limelight.ui

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.limelight.R

/**
 * Artemis KR: keeps the Control Deck panels compact on small screens. A long row description
 * (secondary text under a primary title) is hidden, and an ⓘ next to the title shows it in a
 * small pop-up. Short descriptions stay where they are.
 *
 * Works on any panel: [attach] watches the page and handles rows added or filled in later.
 */
object DeckInfoCollapser {
    /** Descriptions longer than this (characters) go behind the ⓘ. */
    private const val MAX_INLINE = 28
    private val TAG_ATTACHED = R.id.deck_info_attached
    private val TAG_DONE = R.id.deck_info_done

    @JvmStatic
    fun attach(page: View) {
        if (page.getTag(TAG_ATTACHED) == true) return
        page.setTag(TAG_ATTACHED, true)
        var pending = false
        page.viewTreeObserver.addOnGlobalLayoutListener {
            if (pending) return@addOnGlobalLayoutListener
            pending = true
            page.post {
                pending = false
                scan(page)
            }
        }
        scan(page)
    }

    private fun scan(view: View) {
        if (view !is ViewGroup) return
        if (view is LinearLayout && view.orientation == LinearLayout.VERTICAL) {
            for (i in 1 until view.childCount) {
                val desc = view.getChildAt(i) as? TextView ?: continue
                val title = view.getChildAt(i - 1) as? TextView ?: continue
                handle(title, desc)
            }
        }
        for (i in 0 until view.childCount) scan(view.getChildAt(i))
    }

    private fun handle(title: TextView, desc: TextView) {
        if (desc.getTag(TAG_DONE) == true) {
            // Code may show the description again; keep it behind the ⓘ
            if (desc.visibility == View.VISIBLE) desc.visibility = View.GONE
            return
        }
        if (desc.id == R.id.crown_page_subtitle) return
        val ctx = desc.context
        val secondary = ContextCompat.getColor(ctx, R.color.crown_text_secondary)
        val primary = ContextCompat.getColor(ctx, R.color.crown_text_primary)
        if (desc.currentTextColor != secondary || title.currentTextColor != primary) return
        if (desc.visibility != View.VISIBLE || title.visibility != View.VISIBLE) return
        if (desc.text.length <= MAX_INLINE) return

        desc.setTag(TAG_DONE, true)
        desc.visibility = View.GONE

        // The ⓘ sits right after the title's text (an end drawable on a wrap-content title);
        // a touch on it opens the description, any other touch goes to the row as before.
        title.layoutParams = title.layoutParams.apply { width = ViewGroup.LayoutParams.WRAP_CONTENT }
        val icon = ContextCompat.getDrawable(ctx, R.drawable.phc_info)?.mutate() ?: return
        val size = dp(ctx, 15)
        icon.setBounds(0, 0, size, size)
        icon.setTint(secondary)
        title.setCompoundDrawablesRelative(null, null, icon, null)
        title.compoundDrawablePadding = dp(ctx, 6)
        title.contentDescription = title.text.toString() + ". " + desc.text
        title.setOnTouchListener { v, event ->
            val tv = v as TextView
            val rtl = tv.layoutDirection == View.LAYOUT_DIRECTION_RTL
            // Generous hit area: the icon plus 12dp around it
            val slop = dp(ctx, 12)
            val onIcon = if (rtl) event.x <= tv.paddingLeft + size + slop
                         else event.x >= tv.width - tv.paddingRight - size - slop
            if (!onIcon) return@setOnTouchListener false
            if (event.actionMasked == android.view.MotionEvent.ACTION_UP) showPopup(tv, desc.text)
            true
        }
    }

    /** A small description pop-up under [anchor]; tap anywhere to close. */
    @JvmStatic
    fun showPopup(anchor: View, text: CharSequence) {
        val ctx = anchor.context
        val tv = TextView(ctx).apply {
            this.text = text
            setTextColor(ContextCompat.getColor(ctx, R.color.crown_text_primary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setLineSpacing(dp(ctx, 3).toFloat(), 1f)
            setBackgroundResource(R.drawable.crown_floating_bar_bg)
            setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 13))
            maxWidth = dp(ctx, 380)
            // Korean: wrap between words, not inside them
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                lineBreakWordStyle = android.graphics.text.LineBreakConfig.LINE_BREAK_WORD_STYLE_PHRASE
            }
        }
        // Measure at full width first, so a pop-up near the screen edge is moved, not squeezed
        val screenW = anchor.rootView.width.takeIf { it > 0 } ?: ctx.resources.displayMetrics.widthPixels
        tv.measure(View.MeasureSpec.makeMeasureSpec(minOf(dp(ctx, 380), screenW - dp(ctx, 16)), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val popupW = tv.measuredWidth
        val popup = PopupWindow(tv, popupW, ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            isOutsideTouchable = true
            elevation = dp(ctx, 12).toFloat()
            animationStyle = android.R.style.Animation_Dialog
        }
        tv.setOnClickListener { popup.dismiss() }
        val loc = IntArray(2)
        anchor.getLocationOnScreen(loc)
        // Right-align to the anchor when the pop-up would run past the screen edge
        val xoff = if (loc[0] - dp(ctx, 8) + popupW > screenW - dp(ctx, 8)) anchor.width - popupW + dp(ctx, 4)
                   else -dp(ctx, 8)
        popup.showAsDropDown(anchor, xoff, dp(ctx, 2))
    }

    private fun dp(ctx: android.content.Context, v: Int): Int =
        Math.round(v * ctx.resources.displayMetrics.density)
}
