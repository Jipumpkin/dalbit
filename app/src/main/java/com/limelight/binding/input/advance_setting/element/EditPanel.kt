/*
 * Drawn after ui-prototype/build/src/Editor.html and src_p/Editor.html. It takes the place of Moonlight V+'s
 * page_edit.xml (https://github.com/qiin2333/moonlight-vplus, GPL-3.0) and does what that did.
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.element

import android.content.ContentValues
import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.limelight.Game
import com.limelight.R
import com.limelight.binding.input.advance_setting.superpage.DeckPage
import com.limelight.ui.tint.Dock
import com.limelight.ui.tint.Tint
import com.limelight.ui.tint.TintAction
import com.limelight.ui.tint.TintRow
import com.limelight.ui.tint.TintSegments
import com.limelight.ui.tint.TintUi
import com.limelight.ui.tint.tintSlider

/** The layout editor's panel: categorized controls to add, ready-made sets, and canvas behavior options. */
class EditPanel(private val context: Context, private val editor: ElementController) {
    val page = DeckPage(context, ::build)
    private var activeTab = 0

    private data class KindItem(
        val label: Int,
        val caption: Int,
        val icon: Int,
        val info: () -> ContentValues,
    )

    private data class KindCategory(
        val title: Int,
        val items: List<KindItem>,
    )

