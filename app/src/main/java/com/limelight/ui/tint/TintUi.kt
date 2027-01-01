package com.limelight.ui.tint

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.limelight.R
import kotlin.math.roundToInt

/** For text in something of a fixed size: [sp], but it grows with the system's text size to [most] times at the most. */
fun TextView.setTextSizeUpTo(sp: Float, most: Float) {
    val screen = resources.displayMetrics
    setTextSize(TypedValue.COMPLEX_UNIT_PX, minOf(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, screen), sp * most * screen.density))
}

/** The kit's colours (`:root` in ui-prototype/build/base.css) for what lies over the stream. */
object Tint {
    const val ACCENT = 0xFF0A84FF.toInt()
    const val OK = 0xFF30D158.toInt()
    const val DANGER_TEXT = 0xFFFF8A84.toInt()
    const val WARN_TEXT = 0xFFFFC46B.toInt()
    const val OK_TEXT = 0xFF8BE9A4.toInt()
    const val REMOTE_TEXT = 0xFF64B5FF.toInt()
    const val TEXT = 0xFFFFFFFF.toInt()
    const val TEXT2 = 0xBDFFFFFF.toInt()
    const val TEXT3 = 0x99FFFFFF.toInt()
    /** [TEXT2] on the row in use, on glass: that is the lightest ground there is. */
    const val ON_CHOSEN = 0xE6FFFFFF.toInt()
    /** The ground of [TintSegments] on glass. */
    const val DARK = 0x1A000000
    const val FILL = 0x12FFFFFF
    const val FILL2 = 0x1FFFFFFF
    const val PRESS = 0x1AFFFFFF
    const val DANGER_FILL = 0x33FF453A
    const val DANGER_MARK = 0x2EFF453A
    const val WARN_MARK = 0x2EFF9F0A
    const val WARN_FILL = 0x1FFF9F0A
}

/** One line of a list on a tint page. Everything but the label is optional. */
class TintRow(val label: CharSequence) {
    var icon = 0
    /** Something in the icon's place, with its own size. */
    var lead: View? = null
    var ink = Tint.TEXT
    /** A line under the label. */
    var caption: CharSequence? = null
    /** The long text; an ⓘ at the end shows it in place of [caption]. */
    var detail: CharSequence? = null
    /** The current value, at the end. */
    var value: CharSequence? = null
    /** Leads to another page. */
    var chevron = false
    /** Not null: an on/off switch. */
    var switchOn: Boolean? = null
    /** Instead of [switchOn], where it can change from elsewhere while it is on show ([TintUi.sync]). */
    var switchState: (() -> Boolean)? = null
    var onSwitch: ((Boolean) -> Unit)? = null
    /** Not null: one of a pick-one list. */
    var radio: Boolean? = null
    /** Something else at the end, before the switch or chevron. */
    var end: View? = null
    var enabled = true
    var onClick: (() -> Unit)? = null
    /** Also a right click. */
    var onLongClick: (() -> Unit)? = null
    /** What a long press does, for the screen reader. */
    var longClickLabel: CharSequence? = null
}

/** A button of a confirmation. */
class TintAction(val label: CharSequence, val style: Style = Style.PLAIN, val icon: Int = 0, val onClick: () -> Unit) {
    enum class Style { ACCENT, DANGER, PLAIN, GHOST }
}

/**
 * Makes the views of a page for a window of [widthDp] × [heightDp] (without the camera cutout). Sizes are
 * the prototype's; a phone gets tighter spacing, never a target under 48dp. The layout editor's own parts
 * have no window: they lie right over the stream, so the buttons behind them can still be moved.
 */
class TintUi(val context: Context, val window: TintWindow?, val widthDp: Float, val heightDp: Float) {
    private val density = context.resources.displayMetrics.density

    /** A phone, or a window about as small. */
    val compact = minOf(widthDp, heightDp) < 600f
    /** Little height but width to spare: lists go two to a line. */
    val twoColumns = heightDp < 600f && widthDp >= 600f

    /** Where a keyboard or gamepad starts on this page. */
    var firstFocus: View? = null

    /** What is on a panel: it comes after the panel's ground. */
    internal var words: ViewGroup? = null
    /** What a page is made of that can grow out of a button: each comes when there is ground under it. */
    internal val parts = ArrayList<View>()

