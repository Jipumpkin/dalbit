/*
 * The theme window follows ui-prototype/build/src/ThemePop.html; the others do what the popovers of Moonlight V+'s
 * floating toolbar did (https://github.com/qiin2333/moonlight-vplus, GPL-3.0), in the same look.
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.element

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.limelight.R
import com.limelight.ui.glass.SquirclePath
import com.limelight.ui.tint.Tint
import com.limelight.ui.tint.TintAction
import com.limelight.ui.tint.TintDrawable
import com.limelight.ui.tint.TintPressDrawable
import com.limelight.ui.tint.TintRow
import com.limelight.ui.tint.TintSegments
import com.limelight.ui.tint.TintUi

/** What is in the small windows that open from the layout editor's bars. Each is built anew when it opens. */
class EditPopovers(private val context: Context, private val editor: ElementController) {
    /** One of them, as wide as it wants to be. */
    class Window(val ui: TintUi, val view: View, val widthDp: Int)

    private fun str(id: Int) = context.getString(id)
    private fun wide() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    @SuppressLint("ClickableViewAccessibility")
    private fun window(title: Int, widthDp: Int, close: () -> Unit, fill: LinearLayout.(TintUi) -> Unit): Window {
        val ui = TintUi.over(context)
        ui.onClose = close
        val pad = if (ui.compact) 14 else 20
        val body = ui.column(if (ui.compact) 10 else 14)
        body.fill(ui)
        val all = ui.column(if (ui.compact) 6 else 8).apply {
            setPadding(ui.dp(pad), ui.dp(pad - 8), ui.dp(pad), ui.dp(pad))
            // Nearly solid, like the bars: the buttons being edited are right behind it
            background = TintDrawable.create(context, if (ui.compact) 28f else 34f, 0xF71E1E1E.toInt())
            setOnTouchListener { _, _ -> true }
            addView(ui.line(8).apply {
                addView(ui.text(str(title), 17f, bold = true).apply {
                    if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(ui.roundButton(R.drawable.gl_ic_x, str(R.string.crown_close), 0) { ui.onClose() })
                // The mark of ×, not the room to press it, lines up with what is below. The line is the one to stick out:
                // what sticks out of it could not be pressed
            }, wide().apply { rightMargin = -ui.dp(12) })
            clipToPadding = false
            addView(ui.scroll(body), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        return Window(ui, all, widthDp)
    }

    private fun label(ui: TintUi, id: Int) = ui.text(str(id), 13f, Tint.TEXT2)

    private fun segments(ui: TintUi, labels: List<Int>, selected: () -> Int, onPick: (Int) -> Unit): View {
        val bar = TintSegments(context, labels.map(::str), selected(), true, onPick = onPick)
        ui.keep { bar.show(selected()) }
        bar.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48))
        return bar
    }

    fun size(element: Element, close: () -> Unit): Window = window(R.string.deck_size_title, 340, close) { ui ->
        val edits = ElementEdits(editor, element)
        val sizeLabel = if (element is InvisibleAnalogStick) R.string.deck_in_touch_area_size else R.string.crown_ctx_size
        addView(ui.slider(str(sizeLabel), { element.leastWidth(element.getElementWidth(), element.getElementHeight()) },
            // As far as a button mostly goes, so a finger can hit a size; the handles take it further
            {
                val limit = element.getSliderWidthLimit(element.getElementWidth(), element.getElementHeight())
                if (element.allowsFullCanvasResize()) limit else minOf(limit, maxOf(ui.dp(320), element.getElementWidth()))
            },
            { element.getElementWidth() }, { "${element.getElementWidth()} × ${element.getElementHeight()}" }, onRest = { edits.rest() }) {
            edits.during { element.resizeFromWidth(it, edits.startWidth, edits.startHeight) }
            ui.sync()
        }, wide())
        if (element is InvisibleAnalogStick) {
            addView(ui.slider(
                str(R.string.deck_in_stick_size),
                { 20 },
                { ((minOf(element.getElementWidth(), element.getElementHeight()) / 2) * 2).coerceAtLeast(20) },
                { element.stickRadius * 2 },
                { "${element.stickRadius * 2}" },
                onRest = { edits.rest() }
            ) {
                edits.during { element.setElementRadius(it / 2) }
            }, wide())
        }
        addView(ui.card(listOf(TintRow(str(R.string.crown_popover_aspect_lock)).apply {
            switchState = { element.isAspectRatioLocked() }
            onSwitch = { edits.once { element.setAspectRatioLocked(it) } }
        }), false), wide())
        if (element.getCrownStyle().radius != null) addView(ui.column(8).apply {
            addView(label(ui, R.string.crown_popover_radius))
            addView(segments(ui, CORNERS, { cornersOf(element) }) { edits.once { element.setRoundedPreset(it) } })
        }, wide())
        addView(ui.slider(str(R.string.crown_popover_opacity), { 10 }, { 100 }, { element.getOverallOpacityPercent() },
            { "$it%" }, onRest = { edits.rest() }) { edits.during { element.setOverallOpacityPercent(it) } }, wide())
    }

    fun icon(element: Element, roomDp: Float, close: () -> Unit): Window {
        val pad = if (TintUi.over(context).compact) 14 else 20
        val columns = ((roomDp - 2 * pad + GAP) / (ICON + GAP)).toInt().coerceIn(4, 10)
        return window(R.string.crown_icon_title, columns * (ICON + GAP) - GAP + 2 * pad, close) { ui ->
            val edits = ElementEdits(editor, element)
            addView(segments(ui, MODES.map { it.second }, { modeOf(element) }) {
                edits.once { element.setCrownContentMode(MODES[it].first) }
            })
            addView(ui.grid(CrownSurfaceRenderer.ALL_ICONS.map { icon ->
                val view = ui.pressable(Mark(icon), 0x14FFFFFF, 14f, true) {
                    edits.once {
                        element.setCrownIcon(icon)
                        element.setCrownContentMode(Element.CROWN_CONTENT_MODE_ICON)
                    }
                }
                val ground = view.background as TintPressDrawable
                ui.keep { ground.chosen = element.crownIconId() == icon; view.isSelected = ground.chosen }
                view
            }, columns, GAP), wide())
        }
    }

    /** The glass of all buttons: its colour and how much of it there is. */
    fun glass(close: () -> Unit): Window = window(R.string.deck_glass_title, 400, close) { ui ->
        val colors = tints(ui, { editor.glassTintOfAll() }) { editor.setGlassTint(it, false) }
        addView(colors, wide())
        val opacity = ui.slider(str(R.string.crown_popover_opacity), { 10 }, { 100 }, { editor.opacityOfAll() }, { "$it%" },
            onRest = { editor.commitOpacityOfAll() }) { editor.previewOpacityOfAll(it) }
        addView(opacity, wide())
        ui.keep { for (view in listOf(colors, opacity)) ui.usable(view, editor.hasElements()) }
    }

    /** One of a few things to do: a tile with only words on it. */
    private fun option(ui: TintUi, label: CharSequence, onClick: () -> Unit): View =
        ui.pressable(ui.text(label, 14f).apply {
            gravity = Gravity.CENTER
            minHeight = ui.dp(50)
            setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4))
        }, 0x14FFFFFF, 18f, true, onClick = onClick)

