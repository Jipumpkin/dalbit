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
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.limelight.R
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
                addView(ui.roundButton(R.drawable.gl_ic_x, str(R.string.crown_close), 0) { ui.onClose() }.apply {
                    // Its mark, not the room to press it, lines up with what is below
                    (layoutParams as LinearLayout.LayoutParams).rightMargin = -ui.dp(12)
                })
            })
            addView(ui.scroll(body), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        return Window(ui, all, widthDp)
    }

    private fun label(ui: TintUi, id: Int) = ui.text(str(id), 13f, Tint.TEXT2)

    private fun segments(ui: TintUi, labels: List<Int>, selected: () -> Int, onPick: (Int) -> Unit): View {
        val bar = TintSegments(context, labels.map(::str), selected(), true, onPick)
        ui.keep { bar.show(selected()) }
        bar.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48))
        return bar
    }

    fun size(element: Element, close: () -> Unit): Window = window(R.string.deck_size_title, 340, close) { ui ->
        val edits = ElementEdits(editor, element)
        addView(ui.slider(str(R.string.crown_ctx_size), LEAST_SIZE,
            // As far as a button mostly goes, so a finger can hit a size; the handles take it further
            { minOf(element.getSliderWidthLimit(element.getElementWidth(), element.getElementHeight()), maxOf(ui.dp(320), element.getElementWidth())) },
            { element.getElementWidth() }, { "${element.getElementWidth()} × ${element.getElementHeight()}" }, onRest = { edits.rest() }) {
            edits.during { element.resizeFromWidth(it, edits.startWidth, edits.startHeight) }
        }, wide())
        addView(ui.card(listOf(TintRow(str(R.string.crown_popover_aspect_lock)).apply {
            switchState = { element.isAspectRatioLocked() }
            onSwitch = { edits.once { element.setAspectRatioLocked(it) } }
        }), false), wide())
        if (element.getCrownStyle()?.radius != null) addView(ui.column(8).apply {
            addView(label(ui, R.string.crown_popover_radius))
            addView(segments(ui, CORNERS, { cornersOf(element) }) { edits.once { element.setRoundedPreset(it) } })
        }, wide())
        if (element.getOverallOpacityPercent() != null) {
            addView(ui.slider(str(R.string.crown_popover_opacity), 10, { 100 }, { element.getOverallOpacityPercent() ?: 100 },
                { "$it%" }, onRest = { edits.rest() }) { edits.during { element.setOverallOpacityPercent(it) } }, wide())
        }
    }

    fun icon(element: Element, roomDp: Float, close: () -> Unit): Window {
        val pad = if (TintUi.over(context).compact) 14 else 20
        val columns = ((roomDp - 2 * pad + GAP) / (ICON + GAP)).toInt().coerceIn(4, 10)
        return window(R.string.crown_icon_title, columns * (ICON + GAP) - GAP + 2 * pad, close) { ui ->
            val edits = ElementEdits(editor, element)
            fun mode() = element.crownContentMode().let { if (it == Element.CROWN_CONTENT_MODE_AUTO) Element.CROWN_CONTENT_MODE_ICON_TEXT else it }
            addView(segments(ui, MODES.map { it.second }, { MODES.indexOfFirst { it.first == mode() } }) {
                edits.once { element.setCrownContentMode(MODES[it].first) }
            })
            addView(ui.grid(CrownSurfaceRenderer.ALL_ICONS.map { icon ->
                val view = ui.pressable(Mark(icon), 0x14FFFFFF, 14f, true) {
                    edits.once {
                        element.setCrownIcon(icon)
                        if (element.crownContentMode() == Element.CROWN_CONTENT_MODE_AUTO) {
                            element.setCrownContentMode(Element.CROWN_CONTENT_MODE_ICON_TEXT)
                        }
                    }
                }
                val ground = view.background as TintPressDrawable
                ui.keep { ground.chosen = element.crownIconId() == icon; view.isSelected = ground.chosen }
                view
            }, columns, GAP), wide())
        }
    }

    fun theme(close: () -> Unit): Window = window(R.string.deck_theme_title, 400, close) { ui ->
        addView(themes(ui, { editor.materialTheme }) { editor.applyMaterialThemeToAll(it) }, wide())
        val opacity = ui.slider(str(R.string.crown_popover_opacity), 10, { 100 }, { editor.opacityOfAll() }, { "$it%" },
            onRest = { editor.commitOpacityOfAll() }) { editor.previewOpacityOfAll(it) }
        addView(opacity, wide())
        ui.keep { ui.usable(opacity, editor.hasElements()) }
        addView(ui.button(TintAction(str(R.string.deck_theme_from_screen), TintAction.Style.PLAIN, R.drawable.gl_ic_palette) {
            close()
            editor.applyCrownAutoColorsToAllFromToolbar()
        }), wide())
        val upgrade = ui.button(TintAction(str(R.string.crown_theme_upgrade_classic), TintAction.Style.PLAIN) {
            close()
            editor.upgradeClassicElements()
        })
        addView(upgrade, wide())
        ui.keep { upgrade.visibility = if (editor.hasClassicElements()) View.VISIBLE else View.GONE }
    }

    /** A tile for each theme with a small button in its look; the one in use has a ring. */
    private fun themes(ui: TintUi, current: () -> CrownMaterialTheme?, onPick: (CrownMaterialTheme) -> Unit): View =
        ui.grid(CrownMaterialTheme.values().map { theme ->
            val tile = ui.column(8).apply {
                gravity = Gravity.CENTER
                minimumHeight = ui.dp(92)
                setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(8))
                contentDescription = str(theme.labelRes)
                addView(Sample(theme), LinearLayout.LayoutParams(ui.dp(60), ui.dp(46)))
                addView(ui.text(str(theme.labelRes), 12f, Tint.TEXT2).apply { gravity = Gravity.CENTER; maxLines = 1 })
            }
            ui.pressable(tile, 0x14FFFFFF, 24f, true) { onPick(theme) }
            val ground = tile.background as TintPressDrawable
            ui.keep { ground.chosen = current() == theme; tile.isSelected = ground.chosen }
            tile
        }, 3, 10)

    /** Which of the three corner shapes [element] is nearest to. */
    private fun cornersOf(element: Element): Int {
        val radius = element.getCrownStyle()?.radius ?: return -1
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

    /** A button in the look of [theme] over a bit of picture, without which the see-through ones look alike. */
    private inner class Sample(private val theme: CrownMaterialTheme) : View(context) {
        private val picture = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.defaultNormalTextColor
            textAlign = Paint.Align.CENTER
            textSize = 13 * resources.displayMetrics.scaledDensity
            isFakeBoldText = true
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            picture.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(0xFF2F6F8F.toInt(), 0xFF6E8F6A.toInt(), 0xFFC98A4B.toInt()), null, Shader.TileMode.CLAMP)
        }

        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 14 * d, 14 * d, picture)
            val side = height - 6 * d
            canvas.save()
            canvas.translate((width - side) / 2f, 3 * d)
            editor.surfaceRenderer.drawButtonSurface(canvas, side, side, 12 * d, 1.5f * d, d,
                theme.defaultNormalColor, theme.defaultPressedColor, theme.defaultBackgroundColor, 0f, theme)
            canvas.restore()
            canvas.drawText("A", width / 2f, height / 2f - (ink.ascent() + ink.descent()) / 2f, ink)
        }
    }

    private companion object {
        const val LEAST_SIZE = 40
        const val ICON = 48
        const val GAP = 4
        val CORNERS = listOf(R.string.crown_radius_sharp, R.string.crown_radius_pill, R.string.crown_radius_round)
        val MODES = listOf(
            Element.CROWN_CONTENT_MODE_TEXT to R.string.crown_content_mode_text,
            Element.CROWN_CONTENT_MODE_ICON to R.string.crown_content_mode_icon,
            Element.CROWN_CONTENT_MODE_ICON_TEXT to R.string.crown_content_mode_icon_text,
        )
    }
}