    /** Not null: all is made of glass. In the dock it is [pane], under the tiles, that grows out of a button, and [apart] is what lies over it. */
    internal var glass: DockGlass? = null
    /** The ground of a panel, under its [words]. */
    internal var plate: PanelGround? = null
    internal var pane: View? = null
    internal val apart = ArrayList<View>()

    /** The faintest words, and coloured ones on a ground of their colour: glass over a bright picture takes more than the tint does. */
    val faint: Int get() = if (glass != null) Tint.TEXT2 else Tint.TEXT3
    private fun inked(color: Int) = if (glass != null) Tint.TEXT else color

    private val syncs = ArrayList<() -> Unit>()

    /** Runs [update] now and at every [sync]. */
    fun keep(update: () -> Unit) {
        syncs.add(update)
        update()
    }

    /** Shows everything on the page as it is now. */
    fun sync() = syncs.forEach { it() }

    /** What the × of [header] does. */
    var onClose: () -> Unit = { window?.close() }

    companion object {
        /** The ground of what can be typed in, or looks like it. */
        const val FIELD = 0x17FFFFFF
        const val FIELD_RADIUS = 16f

        /** For what is not in a [TintWindow] but lies on the screen itself. */
        fun over(screen: Context): TintUi =
            TintUi(screen, null, com.limelight.ui.UiScale.widthDp(screen).toFloat(), com.limelight.ui.UiScale.heightDp(screen).toFloat())
    }

    fun dp(v: Float) = (v * density).roundToInt()
    fun dp(v: Int) = (v * density).roundToInt()

    fun text(label: CharSequence?, sizeSp: Float, color: Int = Tint.TEXT, bold: Boolean = false): TextView =
        TextView(context).apply {
            text = label
            textSize = sizeSp
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            // Korean breaks between words, not inside them
            if (Build.VERSION.SDK_INT >= 33) {
                lineBreakWordStyle = android.graphics.text.LineBreakConfig.LINE_BREAK_WORD_STYLE_PHRASE
            }
        }