    /** For several buttons at once; it stays open, since one step seldom does it. */
    fun align(close: () -> Unit): Window = window(R.string.crown_multi_popup_align, 440, close) { ui ->
        addView(ui.grid(listOf<Pair<Int, () -> Unit>>(
            R.string.crown_multi_align_left to { editor.alignMultiSelectionLeft() },
            R.string.crown_multi_center_h to { editor.alignMultiSelectionCenterH() },
            R.string.crown_multi_align_right to { editor.alignMultiSelectionRight() },
            R.string.crown_multi_distribute_h to { editor.distributeMultiSelectionHorizontally() },
            R.string.crown_multi_align_top to { editor.alignMultiSelectionTop() },
            R.string.crown_multi_center_v to { editor.alignMultiSelectionCenterV() },
            R.string.crown_multi_align_bottom to { editor.alignMultiSelectionBottom() },
            R.string.crown_multi_distribute_v to { editor.distributeMultiSelectionVertically() },
        ).map { (label, act) -> option(ui, str(label), act) }, 4), wide())
    }

    fun sizes(close: () -> Unit): Window = window(R.string.crown_multi_popup_size, 340, close) { ui ->
        addView(ui.grid(listOf<Pair<Int, () -> Unit>>(
            R.string.crown_multi_scale_down to { editor.scaleMultiSelectionBy(0.90f) },
            R.string.crown_multi_scale_up to { editor.scaleMultiSelectionBy(1.10f) },
            R.string.crown_multi_same_size to { editor.unifyMultiSelectionSize() },
            R.string.crown_multi_mirror to { editor.mirrorMultiSelectionHorizontally() },
        ).map { (label, act) -> option(ui, str(label), act) }, 2), wide())
    }