    private fun str(id: Int, vararg args: Any): String = context.getString(id, *args)
    private fun matchWidth() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun build(ui: TintUi, wide: Boolean): View {
        val gap = if (ui.compact) 10 else 14
        val canvas = ui.column(gap).apply {
            if (wide) addView(ui.section(str(R.string.crown_edit_section_canvas)))
            addView(switches(ui))
        }
        val adding = ui.column(gap).apply {
            addView(ui.section(str(R.string.crown_edit_section_bundles)))
            addView(ui.grid(CrownTemplateBundles.BundleType.entries.map { type ->
                ui.tile(str(type.shortRes), R.drawable.gl_ic_plus, str(type.labelRes)) { editor.applyTemplateBundle(type) }
            }, minOf(2, CrownTemplateBundles.BundleType.entries.size).coerceAtLeast(1)))
            for (category in categories()) {
                addView(ui.section(str(category.title)))
                addView(ui.card(category.items.map { item ->
                    TintRow(str(item.label)).apply {
                        icon = item.icon
                        caption = str(item.caption)
                        onClick = { editor.addFromTemplate(item.info()) }
                    }
                }, twoColumns = false))
            }
            addView(ui.button(TintAction(str(R.string.layout_page_edit_text_b8a5e), TintAction.Style.PLAIN) {
                editor.closeEditModeAndPanel()
            }), matchWidth().apply { topMargin = ui.dp(4) })
        }

        if (wide) {
            val body = ui.line(20).apply {
                gravity = Gravity.TOP
                for (half in listOf(canvas, adding)) {
                    addView(half, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                }
            }
            return ui.column(gap).apply {
                addView(header(ui))
                addView(ui.scroll(body), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
        }

        val addWrap = ui.scroll(adding)
        val canvasWrap = ui.scroll(canvas)
        val tabs = TintSegments(
            context,
            listOf(str(R.string.deck_edit_add), str(R.string.crown_edit_section_canvas)),
            activeTab,
            true
        ) { selected ->
            activeTab = selected
            addWrap.visibility = if (selected == 0) View.VISIBLE else View.GONE
            canvasWrap.visibility = if (selected == 1) View.VISIBLE else View.GONE
        }
        addWrap.visibility = if (activeTab == 0) View.VISIBLE else View.GONE
        canvasWrap.visibility = if (activeTab == 1) View.VISIBLE else View.GONE
        return ui.column(gap).apply {
            addView(header(ui))
            addView(tabs, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48)))
            addView(addWrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(canvasWrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun header(ui: TintUi): View = ui.line(12).apply {
        val back = ui.roundButton(R.drawable.gl_ic_back, str(if (context is Game) R.string.deck_edit_back else R.string.crown_back)) {
            editor.finishEditModeFromToolbar()
        }
        addView(back)
        addView(ui.column().apply {
            addView(Dock.onPicture(ui.text(str(R.string.game_menu_edit_mode), 19f, bold = true), ui))
            addView(Dock.onPicture(ui.text(str(R.string.deck_edit_hint), 12f, Tint.TEXT2), ui).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            })
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(ui.roundButton(R.drawable.gl_ic_x, str(R.string.deck_edit_close)) { editor.toggleAddDrawer() })
    }

    private fun switches(ui: TintUi): View {
        val card = ui.card(listOf(
            TintRow(str(R.string.layout_page_edit_text_e8341)).apply {
                caption = str(R.string.deck_edit_hold_hint)
                switchState = { editor.isDragEditEnabled() }
                onSwitch = { editor.setDragEditEnabled(it) }
            },
            TintRow(str(R.string.crown_alignment_snap_switch)).apply {
                caption = str(R.string.deck_edit_snap_hint)
                switchState = { editor.isAlignmentSnapEnabled() }
                onSwitch = { editor.setAlignmentSnapEnabled(it) }
            },
            TintRow(str(R.string.crown_safe_area_switch)).apply {
                caption = str(R.string.deck_edit_safe_hint)
                switchState = { editor.isSafeAreaEnabled() }
                onSwitch = { editor.setSafeAreaEnabled(it) }
            },
            TintRow(str(R.string.crown_idle_fade_switch)).apply {
                caption = str(R.string.deck_edit_fade_hint)
                detail = str(R.string.crown_idle_fade_summary)
                switchState = { editor.isIdleFadeEnabled() }
                onSwitch = { editor.setIdleFadeEnabled(it) }
            },
            TintRow(str(R.string.deck_edit_grid)).apply {
                caption = str(R.string.deck_edit_grid_hint)
                switchState = { editor.gridOn }
                onSwitch = { editor.switchGrid(it) }
            },
        ), false) as LinearLayout
        card.addView(gridSpacing(ui))
        return card
    }

    /** How wide the grid is, under the switch for it. */
    private fun gridSpacing(ui: TintUi): View = ui.column().apply {
        setPadding(ui.dp(if (ui.compact) 12 else 18), 0, ui.dp(if (ui.compact) 10 else 14), ui.dp(2))
        val value: TextView = ui.text("", 13f, Tint.TEXT3)
        lateinit var bar: SeekBar
        lateinit var reset: View
        fun show() {
            val px = editor.gridSpacing
            value.text = str(R.string.deck_edit_grid_px, px)
            // A keyboard or gamepad on the button doesn't get lost with it
            if (px == ElementController.GRID_DEFAULT && reset.isFocused) bar.requestFocus()
            ui.usable(this, editor.gridOn)
            if (editor.gridOn) ui.usable(reset, px != ElementController.GRID_DEFAULT) else reset.alpha = 1f
        }
        bar = tintSlider(context, ElementController.GRID_MAX - ElementController.GRID_MIN, editor.gridSpacing - ElementController.GRID_MIN,
            onRest = { editor.saveGridSpacing() }) {
            editor.gridSpacing = ElementController.GRID_MIN + it
            show()
        }
        bar.keyProgressIncrement = 1
        bar.contentDescription = str(R.string.deck_edit_grid_gap)
        reset = ui.roundButton(R.drawable.gl_ic_reset, str(R.string.deck_edit_grid_reset), 0) {
            editor.gridSpacing = ElementController.GRID_DEFAULT
            editor.saveGridSpacing()
            bar.progress = ElementController.GRID_DEFAULT - ElementController.GRID_MIN
            show()
        }
        addView(ui.line(4).apply {
            addView(ui.text(str(R.string.deck_edit_grid_gap), 14f), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(value)
            addView(reset)
        })
        addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48)))
        ui.keep(::show)
    }

    private fun categories(): List<KindCategory> = listOf(
        KindCategory(
            R.string.deck_cat_buttons,
            listOf(
                KindItem(R.string.deck_add_button, R.string.deck_add_button_desc, R.drawable.gl_ic_key) { DigitalCommonButton.getInitialInfo() },
                KindItem(R.string.deck_add_toggle, R.string.deck_add_toggle_desc, R.drawable.gl_ic_sliders) { DigitalSwitchButton.getInitialInfo() },
                KindItem(R.string.deck_add_combo, R.string.deck_add_combo_desc, R.drawable.gl_ic_layers) { DigitalCombineButton.getInitialInfo(context) },
            )
        ),
        KindCategory(
            R.string.deck_cat_sticks,
            listOf(
                KindItem(R.string.deck_add_stick, R.string.deck_add_stick_desc, R.drawable.gl_ic_gamepad) { AnalogStick.getInitialInfo() },
                KindItem(R.string.deck_add_hidden_stick, R.string.deck_add_hidden_stick_desc, R.drawable.gl_ic_eye_off) { InvisibleAnalogStick.getInitialInfo() },
                KindItem(R.string.deck_add_trackpad, R.string.deck_add_stick_trackpad_desc, R.drawable.gl_ic_hand) {
                    DigitalMovableButton.getInitialInfo(DigitalMovableButton.MODE_TRACKPAD, DigitalMovableButton.OUTPUT_RIGHT_STICK)
                },
                KindItem(R.string.deck_add_pad, R.string.deck_add_pad_desc, R.drawable.gl_ic_move) { DigitalPad.getInitialInfo() },
            )
        ),
        KindCategory(
            R.string.deck_cat_touch,
            listOf(
                KindItem(R.string.deck_add_aim, R.string.deck_add_aim_desc, R.drawable.gl_ic_cursor) { DigitalMovableButton.getInitialInfo(DigitalMovableButton.MODE_AIM) },
                KindItem(R.string.deck_add_trackpad, R.string.deck_add_trackpad_desc, R.drawable.gl_ic_hand) { DigitalMovableButton.getInitialInfo(DigitalMovableButton.MODE_TRACKPAD) },
                KindItem(R.string.deck_add_touch_view, R.string.deck_add_touch_view_desc, R.drawable.gl_ic_mouse) { DigitalMovableButton.getInitialInfo(DigitalMovableButton.MODE_TOUCH_VIEW) },
            )
        ),
        KindCategory(
            R.string.deck_cat_menus,
            listOf(
                KindItem(R.string.deck_add_circle_menu, R.string.deck_add_circle_menu_desc, R.drawable.gl_ic_refresh) {
                    WheelPad.getInitialInfo(WheelPadGeometry.WheelShape.CIRCLE, WheelPadGeometry.WheelInteraction.HOLD)
                },
                KindItem(R.string.deck_add_square_menu, R.string.deck_add_square_menu_desc, R.drawable.gl_ic_grid) {
                    WheelPad.getInitialInfo(WheelPadGeometry.WheelShape.SQUARE4, WheelPadGeometry.WheelInteraction.HOLD)
                },
            )
        ),
        KindCategory(
            R.string.deck_cat_tools,
            listOf(
                KindItem(R.string.deck_add_group, R.string.deck_add_group_desc, R.drawable.gl_ic_layers) { GroupButton.getInitialInfo() },
                KindItem(R.string.deck_add_info, R.string.deck_add_info_desc, R.drawable.gl_ic_chart) { SimplifyPerformance.getInitialInfo(context) },
            )
        ),
    )
}
