// The places and sizes are those of ui-prototype/build/src/Editor.html and Inspector.html, and src_p/ for upright screens.
package com.limelight.binding.input.advance_setting.superpage

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.limelight.ui.tint.TintUi

/**
 * A page of the layout editor made of the tint kit. It has no surface of its own but lies on the gradient of
 * SuperPagesController. [make] builds what is on it; `wide` is a sheet with room for two columns.
 */
@SuppressLint("ViewConstructor")
class DeckPage(context: Context, private val make: (ui: TintUi, wide: Boolean) -> View) : SuperPageLayout(context) {
    /** The kit for the screen as it was when the page was last built. */
    var ui = TintUi.over(context)
        private set
    override var sheet = false
        private set
    internal var maxHeightPx = 0
        set(value) { if (field != value) { field = value; requestLayout() } }
    private var built = false

    init {
        // Between two of its parts a tap isn't for the button behind the page
        isClickable = true
        isFocusable = false
    }

    /** Builds the page for this shape of screen, unless it already is. */
    internal fun fit(sheet: Boolean) {
        val now = TintUi.over(context)
        if (built && sheet == this.sheet && now.widthDp == ui.widthDp && now.heightDp == ui.heightDp) return ui.sync()
        this.sheet = sheet
        rebuild()
    }

    /** Builds it anew, for when what it is about has changed. */
    fun rebuild() {
        ui = TintUi.over(context)
        built = true
        removeAllViews()
        addView(make(ui, sheet && ui.widthDp >= 600f), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    /** Every switch, slider and word on it as things are now. */
    fun sync() {
        if (built) ui.sync()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val room = MeasureSpec.getSize(heightMeasureSpec)
        val spec = if (maxHeightPx in 1 until room) MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST) else heightMeasureSpec
        super.onMeasure(widthMeasureSpec, spec)
    }

    companion object {
        const val WIDTH = 364
        /** The most of the screen's height a sheet takes. */
        const val SHEET_SHARE = 0.46f
    }
}