    fun look(close: () -> Unit): Window = window(R.string.crown_multi_popup_appearance, 400, close) { ui ->
        // What shows as chosen is what the button picked last has
        addView(ui.slider(str(R.string.crown_popover_opacity), { 10 }, { 100 }, { editor.multiSelectionOpacityPercent() }, { "$it%" },
            onRest = { editor.commitOpacityOfSelection() }) { editor.previewOpacityOfSelection(it) }, wide())
        val corners = ui.column(8).apply {
            addView(label(ui, R.string.crown_popover_radius))
            addView(segments(ui, CORNERS, { editor.multiAnchor()?.let(::cornersOf) ?: -1 }) { editor.applyRadiusPresetToMultiSelection(it) })
        }
        addView(corners, wide())
        val content = ui.column(8).apply {
            addView(label(ui, R.string.deck_multi_content))
            addView(segments(ui, MODES.map { it.second }, {
                editor.multiAnchor()?.takeIf { it.supportsCrownIcon() }?.let { modeOf(it) } ?: -1
            }) { editor.applyContentModeToMultiSelection(MODES[it].first) })
        }
        addView(content, wide())
        addView(label(ui, R.string.deck_glass_tint))
        addView(tints(ui, { editor.multiAnchor()?.glassTint }) { editor.setGlassTint(it, true) }, wide())
        addView(ui.button(TintAction(str(R.string.crown_multi_sync_style)) { editor.applyAnchorStyleToMultiSelection() }), wide())
    }

    fun fill(close: () -> Unit): Window = window(R.string.crown_multi_fill_short, 340, close) { ui ->
        fun keys(vararg k: String) = k.toList().chunked(2).map { (tag, name) -> tag to name }
        val fills = listOf(
            "1-6" to keys("k8", "1", "k9", "2", "k10", "3", "k11", "4", "k12", "5", "k13", "6"),
            str(R.string.crown_fill_qwer) to keys("k45", "Q", "k51", "W", "k33", "E", "k46", "R"),
            str(R.string.crown_fill_f1f4) to keys("k131", "F1", "k132", "F2", "k133", "F3", "k134", "F4"),
            str(R.string.crown_fill_abxy) to keys("g4096", "A", "g8192", "B", "g16384", "X", "g32768", "Y"),
            "Z-X-C-V" to keys("k54", "Z", "k52", "X", "k31", "C", "k50", "V"),
        )
        addView(ui.text(str(R.string.deck_multi_fill_hint), 13f, Tint.TEXT2))
        addView(ui.grid(fills.map { (label, keys) ->
            option(ui, label) {
                close()
                editor.applyQuickFillToSelection(keys)
            }
        }, 2), wide())
    }

