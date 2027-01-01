/*
 * Drawn after ui-prototype/build/src/DeckPanel.html. It takes the place of Moonlight V+'s PageSuperMenu and
 * PageConfig pages (https://github.com/qiin2333/moonlight-vplus, GPL-3.0); the profile list's animations and
 * the two-finger swipe to the other side come from Dalbit's versions of those.
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.widget.doAfterTextChanged
import com.limelight.ui.status.Notice
import com.limelight.Game
import com.limelight.R
import com.limelight.binding.input.advance_setting.config.PageConfigController
import com.limelight.binding.input.advance_setting.element.CrownTemplateBundles
import com.limelight.binding.input.advance_setting.element.EditPrompts
import com.limelight.binding.input.advance_setting.superpage.SuperPageLayout
import com.limelight.binding.input.advance_setting.superpage.SuperPagesController.BoxPosition
import com.limelight.ui.tint.Dock
import com.limelight.ui.tint.Tint
import com.limelight.ui.tint.TintAction
import com.limelight.ui.tint.TintDrawable
import com.limelight.ui.tint.TintGround
import com.limelight.ui.tint.TintPage
import com.limelight.ui.tint.TintPress
import com.limelight.ui.tint.TintRow
import com.limelight.ui.tint.TintSegments
import com.limelight.ui.tint.TintUi
import com.limelight.ui.tint.TintWindow
import com.limelight.ui.tint.tintSlider
import kotlin.math.abs

/**
 * The Control Deck panel at the side of the stream: the profile in use, quick switches and the way into
 * the layout editor, with a second page for the profiles and their touch and vibration settings.
 * The editor's own pages stay in SuperPagesController.
 */
class DeckPanel(private val context: Context, private val manager: ControllerManager) {
    /** Null in the offline layout editor, which has no panel. */
    private val game = context as? Game
    private val pages = manager.superPagesController!!
    private val config get() = manager.pageConfigController!!
    private val handler = Handler(Looper.getMainLooper())

    private var window: TintWindow? = null
    private val prompts = EditPrompts(context)
    private var again: () -> Unit = {}
    private var section = 0

    /** A profile just deleted, and the list as it was, so its row can go away visibly. */
    private var leaving: Long? = null
    private var listBefore: List<CrownConfigChoice>? = null
    /** Keeps preview buttons visible across closing the panel and entering the layout editor. */
    private var enteringEdit = false
    private var dismissing = false

    val isOpen: Boolean get() = window?.isOpen == true

    init {
        waitForBack()
    }

    /** Closes the editor's page; from here Back brings up this panel, while Back belongs to Control Deck. */
    fun waitForBack() {
        pages.openNewPage(pages.pageNull)
        pages.pageNull.setPageReturnListener(object : SuperPageLayout.ReturnListener {
            override fun returnCallBack() = show()
        })
    }

    fun show() {
        if (game != null) main()
    }

    /** At once, for when the stream goes away. */
    fun dismiss() {
        dismissing = true
        enteringEdit = false
        prompts.dismiss()
        window?.dismiss()
        dismissing = false
    }

    private fun str(id: Int, vararg args: Any): String = context.getString(id, *args)
    private fun matchWidth() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    private fun weighted() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun window(): TintWindow = window ?: TintWindow(context).also {
        window = it
        it.setOnDismissListener { onOpen(false) }
    }