    fun icon(res: Int, sizeDp: Int, color: Int = Tint.TEXT): ImageView = ImageView(context).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(color)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    fun column(gapDp: Int = 0): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gap(gapDp)
    }

    fun line(gapDp: Int = 0): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        gap(gapDp)
    }

    fun yielding(gapDp: Int = 0): YieldLine = YieldLine(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        gap(gapDp)
    }

    private fun LinearLayout.gap(gapDp: Int) {
        if (gapDp <= 0) return
        showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        dividerDrawable = android.graphics.drawable.GradientDrawable().apply {
            setColor(0)
            setSize(dp(gapDp), dp(gapDp))
        }
    }

    /**
     * Makes [view] something to press: its ground, the focus ring and the press. A [button] grows more than a row and is lit more
     * under the finger. [highDp]: how much higher it gets, for where there is less room than usual. [grows]: only this, which is
     * on it, gets larger, and there is no light.
     */
    fun <T : View> pressable(view: T, fill: Int, radiusDp: Float, button: Boolean, highDp: Float = TintPress.HIGH, grows: View = view,
                             wideDp: Float = if (button) TintPress.WIDE else TintPress.ROW, onClick: (() -> Unit)?): T {
        val ground = TintPressDrawable(fill, Tint.PRESS, if (radiusDp < 0f) -1f else radiusDp * density, density, card = !button)
        view.background = ground
        TintPress(view, ground, highDp, wideDp, grows)
        view.isFocusable = true
        if (Build.VERSION.SDK_INT >= 26) view.defaultFocusHighlightEnabled = false
        if (onClick != null) view.setOnClickListener { onClick() }
        return view
    }

    /** `.ib` in the kit: a round button with only a mark on it. */
    fun roundButton(icon: Int, description: CharSequence, fill: Int = Tint.FILL2, sizeDp: Int = 48, onClick: () -> Unit): View {
        val pad = dp((sizeDp - 18) / 2)
        return pressable(ImageView(context).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(Tint.TEXT)
            setPadding(pad, pad, pad, pad)
            contentDescription = description
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }, fill, -1f, true, onClick = onClick)
    }

    /** `.pill.lg` in the kit. */
    fun button(action: TintAction, highDp: Float = TintPress.HIGH, wideDp: Float = TintPress.WIDE): View {
        val style = action.style
        val ink = if (style == TintAction.Style.DANGER) inked(Tint.DANGER_TEXT) else Tint.TEXT
        val fill = when (style) {
            TintAction.Style.ACCENT -> Tint.ACCENT
            TintAction.Style.DANGER -> Tint.DANGER_FILL
            TintAction.Style.PLAIN -> 0x24FFFFFF
            TintAction.Style.GHOST -> 0
        }
        val bold = style == TintAction.Style.ACCENT || style == TintAction.Style.DANGER
        return pressable(line(8).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(if (compact) 48 else 52)
            setPadding(dp(20), dp(8), dp(20), dp(8))
            if (action.icon != 0) addView(icon(action.icon, 18, ink))
            addView(text(action.label, 16f, ink, bold).apply { gravity = Gravity.CENTER })
        }, fill, -1f, true, highDp = highDp, wideDp = wideDp, onClick = action.onClick)
    }

    private val panelMargin get() = dp(if (compact) 12 else 24)

    /** `.dialog`: the panel in the middle of the screen, no wider than [maxWidthDp] and never past the edges. */
    @SuppressLint("ClickableViewAccessibility")
    fun panel(maxWidthDp: Int, content: LinearLayout): View {
        val pad = dp(if (compact) 16 else 22)
        content.setPadding(pad, pad, pad, pad)
        val radius = if (compact) 34f else 44f
        val glass = glass
        val ground = if (glass == null || Build.VERSION.SDK_INT < 31) TintPane(content, radius) else DockPane(glass, content, radius * density)
        plate = ground
        words = content
        // Swallows the taps that would otherwise count as outside
        content.setOnTouchListener { _, _ -> true }
        return FrameLayout(context).apply {
            val room = dp(widthDp) - 2 * panelMargin
            // Its shadow reaches into the margin
            clipToPadding = false
            addView(ground)
            addView(content, FrameLayout.LayoutParams(minOf(dp(maxWidthDp), room),
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            setPadding(0, panelMargin, 0, panelMargin)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
    }

    /** The first line of a panel. [backTo] names the page the arrow goes back to. */
    fun header(title: CharSequence, backTo: CharSequence?, onBack: (() -> Unit)?): View = line(12).apply {
        if (onBack != null) addView(roundButton(R.drawable.gl_ic_back,
            context.getString(R.string.tint_back_to, backTo ?: ""), onClick = onBack))
        addView(text(title, 20f, bold = true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            if (onBack == null) setPadding(dp(6), 0, 0, 0)
            if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(roundButton(R.drawable.gl_ic_x, context.getString(R.string.game_menu_close)) { onClose() })
    }

    /** A panel with a header, then [body], which scrolls when it is taller than the screen allows. */
    fun page(title: CharSequence, maxWidthDp: Int, backTo: CharSequence?, onBack: (() -> Unit)?, body: View): View {
        val content = column(if (compact) 10 else 14)
        content.addView(header(title, backTo, onBack))
        content.addView(scroll(body), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return panel(maxWidthDp, content)
    }

    fun scroll(body: View): View = BounceScrollView(context).apply {
        addView(body, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    /** `.card` with [rows]; two to a line where the window is low and wide. */
    fun card(rows: List<TintRow>, twoColumns: Boolean = this.twoColumns): View {
        val card = column()
        card.background = TintDrawable.card(context, 26f)
        val pad = dp(6)
        card.setPadding(pad, pad, pad, pad)
        if (!twoColumns || rows.size == 1) {
            for (r in rows) card.addView(row(r))
            return card
        }
        rows.chunked(2).forEach { pair ->
            card.addView(line(6).apply {
                for (r in pair) addView(row(r), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
                if (pair.size == 1) addView(View(context), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            })
        }
        return card
    }

    /** `.sect` in the kit, straight on the picture. */
    fun section(label: CharSequence): TextView = Dock.onPicture(text(label, 13f, Tint.TEXT2, bold = true), this).apply {
        setPadding(dp(6), dp(2), dp(6), 0)
        if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    }

    /** `.tile` in the kit, as a button: a mark and a word or two. */
    fun tile(label: CharSequence, icon: Int, description: CharSequence = label, onClick: () -> Unit): View =
        pressable(line(10).apply {
            minimumHeight = dp(50)
            setPadding(dp(14), dp(6), dp(10), dp(6))
            contentDescription = description
            if (icon != 0) addView(icon(icon, 16))
            addView(text(label, 14f).apply {
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }, 0x14FFFFFF, 24f, true, onClick = onClick)

    /**
     * A slider for the whole numbers from [min] to [max] with its name and value over it or, [inline], beside it.
     * [onRest] comes once the finger is off, or after a step with the keys. [onType]: asks for the number to be
     * typed instead, after a tap on it or a press of Enter or A on the bar.
     */
    fun slider(label: CharSequence, min: () -> Int, max: () -> Int, get: () -> Int, say: (Int) -> CharSequence, inline: Boolean = false,
               onRest: (Int) -> Unit = {}, onType: (() -> Unit)? = null, onMove: (Int) -> Unit): View {
        val value = text("", 13f, if (inline) Tint.TEXT2 else Tint.TEXT, bold = !inline)
        val bar = tintSlider(context, 1, 0, { onRest(min() + it); value.text = say(get()) }) {
            onMove(min() + it)
            value.text = say(get())
        }
        bar.contentDescription = label
        keep {
            if (!bar.isPressed) {
                bar.max = maxOf(1, max() - min())
                // Android's own step is a twentieth of the way
                bar.keyProgressIncrement = maxOf(1, bar.max / 100)
                bar.progress = get() - min()
            }
            value.text = say(get())
        }
        if (onType != null) {
            pressable(value, 0, 14f, true, onClick = onType)
            // Right of the bar, which has the arrow keys to itself
            value.isFocusable = false
            bar.setOnClickListener { onType() }
        }
        if (inline) return line(if (onType != null) 4 else 10).apply {
            addView(text(label, 14f), LinearLayout.LayoutParams(dp(84), ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(bar, LinearLayout.LayoutParams(0, dp(48), 1f))
            addView(value.apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                minWidth = dp(if (onType != null) 48 else 40)
                if (onType != null) minHeight = dp(48)
                maxLines = 1
            })
        }
        return column().apply {
            addView(line(12).apply {
                addView(text(label, 13f, Tint.TEXT2), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(value)
            })
            addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
        }
    }

    /** `.field` in the kit. More than one of [lines]: it grows with what is typed. */
    fun field(lines: Int = 1): EditText = EditText(context).apply {
        background = TintPressDrawable(FIELD, 0, dp(FIELD_RADIUS).toFloat(), density)
        // After the background, which brings a padding of its own
        val side = dp(14)
        setPadding(side, dp(10), side, dp(10))
        minimumHeight = dp(48)
        gravity = Gravity.CENTER_VERTICAL
        textSize = 15f
        setTextColor(Tint.TEXT)
        setHintTextColor(Tint.TEXT3)
        highlightColor = 0x660A84FF
        if (Build.VERSION.SDK_INT >= 29) textCursorDrawable = GradientDrawable().apply {
            setColor(Tint.ACCENT)
            setSize(dp(2), 0)
        }
        if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
        inputType = InputType.TYPE_CLASS_TEXT or if (lines > 1) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
        if (lines > 1) maxLines = lines
        // A phone on its side has room for nothing else beside a keyboard, so there Android shows the field large
        imeOptions = (if (lines > 1) 0 else EditorInfo.IME_ACTION_DONE) or if (heightDp >= 600f) EditorInfo.IME_FLAG_NO_EXTRACT_UI else 0
    }

    /** Puts the cursor in [field] and the keyboard on screen once the page's window takes input. */
    fun typeInto(field: EditText) {
        firstFocus = field
        field.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            private val focus = ViewTreeObserver.OnWindowFocusChangeListener { if (it) open() }
            private fun open() {
                field.requestFocus()
                field.post { (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(field, 0) }
            }
            override fun onViewAttachedToWindow(v: View) {
                v.viewTreeObserver.addOnWindowFocusChangeListener(focus)
                if (v.hasWindowFocus()) open()
            }
            override fun onViewDetachedFromWindow(v: View) = v.viewTreeObserver.removeOnWindowFocusChangeListener(focus)
        })
    }

    /** A word that says what a tap on its row does; for [TintRow.end]. */
    fun pill(label: CharSequence): View = text(label, 13f, bold = true).apply {
        gravity = Gravity.CENTER
        minHeight = dp(32)
        setPadding(dp(14), 0, dp(14), 0)
        // Light, so no ground of its own: with less to be seen through it, that would get as white as the letters
        background = TintDrawable.card(context, -1f, 0x2EFFFFFF)
    }

    /** [views] side by side in equal shares, [columns] to a line. */
    fun grid(views: List<View>, columns: Int, gapDp: Int = 8): LinearLayout = column(gapDp).apply {
        for (some in views.chunked(columns)) addView(line(gapDp).apply {
            for (i in 0 until columns) addView(some.getOrNull(i) ?: View(context),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        })
    }

    /** `.mi` in the kit. */
    fun row(r: TintRow): View {
        val row = line(if (r.radio != null) 14 else 12)
        row.minimumHeight = dp(if (compact) 48 else 54)
        row.setPadding(dp(if (compact) 12 else 18), dp(6), dp(if (compact) 10 else 14), dp(6))
        row.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        r.radio?.let { row.addView(TintRadio(context, it)) }
        if (r.icon != 0) row.addView(icon(r.icon, 18, r.ink))
        r.lead?.let { row.addView(it) }

        val texts = column(1)
        texts.addView(text(r.label, 16f, r.ink))
        val caption = text(r.caption, 12f, if (glass != null && r.radio == true) Tint.ON_CHOSEN else faint)
        caption.visibility = if (r.caption.isNullOrEmpty()) View.GONE else View.VISIBLE
        texts.addView(caption)
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        // A round button is taller than a line of text, but the row stays as high as the others
        fun round(button: View) {
            link(row, button)
            (button.layoutParams as LinearLayout.LayoutParams).apply { topMargin = -dp(6); bottomMargin = -dp(6) }
            row.clipToPadding = false
            row.addView(button)
            // Its mark, not its round, lines up with what ends the other rows
            if (r.switchOn == null && r.switchState == null && !r.chevron) row.setPadding(row.paddingLeft, row.paddingTop, dp(2), row.paddingBottom)
        }
        r.end?.let { if (it.isClickable) round(it) else row.addView(it) }
        r.value?.let {
            row.addView(text(it, 13f, faint).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        }
        r.detail?.let { detail ->
            var open = false
            val info = roundButton(R.drawable.gl_ic_info, context.getString(R.string.tint_more_about, r.label), 0) {
                open = !open
                caption.text = if (open) detail else r.caption
                caption.visibility = if (open || !r.caption.isNullOrEmpty()) View.VISIBLE else View.GONE
            }
            (info as ImageView).imageTintList = ColorStateList.valueOf(faint)
            round(info)
        }
        val toggle = (r.switchState?.invoke() ?: r.switchOn)?.let { on -> TintToggle(context).apply { set(on, false) }.also { row.addView(it) } }
        r.switchState?.let { state -> syncs.add { if (toggle!!.isOn != state()) toggle.set(state(), row.isShown) } }
        if (r.chevron) row.addView(icon(R.drawable.gl_ic_chev, 16, faint).apply {
            (layoutParams as LinearLayout.LayoutParams).rightMargin = -dp(4)
        })

        val fill = if (r.radio == true) Tint.PRESS else 0
        if (!r.enabled) {
            row.alpha = 0.38f
            ViewCompat.setAccessibilityDelegate(row, object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.isEnabled = false
                }
            })
            return row
        }
        pressable(row, fill, 18f, false) {
            if (toggle != null) {
                toggle.set(!toggle.isOn, true)
                r.onSwitch?.invoke(toggle.isOn)
            }
            r.onClick?.invoke()
        }
        r.onLongClick?.let { onLong(row, it) }
        if (r.radio != null || toggle != null || r.longClickLabel != null) {
            ViewCompat.setAccessibilityDelegate(row, object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    if (toggle != null) info.className = "android.widget.Switch"
                    if (r.radio != null) info.className = "android.widget.RadioButton"
                    if (toggle != null || r.radio != null) {
                        info.isCheckable = true
                        info.isChecked = toggle?.isOn ?: (r.radio == true)
                    }
                    r.longClickLabel?.let {
                        info.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                            AccessibilityNodeInfoCompat.ACTION_LONG_CLICK, it))
                    }
                }
            })
        }
        if (firstFocus == null || r.radio == true) firstFocus = row
        return row
    }

    /**
     * A button inside a row: the right arrow key reaches it from the row, and only from there, so going up
     * and down stays on the rows.
     */
    private fun link(row: View, inside: View) {
        row.id = View.generateViewId()
        inside.id = View.generateViewId()
        row.nextFocusRightId = inside.id
        inside.nextFocusLeftId = row.id
        inside.nextFocusRightId = inside.id
        inside.isFocusable = false
        val moved = View.OnFocusChangeListener { _, _ ->
            row.post { inside.isFocusable = row.isFocused || inside.isFocused }
        }
        row.onFocusChangeListener = moved
        inside.onFocusChangeListener = moved
    }

    /** Dims [view] and everything in it and stops it from being used, or the other way round. */
    fun usable(view: View?, on: Boolean) {
        if (view == null) return
        fun each(v: View) {
            v.isEnabled = on
            if (v is ViewGroup) for (i in 0 until v.childCount) each(v.getChildAt(i))
        }
        each(view)
        view.alpha = if (on) 1f else 0.38f
    }

    /** A long press, held gamepad A, or a right click. */
    fun onLong(view: View, action: () -> Unit) {
        view.setOnLongClickListener { action(); true }
        if (Build.VERSION.SDK_INT >= 23) view.setOnContextClickListener { action(); true }
    }

    fun badge(label: CharSequence, ink: Int = Tint.WARN_TEXT, fill: Int = 0x38FF9F0A): View =
        text(label, 12f, inked(ink)).apply {
            background = TintDrawable.card(context, -1f, fill)
            setPadding(dp(9), dp(3), dp(9), dp(3))
            maxLines = 1
        }

    /** A small light line of help under or over a card. */
    fun note(label: CharSequence, icon: Int = 0): View = line(8).apply {
        setPadding(dp(6), 0, dp(6), 0)
        if (icon != 0) addView(icon(icon, 16, faint))
        addView(text(label, 13f, faint), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    /** Above a phone's keyboard a [panel]'s [content] only has room for what is typed into: [rest] and the edges go while it is open. */
    fun clearForTyping(content: View, rest: List<View>) {
        if (heightDp >= 600f) return
        fun fit(typing: Boolean) {
            for (view in rest) view.visibility = if (typing) View.GONE else View.VISIBLE
            val side = content.paddingLeft
            val pad = if (typing) dp(8) else side
            content.setPadding(side, pad, side, pad)
            val margin = if (typing) 0 else panelMargin
            (content.parent as? View)?.setPadding(0, margin, 0, margin)
        }
        if (Build.VERSION.SDK_INT >= 30) content.setOnApplyWindowInsetsListener { _, insets ->
            fit(insets.isVisible(WindowInsets.Type.ime()))
            insets
        } else fit(heightDp < 200f)
    }

    /** The kit's question: a mark, a title, a line or two, and the answers under one another. */
    fun question(icon: Int, ink: Int, markFill: Int, title: CharSequence, message: CharSequence?,
                 actions: List<TintAction>, sideBySide: Boolean = twoColumns, maxWidthDp: Int = 500): View {
        val content = column(if (compact) 10 else 16)
        content.gravity = Gravity.CENTER_HORIZONTAL
        if (!(compact && heightDp < 480f)) content.addView(FrameLayout(context).apply {
            background = TintDrawable.card(context, 22f, markFill)
            addView(icon(icon, 28, ink), FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))
        }, LinearLayout.LayoutParams(dp(60), dp(60)))
        val body = column(8)
        body.addView(text(title, 20f, bold = true).apply {
            gravity = Gravity.CENTER
            if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        })
        if (!message.isNullOrEmpty()) body.addView(text(message, 15f, Tint.TEXT2).apply {
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.25f)
            // No last line of a single word
            if (Build.VERSION.SDK_INT >= 23) breakStrategy = android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED
        })
        content.addView(scroll(body), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val buttons = if (sideBySide) line(8) else column(8)
        for (a in actions) {
            val b = button(a)
            buttons.addView(b, if (sideBySide) LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                else LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            // Not on an answer that ends something
            if (a.style == TintAction.Style.ACCENT || firstFocus == null && a.style != TintAction.Style.DANGER) firstFocus = b
        }
        content.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
        return panel(maxWidthDp, content)
    }
}