    /** A tile for each of a few colours with a small button in it, and one for any other; the one in use has a ring. */
    private fun tints(ui: TintUi, current: () -> Int?, onPick: (Int) -> Unit): View {
        fun tile(name: Int, tint: () -> Int, chosen: () -> Boolean, act: () -> Unit): View {
            val sample = Sample()
            val tile = ui.column(6).apply {
                gravity = Gravity.CENTER
                minimumHeight = ui.dp(if (ui.compact) 76 else 88)
                setPadding(ui.dp(4), ui.dp(6), ui.dp(4), ui.dp(6))
                contentDescription = str(name)
                addView(sample, LinearLayout.LayoutParams(ui.dp(60), ui.dp(46)))
                addView(ui.text(str(name), 12f, Tint.TEXT2).apply { gravity = Gravity.CENTER; maxLines = 2 })
            }
            ui.pressable(tile, 0x14FFFFFF, 24f, true) { act() }
            val ground = tile.background as TintPressDrawable
            ui.keep {
                sample.tint = tint()
                ground.chosen = chosen()
                tile.isSelected = ground.chosen
            }
            return tile
        }
        fun own() = current()?.takeIf { now -> TINTS.none { it.first == now } }
        return ui.grid(TINTS.map { (tint, name) -> tile(name, { tint }, { current() == tint }) { onPick(tint) } } +
            tile(R.string.deck_glass_own, { own() ?: OWN }, { own() != null }) { editor.pickGlassTint(current(), onPick) }, 3, 10)
    }

    /** Which of [MODES] [element] is in. */
    private fun modeOf(element: Element): Int = MODES.indexOfFirst { it.first == element.resolvedContentMode() }

    /** Which of the three corner shapes [element] is nearest to. */
    private fun cornersOf(element: Element): Int {
        val radius = element.getCrownStyle().radius ?: return -1
        val most = minOf(element.getElementWidth(), element.getElementHeight()) / 2
        return when {
            radius >= most * 0.8f -> 2
            radius <= most * 0.2f -> 0
            else -> 1
        }
    }

    /** One of the icons a button can have, drawn as it is on the button. */
    private inner class Mark(private val icon: String) : View(context) {
        init { contentDescription = icon.replace('_', ' ') }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val d = resources.displayMetrics.density
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec),
                if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(heightMeasureSpec) else (ICON * d).toInt())
        }

        override fun onDraw(canvas: Canvas) {
            editor.surfaceRenderer.drawIcon(canvas, icon, width / 2f, height / 2f,
                minOf(width, height).toFloat(), resources.displayMetrics.density, Tint.TEXT)
        }
    }

    /** A button with its glass in [tint], over a bit of picture that shows through. */
    private inner class Sample : View(context) {
        var tint = 0
            set(value) { if (field != value) { field = value; invalidate() } }
        private val picture = Paint(Paint.ANTI_ALIAS_FLAG)
        private val outline = SquirclePath()

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            picture.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(0xFF2F6F8F.toInt(), 0xFF6E8F6A.toInt(), 0xFFC98A4B.toInt()), null, Shader.TileMode.CLAMP)
        }

        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            canvas.drawPath(outline.of(0f, 0f, width.toFloat(), height.toFloat(), 14 * d), picture)
            val side = height - 6 * d
            canvas.save()
            canvas.translate((width - side) / 2f, 3 * d)
            editor.surfaceRenderer.drawButtonSurface(canvas, side, side, 12 * d, d, tint, 1f, 0f)
            editor.surfaceRenderer.drawButtonContent(canvas, side, side, d, "A", null, null, 40, 1f, 0f, Element.CROWN_CONTENT_MODE_TEXT)
            canvas.restore()
        }
    }

    private companion object {
        const val ICON = 48
        const val GAP = 4
        /** The last of the tiles until a colour of one's own is chosen. */
        val OWN = 0x80FF9F0A.toInt()
        val TINTS = listOf(
            0 to R.string.deck_glass_clear,
            0x800A84FF.toInt() to R.string.deck_glass_blue,
            0x807C5CFF.toInt() to R.string.deck_glass_violet,
            0x80FF453A.toInt() to R.string.deck_glass_red,
            0x8030D158.toInt() to R.string.deck_glass_green,
        )
        val CORNERS = listOf(R.string.crown_radius_sharp, R.string.crown_radius_pill, R.string.crown_radius_round)
        val MODES = listOf(
            Element.CROWN_CONTENT_MODE_TEXT to R.string.crown_content_mode_text,
            Element.CROWN_CONTENT_MODE_KEY to R.string.crown_content_mode_key,
            Element.CROWN_CONTENT_MODE_ICON to R.string.crown_content_mode_icon,
        )
    }
}