    private fun present(name: String, onBack: (() -> Unit)?, content: (TintUi) -> View) {
        val left = pages.boxPosition == BoxPosition.Left
        window().present(TintPage(if (left) TintGround.LEFT else TintGround.RIGHT, onBack?.let { Runnable(it) }, name = name) { ui ->
            val sheet = ui.heightDp > ui.widthDp
            val side = SideSwipe(ui.context, ui.dp(28), sheet, ::move)
            side.addView(content(ui))
            val edge = ui.dp(if (ui.compact) 16 else 28)
            val ends = ui.dp(if (ui.compact) 12 else 24)
            if (sheet) {
                side.maxHeightPx = ui.dp(ui.heightDp * SHEET_SHARE)
                side.layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    if (left) Gravity.TOP else Gravity.BOTTOM
                ).apply {
                    setMargins(edge, if (left) ends else 0, edge, if (left) 0 else ends)
                }
            } else {
                side.layoutParams = FrameLayout.LayoutParams(
                    minOf(ui.dp(WIDTH), ui.dp(ui.widthDp) - 2 * edge),
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    if (left) Gravity.LEFT else Gravity.RIGHT
                ).apply {
                    setMargins(edge, ends, edge, ends)
                }
            }
            side
        })
        onOpen(true)
    }

    private fun onOpen(open: Boolean) {
        val previewing = open || manager.elementController?.isEditing() == true || enteringEdit
        // Preview the buttons while the panel or editor is open even when Control Deck is off
        if (game != null && !game.isCrownFeatureEnabled) {
            val animate = !dismissing && !game.isFinishing && !game.isDestroyed
            if (previewing) manager.show(animate) else manager.hide(animate)
        }
        manager.elementController?.updateDeckVeil()
        // The layout editor may have begun while this was closing; it keeps them away
        game?.hideStreamButtons(previewing)
    }

    /** Two fingers swept sideways: the panel goes to that side of the screen. */
    private fun move(toLeft: Boolean) {
        val to = if (toLeft) BoxPosition.Left else BoxPosition.Right
        if (pages.boxPosition == to) return
        pages.setPosition(to)
        again()
    }

    // --- The first page ---

    private fun main() {
        again = ::main
        present("deck", null) { ui ->
            val gap = if (ui.compact) 10 else 14
            val name = config.getCurrentConfigName()
            val body = ui.column(gap)
            body.addView(profileCard(ui, name))
            body.addView(section(ui, str(R.string.crown_menu_quick_controls)))
            body.addView(ui.card(listOf(
                TintRow(str(R.string.crown_menu_touch_input)).apply {
                    icon = R.drawable.gl_ic_hand
                    detail = str(R.string.crown_menu_touch_input_summary)
                    switchOn = config.isTouchEnabled()
                    onSwitch = { config.setTouchEnabled(it) }
                },
                TintRow(str(R.string.crown_menu_vibration)).apply {
                    icon = R.drawable.gl_ic_phone
                    detail = str(R.string.crown_menu_vibration_summary)
                    switchOn = config.isVibrationEnabled()
                    onSwitch = { config.setVibrationEnabled(it) }
                },
                TintRow(str(R.string.crown_menu_exit_crown)).apply {
                    icon = R.drawable.gl_ic_back
                    caption = str(R.string.deck_back_off_hint)
                    switchOn = game!!.isBackOpensDeckPanel()
                    onSwitch = { game.setBackOpensDeckPanel(it, false) }
                },
            ), false))
            body.addView(ui.card(listOf(TintRow(str(R.string.layout_page_super_menu_text_899a4)).apply {
                icon = R.drawable.gl_ic_gear
                caption = str(R.string.crown_menu_settings_summary)
                chevron = true
                onClick = { settings(TOUCH) }
            }), false))

            ui.column(gap).apply {
                addView(ui.line(12).apply {
                    addView(FrameLayout(ui.context).apply {
                        background = TintDrawable.card(ui.context, 14f, Tint.FILL2)
                        addView(ui.icon(R.drawable.gl_ic_gamepad, 20), FrameLayout.LayoutParams(ui.dp(20), ui.dp(20), Gravity.CENTER))
                    }, LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)))
                    addView(ui.column().apply {
                        addView(Dock.onPicture(ui.text(str(R.string.game_menu_crown_function), 19f, bold = true), ui))
                        addView(Dock.onPicture(ui.text(str(R.string.crown_menu_profile_summary, name, config.getCurrentElementCount()),
                            12f, Tint.TEXT2), ui).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
                    }, weighted())
                    addView(ui.roundButton(R.drawable.gl_ic_x, str(R.string.deck_close_panel)) { window().close() })
                })
                val scrollH = if (ui.heightDp > ui.widthDp) ViewGroup.LayoutParams.WRAP_CONTENT else 0
                addView(ui.scroll(body), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, scrollH, 1f))
                addView(ui.line(10).apply {
                    val enabled = game!!.isCrownFeatureEnabled
                    addView(ui.button(TintAction(str(R.string.crown_menu_edit_layout), TintAction.Style.ACCENT, R.drawable.gl_ic_edit) {
                        enteringEdit = true
                        window().close(::edit)
                    }, wideDp = TintPress.TIGHT), weighted())
                    addView(ui.roundButton(R.drawable.gl_ic_power,
                        str(if (enabled) R.string.deck_turn_off else R.string.deck_turn_on),
                        if (enabled) 0x24FFFFFF else 0x5230D158, 52) {
                        if (enabled) window().close { game.setCrownFeatureEnabled(false) }
                        else { game.setCrownFeatureEnabled(true); main() }
                    })
                })
            }
        }
    }

    private fun profileCard(ui: TintUi, name: String): View = ui.line(14).apply {
        background = TintDrawable.card(ui.context, 26f)
        val pad = ui.dp(if (ui.compact) 10 else 14)
        setPadding(pad, pad, pad, pad)
        val size = ui.dp(if (ui.compact) 52 else 64)
        addView(CrownThumbnailView(ui.context).apply { bind(config.currentPreview()) }, LinearLayout.LayoutParams(size, size))
        addView(ui.column().apply {
            addView(ui.text(str(R.string.crown_menu_current_profile), 12f, Tint.TEXT3))
            addView(ui.text(name, 18f, bold = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        }, weighted())
        val change = ui.pressable(ui.line(6).apply {
            gravity = Gravity.CENTER
            minimumHeight = ui.dp(48)
            setPadding(ui.dp(16), 0, ui.dp(16), 0)
            addView(ui.icon(R.drawable.gl_ic_swap, 16))
            addView(ui.text(str(R.string.crown_menu_change_profile), 15f))
        }, Tint.FILL2, -1f, true, wideDp = TintPress.TIGHT) { settings(PROFILES) }
        addView(change)
        ui.firstFocus = change
    }

    private fun section(ui: TintUi, label: String): View = Dock.onPicture(ui.text(label, 13f, Tint.TEXT2, bold = true), ui).apply {
        setPadding(ui.dp(6), ui.dp(2), ui.dp(6), 0)
    }

    private fun edit() {
        enteringEdit = false
        if (game != null && !game.isCrownFeatureEnabled) manager.show()
        manager.elementController?.enterEditMode()
        handler.post { if (pages.pageNow === pages.pageNull) pages.returnOperation() }
    }

    // --- Profiles, touch and vibration ---

    private fun settings(at: Int = section) {
        section = at
        again = { settings() }
        present("deck settings", ::main) { ui ->
            val body = ui.column(if (ui.compact) 10 else 14)
            val scroll = ui.scroll(body)
            val bar = TintSegments(ui.context, listOf(str(R.string.page_config_section_profile),
                str(R.string.crown_config_segment_touch), str(R.string.crown_config_segment_feedback)), section, true) {
                section = it
                fill(ui, body)
                scroll.scrollTo(0, 0)
                body.alpha = 0f
                body.animate().alpha(1f).setDuration(160).start()
            }
            fill(ui, body)
            ui.firstFocus = bar.selectedView
            ui.column(if (ui.compact) 10 else 14).apply {
                addView(ui.header(str(R.string.layout_page_super_menu_text_899a4), str(R.string.game_menu_crown_function), ::main))
                addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48)))
                val scrollH = if (ui.heightDp > ui.widthDp) ViewGroup.LayoutParams.WRAP_CONTENT else 0
                addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, scrollH, 1f))
            }
        }
    }

    private fun fill(ui: TintUi, body: LinearLayout) {
        body.removeAllViews()
        when (section) {
            PROFILES -> profiles(ui, body)
            TOUCH -> touch(ui, body)
            else -> body.addView(ui.card(listOf(
                TintRow(str(R.string.layout_page_config_text_cd2c1)).apply {
                    detail = str(R.string.crown_cfg_game_vibration_summary)
                    switchOn = config.isGameVibrationEnabled()
                    onSwitch = { config.setGameVibrationEnabled(it) }
                },
                TintRow(str(R.string.layout_page_config_text_f4651)).apply {
                    detail = str(R.string.crown_cfg_button_vibration_summary)
                    switchOn = config.isButtonVibrationEnabled()
                    onSwitch = { config.setButtonVibrationEnabled(it) }
                },
            ), false))
        }
    }

    private fun profiles(ui: TintUi, body: LinearLayout) {
        val choices = listBefore ?: config.profiles()
        listBefore = null
        body.addView(section(ui, str(R.string.crown_profile_count, choices.size)))
        val card = ui.card(choices.map { choice ->
            TintRow(choice.name).apply {
                radio = choice.isCurrent
                caption = str(R.string.crown_store_detail_element_count, choice.elementCount)
                lead = CrownThumbnailView(ui.context).apply {
                    bind(choice.preview)
                    layoutParams = LinearLayout.LayoutParams(ui.dp(36), ui.dp(36))
                }
                if (choice.configId != 0L) {
                    end = ui.roundButton(R.drawable.gl_ic_more_v, str(R.string.crown_profile_more, choice.name), 0) { profile(choice) }
                }
                onClick = {
                    if (!choice.isCurrent) {
                        config.switchDirectlyToConfig(choice.configId)
                        fill(ui, body)
                        ui.firstFocus?.let { if (!it.isInTouchMode) it.requestFocus() }
                    }
                }
            }
        }, false) as ViewGroup
        body.addView(card)
        body.addView(ui.button(TintAction(str(R.string.crown_profile_new), TintAction.Style.PLAIN, R.drawable.gl_ic_plus) {
            newProfile()
        }, wideDp = TintPress.TIGHT), matchWidth())
        body.addView(ui.note(str(R.string.crown_profile_list_hint)))

        fun row(id: Long) = choices.indexOfFirst { it.configId == id }.takeIf { it >= 0 }?.let { card.getChildAt(it) }
        leaving?.let { id -> row(id)?.let { fadeOut(it) { fill(ui, body) } } }
        leaving = null
    }

    private fun touch(ui: TintUi, body: LinearLayout) {
        var multiTouch: View? = null
        fun show(trackpad: Boolean) { multiTouch?.visibility = if (trackpad) View.GONE else View.VISIBLE }
        val card = ui.card(listOf(
            TintRow(str(R.string.layout_page_config_text_83a23)).apply {
                detail = str(R.string.crown_cfg_touch_summary)
                switchOn = config.isTouchEnabled()
                onSwitch = { config.setTouchEnabled(it) }
            },
            TintRow(str(R.string.layout_page_config_text_f4b7c)).apply {
                detail = str(R.string.crown_cfg_trackpad_summary)
                switchOn = config.isTrackpad()
                onSwitch = { config.setTrackpad(it); show(it) }
            },
            TintRow(str(R.string.layout_page_config_text_8ea81)).apply {
                detail = str(R.string.crown_cfg_multitouch_summary)
                switchOn = config.isMultiTouch()
                onSwitch = { config.setMultiTouch(it) }
            },
        ), false) as ViewGroup
        multiTouch = card.getChildAt(2)
        show(config.isTrackpad())
        body.addView(card)
        body.addView(parameter(ui, str(R.string.apptext_pg_config_835d4), config.pointerSpeed))
        body.addView(parameter(ui, str(R.string.apptext_pg_config_3f729), config.wheelSpeed))
    }

    /** A number the profile may bring along: a switch for whether it does, and the number. */
    private fun parameter(ui: TintUi, label: String, parameter: PageConfigController.Parameter): View {
        val card = ui.column(4)
        card.background = TintDrawable.card(ui.context, 26f)
        val pad = ui.dp(6)
        card.setPadding(pad, pad, pad, pad)

        val number = ui.text(parameter.value.toString(), 16f, bold = true)
        lateinit var slider: android.widget.SeekBar
        fun set(value: Int) {
            val v = value.coerceIn(1, parameter.max)
            slider.progress = v - 1
            number.text = v.toString()
            parameter.value = v
        }
        slider = tintSlider(ui.context, parameter.max - 1, parameter.value - 1, onRest = { parameter.value = it + 1 }) {
            number.text = (it + 1).toString()
        }
        slider.contentDescription = label
        val controls = ui.column().apply {
            setPadding(ui.dp(6), 0, ui.dp(6), ui.dp(4))
            addView(ui.line().apply {
                addView(ui.text("1 – ${parameter.max}", 13f, Tint.TEXT3).apply { setPadding(ui.dp(if (ui.compact) 6 else 12), 0, 0, 0) }, weighted())
                addView(ui.pressable(number.apply {
                    // Ends where the switch above it does
                    gravity = Gravity.CENTER_VERTICAL or Gravity.RIGHT
                    minimumHeight = ui.dp(48)
                    minimumWidth = ui.dp(48)
                    setPadding(ui.dp(12), 0, ui.dp(if (ui.compact) 4 else 8), 0)
                }, 0, -1f, false) { prompts.number(label, 1..parameter.max, parameter.value, ::set) })
            })
            addView(ui.line(2).apply {
                addView(ui.roundButton(R.drawable.gl_ic_minus, str(R.string.deck_less, label), 0) { set(parameter.value - 1) })
                addView(slider, weighted())
                addView(ui.roundButton(R.drawable.gl_ic_plus, str(R.string.deck_more, label), 0) { set(parameter.value + 1) })
            })
        }
        card.addView(ui.row(TintRow(label).apply {
            caption = str(R.string.deck_parameter_hint)
            switchOn = parameter.applies
            onSwitch = { parameter.applies = it; ui.usable(controls, it) }
        }))
        ui.usable(controls, parameter.applies)
        card.addView(controls, matchWidth())
        return card
    }

    // --- One profile ---

    private fun profile(choice: CrownConfigChoice) {
        again = { profile(choice) }
        present("deck profile", { settings() }) { ui ->
            ui.column(if (ui.compact) 10 else 14).apply {
                addView(ui.header(choice.name, str(R.string.layout_page_super_menu_text_899a4)) { settings() })
                addView(ui.card(listOf(
                    TintRow(str(R.string.deck_profile_rename)).apply {
                        icon = R.drawable.gl_ic_edit
                        onClick = { askName(choice.configId, choice.name) }
                    },
                    TintRow(str(R.string.deck_profile_delete)).apply {
                        icon = R.drawable.gl_ic_trash
                        ink = Tint.DANGER_TEXT
                        onClick = { askDelete(choice) }
                    },
                ), false))
            }
        }
    }

    private fun askDelete(choice: CrownConfigChoice) {
        window().present(TintPage(TintGround.SCRIM, { profile(choice) }) { ui ->
            ui.question(R.drawable.gl_ic_trash, Tint.DANGER_TEXT, Tint.DANGER_MARK, str(R.string.deck_profile_delete_title),
                str(R.string.deck_profile_delete_message, choice.name), listOf(
                    TintAction(str(R.string.action_delete), TintAction.Style.DANGER) {
                        listBefore = config.profiles()
                        leaving = choice.configId
                        config.deleteProfile(choice.configId)
                        settings(PROFILES)
                    },
                    TintAction(str(R.string.cancel), TintAction.Style.GHOST) { profile(choice) },
                ))
        })
    }

    /** A name and what the profile begins with; then it is the current one, open in the editor. */
    private fun newProfile() {
        val profiles = config.profiles()
        val default = profiles.first { it.configId == 0L }
        val suggested = PageConfigController.freeName(context, profiles.map { it.name })
        val sets = CrownTemplateBundles.BundleType.entries
        val starts = listOf(str(R.string.deck_profile_start_empty), str(R.string.deck_profile_start_copy, default.name)) +
            sets.map { str(it.shortRes) }
        var name = ""
        // The copy, as in the list of profiles outside the stream
        var start = 1
        val back = { settings(PROFILES) }
        fun make() {
            if (!config.createProfile(name.trim().ifEmpty { suggested }, if (start == 1) 0L else null)) {
                Notice.failed(context, str(R.string.config_save_failed))
                return
            }
            enteringEdit = true
            window?.close {
                edit()
                sets.getOrNull(start - 2)?.let { manager.elementController?.beginWithBundle(it) }
            }
        }
        window().present(TintPage(TintGround.DEEP, back) { ui ->
            val label = ui.section(str(R.string.deck_profile_name))
            val field = ui.field().apply {
                hint = str(R.string.deck_profile_name_hint, suggested)
                contentDescription = str(R.string.deck_profile_name)
                imeOptions = imeOptions or EditorInfo.IME_FLAG_NO_EXTRACT_UI
                filters = arrayOf(InputFilter.LengthFilter(PageConfigController.NAME_LIMIT))
                setText(name)
                doAfterTextChanged { name = it.toString() }
            }
            val choices = ui.column(if (ui.compact) 8 else 12)
            fun fill() {
                choices.removeAllViews()
                val rows = starts.mapIndexed { i, text ->
                    TintRow(text).apply {
                        radio = i == start
                        if (i == 1) value = str(R.string.crown_store_detail_element_count, default.elementCount)
                        onClick = {
                            start = i
                            fill()
                            if (!choices.isInTouchMode) ui.firstFocus?.requestFocus()
                        }
                    }
                }
                val cards = listOf(rows.take(2), rows.drop(2)).map { ui.card(it, ui.widthDp >= 600f) as ViewGroup }
                choices.addView(ui.section(str(R.string.deck_profile_start)))
                choices.addView(cards[0], matchWidth())
                choices.addView(ui.section(str(R.string.crown_edit_section_bundles)))
                choices.addView(cards[1], matchWidth())
                val at = if (start < 2) start else start - 2
                val card = cards[if (start < 2) 0 else 1]
                val cardRows = if (start < 2) 2 else rows.size - 2
                ui.firstFocus = if (ui.widthDp >= 600f && cardRows > 1) (card.getChildAt(at / 2) as ViewGroup).getChildAt(at % 2) else card.getChildAt(at)
            }
            fill()
            val body = ui.column(if (ui.compact) 8 else 12).apply {
                addView(label)
                addView(field, matchWidth())
                addView(choices, matchWidth())
            }
            val header = ui.header(str(R.string.crown_profile_new), str(R.string.layout_page_super_menu_text_899a4), back)
            ui.panel(560, ui.column(if (ui.compact) 10 else 14).apply {
                addView(header)
                addView(ui.scroll(body), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(ui.line(10).apply {
                    addView(ui.button(TintAction(str(R.string.cancel), onClick = back)), weighted())
                    addView(ui.button(TintAction(str(R.string.deck_profile_make), TintAction.Style.ACCENT) { make() }), weighted())
                }, matchWidth())
                ui.clearForTyping(this, listOf(header, label, choices))
            })
        })
    }

    private fun askName(id: Long, now: String) = prompts.name(str(R.string.crown_profile_rename), now, PageConfigController.NAME_LIMIT) { name ->
        when {
            !config.isValidName(name) -> str(R.string.crown_profile_name_error)
            !config.renameProfile(id, name) -> str(R.string.config_save_failed)
            else -> {
                config.initConfig()
                settings(PROFILES)
                null
            }
        }
    }

    // --- A row that goes away; the card around it follows, since it wraps it ---

    private fun shrink(row: View, end: () -> Unit) {
        val full = row.layoutParams.height
        // A row's least height would hold the space open
        row.minimumHeight = 0
        ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 220
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                row.layoutParams.height = (full * it.animatedValue as Float).toInt()
                row.requestLayout()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = end()
            })
            start()
        }
    }

    private fun fadeOut(row: View, end: () -> Unit) {
        row.isEnabled = false
        row.animate().alpha(0f).setStartDelay(TintWindow.ENTER_MS / 2).setDuration(180).withEndAction {
            row.layoutParams.height = row.height
            shrink(row, end)
        }.start()
    }

    /** Holds the panel. A touch that misses its rows still counts as on it, and two fingers move it. */
    @SuppressLint("ViewConstructor")
    private class SideSwipe(
        context: Context,
        private val slop: Int,
        private val sheet: Boolean,
        private val onSwipe: (Boolean) -> Unit
    ) : FrameLayout(context) {
        var maxHeightPx = 0
        private var startX = 0f
        private var startY = 0f
        private var done = false

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val room = MeasureSpec.getSize(heightMeasureSpec)
            val spec = if (sheet && maxHeightPx in 1 until room) {
                MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST)
            } else {
                heightMeasureSpec
            }
            super.onMeasure(widthMeasureSpec, spec)
        }

        private fun swept(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> done = false
                MotionEvent.ACTION_POINTER_DOWN -> if (event.pointerCount == 2) {
                    startX = event.getX(1)
                    startY = event.getY(1)
                }
                MotionEvent.ACTION_MOVE -> if (event.pointerCount == 2 && !done) {
                    if (sheet && abs(event.getY(1) - startY) > slop) {
                        done = true
                        onSwipe(event.getY(1) < startY)
                    } else if (!sheet && abs(event.getX(1) - startX) > slop) {
                        done = true
                        onSwipe(event.getX(1) < startX)
                    }
                }
            }
            return done
        }

        override fun onInterceptTouchEvent(event: MotionEvent) = swept(event)

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            swept(event)
            return true
        }
    }

    private companion object {
        const val WIDTH = 364
        const val SHEET_SHARE = 0.54f
        const val PROFILES = 0
        const val TOUCH = 1
    }
}
