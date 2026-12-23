package com.limelight.binding.input.advance_setting

import android.content.Context
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.limelight.R
import com.limelight.binding.input.advance_setting.config.PageConfigController
import com.limelight.ui.tint.Tint
import com.limelight.ui.tint.TintAction
import com.limelight.ui.tint.TintGround
import com.limelight.ui.tint.TintPage
import com.limelight.ui.tint.TintRow
import com.limelight.ui.tint.TintSegments
import com.limelight.ui.tint.TintUi
import com.limelight.ui.tint.TintWindow
import com.limelight.ui.tint.setTextSizeUpTo
import kotlin.math.roundToInt

/** What a button of the layout can send, in a window over the editor, and what it is called. */
class KeyPicker(private val context: Context, private val controllerManager: ControllerManager) {
    private var window: TintWindow? = null
    private var lastTab = KEYBOARD
    private var current: String? = null
    private var onPick: (value: String, name: String) -> Unit = { _, _ -> }

    private fun str(id: Int, vararg args: Any): String = context.getString(id, *args)

    private fun window(): TintWindow = window ?: TintWindow(context).also { window = it }

    /** [now]: the key it sends so far. [onPick] gets the new one and what to write on the button. */
    fun pick(now: String?, onPick: (value: String, name: String) -> Unit) {
        current = now?.takeUnless { it.isEmpty() || it == DeckKeys.NONE }
        this.onPick = onPick
        val value = current
        if (value != null) lastTab = when {
            DeckKeys.isKeyboard(value) -> KEYBOARD
            DeckKeys.isMouse(value) -> MOUSE
            DeckKeys.isGamepad(value) -> GAMEPAD
            else -> ACTIONS
        }
        keys()
    }

    fun dismiss() {
        window?.dismiss()
    }

    /** What to write on a button that sends [value], and what to call it in its settings. */
    fun name(value: String?): String {
        if (value.isNullOrEmpty() || value == DeckKeys.NONE) return str(R.string.empty_value)
        if (value.startsWith(DirectConfigAction.PREFIX)) return profileName(value)
        return DeckKeys.all[value]?.let(::label) ?: value
    }

    private fun profileName(value: String): String {
        val id = DirectConfigAction.parse(value)
        val database = controllerManager.superConfigDatabaseHelper!!
        val name = id?.takeIf { it in database.queryAllConfigIds() }?.let {
            database.queryConfigAttribute(it, PageConfigController.COLUMN_STRING_CONFIG_NAME, null) as? String
        }
        return when {
            name == null -> str(R.string.crown_direct_config_unavailable)
            id == controllerManager.pageConfigController!!.currentConfigId -> str(R.string.crown_direct_config_self)
            else -> str(R.string.crown_direct_config_target, PageConfigController.displayName(context, name))
        }
    }

    private fun label(key: DeckKeys.Key) = if (key.labelId != 0) str(key.labelId) else key.label

    private fun take(value: String) {
        val then = onPick
        val name = name(value)
        window?.close { then(value, name) }
    }

    // --- The window ---

    private fun keys() = window().present(TintPage(TintGround.DEEP, name = "keys") { ui ->
        val tabs = listOf(R.string.crown_device_keyboard, R.string.crown_device_mouse, R.string.crown_device_gamepad, R.string.crown_device_actions)
        val body = FrameLayout(context)
        // The same height for every tab, so that they stay under the finger
        val room = ui.heightDp - if (ui.compact) 172f else 216f
        body.minimumHeight = ui.dp(minOf(room, when {
            ui.widthDp >= WIDE_BOARD -> WIDE_HEIGHT
            ui.widthDp >= BOARD -> HEIGHT
            else -> room
        }))
        val bar = TintSegments(context, tabs.map(::str), lastTab, true) {
            lastTab = it
            fill(ui, body)
        }
        fill(ui, body)
        val content = ui.column(if (ui.compact) 10 else 14)
        val header = ui.header(str(R.string.crown_device_title), null, null) as LinearLayout
        header.addView(ui.button(TintAction(str(R.string.deck_keys_none),
            if (current == null) TintAction.Style.ACCENT else TintAction.Style.PLAIN) { take(DeckKeys.NONE) }), header.childCount - 1)
        content.addView(header)
        content.addView(bar, LinearLayout.LayoutParams(minOf(ui.dp(560), ui.dp(ui.widthDp) - ui.dp(96)), ui.dp(48)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        content.addView(ui.scroll(body), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (ui.firstFocus == null) ui.firstFocus = bar.selectedView
        ui.panel(if (ui.widthDp >= WIDE_BOARD) 1400 else 960, content)
    })

    private fun fill(ui: TintUi, body: FrameLayout) {
        body.removeAllViews()
        (body.parent as? View)?.scrollTo(0, 0)
        var used: View? = null
        val board = ui.widthDp >= BOARD
        val make = { key: DeckKeys.Key -> keyView(ui, key).also { if (key.value == current && used == null) used = it } }
        val view = when (lastTab) {
            KEYBOARD -> when {
                // Where there is height to spare, the keys take it
                ui.widthDp >= WIDE_BOARD -> board(ui, DeckKeys.WIDE_UNITS, DeckKeys.wideKeyboard, make,
                    ((ui.heightDp - 216f).coerceAtMost(WIDE_HEIGHT) - 5 * GAP) / 6)
                board -> board(ui, DeckKeys.UNITS, DeckKeys.keyboard, make)
                else -> groups(ui, DeckKeys.keyboardGroups, 52, make)
            }
            MOUSE -> if (board) board(ui, DeckKeys.MOUSE_UNITS, DeckKeys.mouse, make, if (ui.heightDp >= 480f) 64f else 0f) else groups(ui, DeckKeys.mouseGroups, 132, make)
            GAMEPAD -> if (board) board(ui, DeckKeys.PAD_UNITS, DeckKeys.gamepad, make, if (ui.heightDp >= 480f) 56f else 0f) else groups(ui, DeckKeys.gamepadGroups, 76, make)
            else -> actions(ui) { used = it }
        }
        // A gamepad as wide as the keyboard would be all gaps
        val most = when (lastTab) {
            KEYBOARD -> null
            ACTIONS -> null
            else -> 780
        }?.let(ui::dp)?.takeIf { it < ui.dp(ui.widthDp) - ui.dp(92) }
        body.addView(view, FrameLayout.LayoutParams(most ?: ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            // Lists begin under the tabs, the boards lie in the middle
            if (board && lastTab != ACTIONS) Gravity.CENTER else Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        val at = used ?: return
        ui.firstFocus = at
        at.post { at.requestRectangleOnScreen(android.graphics.Rect(0, 0, at.width, at.height), true) }
    }

    private fun keyView(ui: TintUi, key: DeckKeys.Key): View {
        val said = if (key.longId != 0) str(key.longId) else label(key)
        val words: CharSequence = if (key.shifted == null) said else SpannableStringBuilder(said).append("  ").append(key.shifted).apply {
            setSpan(RelativeSizeSpan(0.85f), said.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(ForegroundColorSpan(Tint.TEXT2), said.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val on = key.value == current
        return ui.pressable(ui.text(words, 15f, bold = on).apply {
            gravity = Gravity.CENTER
            maxLines = 2
            // The keys stand as on a keyboard, which leaves them no room to grow
            setTextSizeUpTo(15f, 1.2f)
            minHeight = ui.dp(KEY)
            contentDescription = said
            isSelected = on
        }, if (on) Tint.ACCENT else Tint.FILL2, 14f, true) { take(key.value) }.apply {
            setPadding(ui.dp(2), 0, ui.dp(2), 0)
        }
    }

    private fun board(ui: TintUi, units: Float, keys: List<DeckKeys.At>, make: (DeckKeys.Key) -> View, high: Float = 0f): View =
        KeyBoard(context, units, ui.dp(maxOf(high, KEY.toFloat())), ui.dp(GAP)).apply { for (at in keys) addView(make(at.key), KeyBoard.Place(at)) }

    /** Keys under headings, as many side by side as fit at [least] dp each. */
    private fun groups(ui: TintUi, groups: List<Pair<Int, List<DeckKeys.Key>>>, least: Int, make: (DeckKeys.Key) -> View): View =
        ui.column(14).apply {
            val room = minOf(ui.widthDp - 56f, 916f)
            val columns = ((room + GAP) / (least + GAP)).toInt().coerceAtLeast(2)
            for ((title, keys) in groups) addView(ui.column(8).apply {
                if (title != 0) addView(heading(ui, str(title)))
                addView(ui.grid(keys.map(make), columns, GAP))
            })
        }

    private fun heading(ui: TintUi, words: String) = ui.text(words, 13f, Tint.TEXT2, bold = true).apply {
        setPadding(ui.dp(4), 0, 0, 0)
        if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    }

    private fun actions(ui: TintUi, onUsed: (View) -> Unit): View {
        // The groups beside each other, or under each other with two of their rows to a line, or with one
        val beside = ui.widthDp >= WIDE_BOARD
        val two = !beside && ui.widthDp >= 600f
        val all = if (beside) ui.line(16).apply { gravity = Gravity.TOP } else ui.column(14)
        for ((title, keys) in DeckKeys.actionGroups) all.addView(ui.column(8).apply {
            addView(heading(ui, str(title)))
            val rows = keys.map { key ->
                val direct = key.value == DeckKeys.TO_PROFILE
                val value = current
                val on = if (direct) value?.startsWith(DirectConfigAction.PREFIX) == true else key.value == value
                TintRow(label(key)).apply {
                    radio = on
                    if (key.longId != 0) caption = str(key.longId)
                    if (!direct) onClick = { take(key.value) } else {
                        chevron = true
                        if (on && value != null) caption = profileName(value)
                        enabled = controllerManager.pageConfigController!!.directSwitchTargetIds.isNotEmpty()
                        if (enabled) onClick = ::targets else caption = str(R.string.crown_direct_config_no_other)
                    }
                }
            }
            val card = ui.card(rows, two) as ViewGroup
            addView(card)
            rows.indexOfFirst { it.radio == true }.takeIf { it >= 0 }?.let { i ->
                onUsed(if (two && rows.size > 1) (card.getChildAt(i / 2) as ViewGroup).getChildAt(i % 2) else card.getChildAt(i))
            }
        }, if (beside) LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            else LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return all
    }

    /** Which profile a button goes to at once. */
    private fun targets() {
        val config = controllerManager.pageConfigController!!
        val choices = CrownConfigChoiceFactory.create(controllerManager.superConfigDatabaseHelper!!, config.directSwitchTargetIds, config.currentConfigId)
        val now = DirectConfigAction.parse(current)
        window().present(TintPage(TintGround.DEEP, ::keys) { ui ->
            ui.page(str(R.string.crown_direct_config_action), 460, str(R.string.crown_device_title), ::keys,
                profileCard(ui, choices, { it.configId == now }) { take(DirectConfigAction.encode(it.configId)) })
        })
    }

    companion object {
        private const val KEYBOARD = 0
        private const val MOUSE = 1
        private const val GAMEPAD = 2
        private const val ACTIONS = 3

        private const val KEY = 48
        private const val GAP = 6
        /** From these widths on there is room for a keyboard, and for one with its navigation keys and number pad beside it. */
        private const val BOARD = 812f
        private const val WIDE_BOARD = 1240f
        /** As high as the most of what a tab has to show there. */
        private const val HEIGHT = 616f
        private const val WIDE_HEIGHT = 424f

        /** A row for each profile with a picture of it. */
        internal fun profileCard(ui: TintUi, choices: List<CrownConfigChoice>, isOn: (CrownConfigChoice) -> Boolean,
                                 onPick: (CrownConfigChoice) -> Unit): View = ui.card(choices.map { choice ->
            TintRow(choice.name).apply {
                radio = isOn(choice)
                caption = ui.context.getString(R.string.crown_store_detail_element_count, choice.elementCount).let {
                    if (choice.isCurrent) "$it · ${ui.context.getString(R.string.crown_direct_config_current)}" else it
                }
                lead = CrownThumbnailView(ui.context).apply {
                    bind(choice.preview)
                    layoutParams = LinearLayout.LayoutParams(ui.dp(64), ui.dp(40))
                }
                onClick = { onPick(choice) }
            }
        }, false)
    }
}

/** Keys at places counted in units, as many across as [units]; a unit is as wide as a letter's key. */
private class KeyBoard(context: Context, private val units: Float, private val key: Int, private val gap: Int) : ViewGroup(context) {
    class Place(val at: DeckKeys.At) : LayoutParams(MATCH_PARENT, MATCH_PARENT)

    private fun place(child: View) = (child.layoutParams as Place).at
    private fun x(unit: Float) = ((measuredWidth + gap) * unit / units).roundToInt()
    private fun y(row: Float) = ((key + gap) * row).roundToInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        var bottom = 0f
        for (i in 0 until childCount) place(getChildAt(i)).let { bottom = maxOf(bottom, it.y + it.high) }
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), y(bottom) - gap)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val at = place(child)
            child.measure(MeasureSpec.makeMeasureSpec(x(at.x + at.wide) - x(at.x) - gap, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(y(at.y + at.high) - y(at.y) - gap, MeasureSpec.EXACTLY))
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val at = place(child)
            child.layout(x(at.x), y(at.y), x(at.x) + child.measuredWidth, y(at.y) + child.measuredHeight)
        }
    }
}
