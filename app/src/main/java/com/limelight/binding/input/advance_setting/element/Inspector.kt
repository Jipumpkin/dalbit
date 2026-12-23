package com.limelight.binding.input.advance_setting.element

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import androidx.core.widget.doAfterTextChanged
import com.limelight.R
import com.limelight.binding.input.advance_setting.superpage.DeckPage
import com.limelight.ui.tint.BounceScrollView
import com.limelight.ui.tint.Dock
import com.limelight.ui.tint.Tint
import com.limelight.ui.tint.TintAction
import com.limelight.ui.tint.TintDrawable
import com.limelight.ui.tint.TintRow
import com.limelight.ui.tint.TintSegments
import com.limelight.ui.tint.TintUi
import com.limelight.utils.ColorPickerDialog
import kotlin.math.roundToInt

/**
 * The settings of one button, in the layout editor's panel. Which there are is up to the button
 * ([Element.describe]): what is mostly wanted lies in cards, the rest is folded away. All of it can be undone.
 */
class Inspector(private val context: Context, private val editor: ElementController, val element: Element) {
    /** What a button is called, and its mark. */
    class Kind(val name: Int, val icon: Int)

    val page = DeckPage(context, ::build)
    private val edits = ElementEdits(editor, element)
    private var ui = page.ui
    private var scroller: BounceScrollView? = null

    init {
        page.tag = this
    }

    /** The columns; the same one twice where there is only room for one. */
    private lateinit var first: LinearLayout
    private lateinit var second: LinearLayout
    /** Where the next row goes. */
    private lateinit var rows: LinearLayout

    /** How far down the page is scrolled. */
    var scrollY: Int
        get() = scroller?.scrollY ?: 0
        set(value) { scroller?.post { scroller?.scrollTo(0, value) } }

    private fun str(id: Int, vararg args: Any): String = context.getString(id, *args)
    private fun wide() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    private fun share() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    // --- The page around the rows ---

    private fun build(ui: TintUi, twoColumns: Boolean): View {
        this.ui = ui
        val gap = if (ui.compact) 10 else 12
        first = ui.column(gap)
        second = if (twoColumns) ui.column(gap) else first
        // Where there is little height the button itself, beside the page, has to do
        if (ui.heightDp >= 600f) first.addView(CrownInspectorPreviewView(context).apply {
            // Dark enough that the buttons behind the page aren't taken for it
            background = TintDrawable.card(context, 26f, 0xD0262628.toInt())
            bind(element)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(96)))
        with(element) { describe() }
        val body = if (twoColumns) ui.line(16).apply {
            gravity = Gravity.TOP
            addView(first, share())
            addView(second, share())
        } else first
        val scroll = ui.scroll(body)
        scroller = scroll as BounceScrollView
        return ui.column(gap).apply {
            addView(header(ui))
            addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(footer(ui), wide())
        }
    }

    private fun header(ui: TintUi): View = ui.line(12).apply {
        val icon = ui.icon(0, 20)
        addView(ui.line().apply {
            gravity = Gravity.CENTER
            background = TintDrawable.card(context, 14f, Tint.FILL2)
            addView(icon)
        }, LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)))
        val name = Dock.onPicture(ui.text("", 18f, bold = true), ui).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        addView(ui.column().apply {
            addView(Dock.onPicture(ui.text(str(R.string.deck_in_kind), 12f, Tint.TEXT2), ui))
            addView(name)
        }, share())
        addView(ui.roundButton(R.drawable.gl_ic_x, str(R.string.game_menu_close)) { editor.closeInfoPage() })
        ui.keep {
            val kind = element.kind()
            name.text = str(kind.name)
            icon.setImageResource(kind.icon)
        }
    }

    private fun footer(ui: TintUi): View = ui.line(10).apply {
        addView(ui.button(TintAction(str(R.string.crown_ctx_copy), TintAction.Style.PLAIN, R.drawable.gl_ic_copy) {
            flush()
            editor.duplicateElement(element)
        }))
        addView(ui.button(TintAction(str(R.string.crown_ctx_delete), TintAction.Style.DANGER) {
            flush()
            element.askToDelete()
        }))
        addView(ui.button(TintAction(str(R.string.crown_edit_done), TintAction.Style.ACCENT) { editor.closeInfoPage() }), share())
    }

    /** Everything on the page as the button is now. */
    fun sync() {
        if (page.isAttachedToWindow) page.sync()
    }

    // --- Changes ---

    private val rest = Runnable { flush() }

    /** Ends the change that is going on, so that what comes next is undone by itself. */
    fun flush() {
        page.removeCallbacks(rest)
        edits.rest()
    }

    /** Ends it after a pause: for what comes in many small steps, like typing or an arrow key held down. */
    private fun flushSoon() {
        page.removeCallbacks(rest)
        page.postDelayed(rest, 700)
    }

    /** A change made with one tap. */
    fun once(change: () -> Unit) {
        flush()
        edits.once(change)
    }

    // --- What a button can put on the page ---

    /** A titled card. [beside]: in the second column where there are two. */
    fun card(title: Int, beside: Boolean = false, fill: () -> Unit) {
        val card = ui.column(if (ui.compact) 4 else 6).apply {
            background = TintDrawable.card(context, 26f)
            clipToPadding = false
            setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(10))
            addView(ui.text(str(title), 12f, Tint.REMOTE_TEXT, bold = true))
        }
        (if (beside) second else first).addView(card, wide())
        inside(card, fill)
    }

    /** A card whose rows only show once it is tapped; the next button's is as this one was left. */
    fun advanced(fill: () -> Unit) {
        val card = ui.column().apply {
            background = TintDrawable.card(context, 26f)
            clipToPadding = false
            setPadding(ui.dp(6), ui.dp(4), ui.dp(6), ui.dp(4))
        }
        val group = ui.column(if (ui.compact) 4 else 6).apply {
            clipToPadding = false
            setPadding(ui.dp(10), 0, ui.dp(10), ui.dp(8))
        }
        val arrow = ui.icon(R.drawable.gl_ic_chev_down, 16, Tint.TEXT3)
        val head = ui.pressable(ui.line(10).apply {
            minimumHeight = ui.dp(48)
            setPadding(ui.dp(10), 0, ui.dp(10), 0)
            addView(ui.text(str(R.string.deck_in_advanced), 14f, bold = true))
            addView(ui.text(str(R.string.deck_in_advanced_hint), 12f, Tint.TEXT3), share())
            addView(arrow)
        }, 0, 20f, false) {
            editor.inspectorUnfolded = !editor.inspectorUnfolded
            arrow.animate().rotation(if (editor.inspectorUnfolded) 180f else 0f).setDuration(200).start()
            group.visibility = if (editor.inspectorUnfolded) View.VISIBLE else View.GONE
            // What came out is below what is in sight
            if (editor.inspectorUnfolded) scroller?.let { s ->
                s.post { s.smoothScrollBy(0, minOf(group.height, s.height - card.getChildAt(0).height - ui.dp(24))) }
            }
        }
        ui.keep {
            arrow.rotation = if (editor.inspectorUnfolded) 180f else 0f
            group.visibility = if (editor.inspectorUnfolded) View.VISIBLE else View.GONE
        }
        card.addView(head, wide())
        card.addView(group, wide())
        second.addView(card, wide())
        inside(group, fill)
    }

    private fun inside(group: LinearLayout, fill: () -> Unit) {
        val around = if (::rows.isInitialized) rows else null
        rows = group
        fill()
        if (around != null) rows = around
    }

    /** Rows that are only there while [on]. */
    fun whenever(on: () -> Boolean, fill: () -> Unit) {
        val group = ui.column(if (ui.compact) 4 else 6)
        rows.addView(group, wide())
        inside(group, fill)
        ui.keep { group.visibility = if (on()) View.VISIBLE else View.GONE }
    }

    fun note(text: () -> CharSequence) {
        val view = ui.text("", 12f, Tint.TEXT3)
        rows.addView(view, wide())
        ui.keep { view.text = text() }
    }

    private fun labelled(label: CharSequence, view: View) {
        rows.addView(ui.line(10).apply {
            addView(ui.text(label, 14f), LinearLayout.LayoutParams(ui.dp(LABEL), ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(view, share())
        }, wide())
    }

    /** Words to type. */
    @SuppressLint("ClickableViewAccessibility")
    fun words(label: Int, get: () -> String?, hint: () -> CharSequence? = { null }, lines: Int = 1, set: (String) -> Unit) {
        if (ui.heightDp < 600f) return choose(str(label), { get().orEmpty().ifEmpty { hint() ?: "" } }, icon = R.drawable.gl_ic_edit) {
            flush()
            editor.prompts.words(str(label), get().orEmpty(), lines) { once { set(it) } }
        }
        val field = ui.field(lines)
        field.contentDescription = str(label)
        // Without this Android puts the cursor in it whenever nothing else can have the focus
        field.isFocusableInTouchMode = false
        field.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) field.isFocusableInTouchMode = true
            false
        }
        var syncing = false
        ui.keep {
            field.hint = hint()
            val now = get().orEmpty()
            if (!field.isFocused && field.text.toString() != now) {
                syncing = true
                field.setText(now)
                syncing = false
            }
        }
        field.doAfterTextChanged {
            if (syncing) return@doAfterTextChanged
            edits.during { set(it.toString()) }
            flushSoon()
        }
        field.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(field.windowToken, 0)
            field.clearFocus()
            true
        }
        field.setOnFocusChangeListener { _, focused ->
            if (!focused) {
                field.isFocusableInTouchMode = false
                flush()
            } else if (!field.isInTouchMode) {
                // At the end, from where an arrow key goes on to the next row at once
                field.setSelection(field.length())
            }
        }
        labelled(str(label), field)
    }

    /** Something chosen elsewhere, shown as what it is now. */
    fun choose(label: CharSequence, get: () -> CharSequence, usable: () -> Boolean = { true }, icon: Int = R.drawable.gl_ic_chev_down, onClick: () -> Unit) {
        val value = ui.text("", 15f).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val box = ui.pressable(ui.line(8).apply {
            minimumHeight = ui.dp(48)
            setPadding(ui.dp(14), 0, ui.dp(12), 0)
            addView(value, share())
            addView(ui.icon(icon, 16, Tint.TEXT3))
        }, TintUi.FIELD, TintUi.FIELD_RADIUS, false, onClick)
        ui.keep {
            value.text = get()
            box.contentDescription = "$label, ${value.text}"
            ui.usable(box, usable())
        }
        if (ui.firstFocus == null) ui.firstFocus = box
        labelled(label, box)
    }

    /** A key to send. [set] also gets the key's name. */
    fun key(label: CharSequence, get: () -> String?, usable: () -> Boolean = { true },
            set: (value: String, name: String) -> Unit = { value, name -> editor.bindKey(element, value, name) }) =
        choose(label, { editor.keyTitle(get()) }, usable) {
            flush()
            editor.pickKey { value, name -> once { set(value, name) } }
        }

    /** A whole number. [most] is how far typing it goes, where that is further than a finger can aim. */
    fun number(label: Int, min: () -> Int, max: () -> Int, get: () -> Int, say: (Int) -> CharSequence = { it.toString() },
               most: () -> Int = max, set: (Int) -> Unit) {
        val bar = ui.slider(str(label), min, max, get, say, inline = true,
            onRest = { if (page.isInTouchMode) page.post { flush() } else flushSoon() },
            onType = {
                flush()
                editor.prompts.number(str(label), min()..maxOf(min(), most()), get()) { once { set(it) } }
            }) { edits.during { set(it) } }
        rows.addView(bar, wide())
    }

    fun number(label: Int, range: IntRange, get: () -> Int, say: (Int) -> CharSequence = { it.toString() }, set: (Int) -> Unit) =
        number(label, { range.first }, { range.last }, get, say, set = set)

    /** One out of a few. */
    fun pick(label: Int, options: List<Int>, get: () -> Int, set: (Int) -> Unit) {
        if (label != 0) rows.addView(ui.text(str(label), 14f).apply { setPadding(0, ui.dp(4), 0, 0) }, wide())
        val bar = TintSegments(context, options.map(::str), get(), true) { once { set(it) } }
        ui.keep { bar.show(get()) }
        rows.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48)))
    }

    private fun row(r: TintRow) {
        val row = ui.row(r)
        // Its words line up with the others', its ring reaches past them
        val side = ui.dp(10)
        row.setPadding(side, ui.dp(4), side, ui.dp(4))
        row.minimumHeight = ui.dp(48)
        rows.addView(row, wide().apply { leftMargin = -side; rightMargin = -side })
    }

    fun switch(label: Int, caption: Int = 0, get: () -> Boolean, set: (Boolean) -> Unit) = row(TintRow(str(label)).apply {
        if (caption != 0) this.caption = str(caption)
        switchState = get
        onSwitch = { once { set(it) } }
    })

    fun action(label: Int, icon: Int = 0, caption: Int = 0, onClick: () -> Unit) = row(TintRow(str(label)).apply {
        this.icon = icon
        if (caption != 0) this.caption = str(caption)
        this.onClick = { flush(); onClick() }
    })

    class Tone(val label: Int, val get: () -> Int, val set: (Int) -> Unit)

    /** Colours, each with a dot of what it is now. */
    fun colors(vararg tones: Tone) {
        rows.addView(ui.grid(tones.map { tone ->
            val dot = Dot(context)
            ui.keep { dot.color = tone.get() }
            ui.pressable(ui.line(10).apply {
                minimumHeight = ui.dp(50)
                setPadding(ui.dp(12), ui.dp(4), ui.dp(8), ui.dp(4))
                addView(dot, LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)))
                addView(ui.text(str(tone.label), 13f).apply { maxLines = 2 }, share())
            }, TintUi.FIELD, TintUi.FIELD_RADIUS, true) {
                flush()
                ColorPickerDialog(context, tone.get(), true) { color -> once { tone.set(color) } }.show()
            }
        }, 2), wide())
    }

    // --- What most buttons have ---

    /** With the ratio kept, each of the two takes the other along. */
    fun size() {
        number(R.string.deck_in_width, { element.widthRange.first }, { reach(mostWide(), element.getElementWidth()) },
            { element.getElementWidth() }, most = ::mostWide) {
            if (element.isAspectRatioLocked()) element.resizeFromWidth(it, edits.startWidth, edits.startHeight)
            else element.resizeTo(it, element.getElementHeight())
        }
        number(R.string.deck_in_height, { element.heightRange.first }, { reach(mostHigh(), element.getElementHeight()) },
            { element.getElementHeight() }, most = ::mostHigh) {
            if (element.isAspectRatioLocked()) element.resizeFromWidth((it.toFloat() * edits.startWidth / edits.startHeight).roundToInt(), edits.startWidth, edits.startHeight)
            else element.resizeTo(element.getElementWidth(), it)
        }
    }

    private fun mostWide() = element.getSliderWidthLimit(element.getElementWidth(), element.getElementHeight())
    private fun mostHigh() = if (!element.isAspectRatioLocked()) element.heightRange.last
        else mostWide() * element.getElementHeight() / maxOf(1, element.getElementWidth())

    fun keepRatio() = switch(R.string.crown_popover_aspect_lock, get = { element.isAspectRatioLocked() }) { element.setAspectRatioLocked(it) }

    /** As far as a button mostly goes, so a finger can hit a size; typing it or the handles take it further. */
    private fun reach(limit: Int, now: Int) = minOf(limit, maxOf(ui.dp(320), now))

    fun corners(get: () -> Int, set: (Int) -> Unit) =
        number(R.string.crown_popover_radius, { 0 }, { minOf(element.getElementWidth(), element.getElementHeight()) / 2 }, get, set = set)

    fun textSize(get: () -> Int, set: (Int) -> Unit) = number(R.string.deck_in_text, 10..150, get, set = set)

    fun opacity() {
        if (element.getOverallOpacityPercent() == null) return
        number(R.string.crown_popover_opacity, 10..100, { element.getOverallOpacityPercent() ?: 100 }, { "$it%" }) { element.setOverallOpacityPercent(it) }
    }

    fun icon() {
        if (!element.supportsCrownIcon()) return
        choose(str(R.string.crown_ctx_icon), {
            str(when (element.crownContentMode()) {
                Element.CROWN_CONTENT_MODE_TEXT -> R.string.crown_content_mode_text
                Element.CROWN_CONTENT_MODE_ICON -> R.string.crown_content_mode_icon
                else -> R.string.crown_content_mode_icon_text
            })
        }) {
            flush()
            editor.openIconWindow(element)
        }
    }

    fun position() {
        number(R.string.deck_in_x, { element.centralXMin }, { element.centralXMax }, { element.getElementCentralX() }) { element.setElementCentralX(it) }
        number(R.string.deck_in_y, { element.centralYMin }, { element.centralYMax }, { element.getElementCentralY() }) { element.setElementCentralY(it) }
    }

    fun border(get: () -> Int, set: (Int) -> Unit) = number(R.string.deck_in_border, 0..10, get, set = set)

    /** Which of two buttons on top of each other is above. The button leaves the screen for a moment, so only at rest. */
    fun layer() {
        var next: Int? = null
        val bar = ui.slider(str(R.string.deck_in_layer), { 40 }, { 140 }, { next ?: element.layer }, { it.toString() }, inline = true,
            onRest = { v -> next = null; if (v != element.layer) once { element.setElementLayer(v) } },
            onType = { editor.prompts.number(str(R.string.deck_in_layer), 40..140, element.layer) { once { element.setElementLayer(it) } } }) { next = it }
        rows.addView(bar, wide())
    }

    /** Taking colours from the picture, and giving this button's look to others. */
    fun styles() {
        if (element.supportsCrownAutoColors()) action(R.string.deck_theme_from_screen, R.drawable.gl_ic_palette) { editor.applyScreenColors(element) }
        if (element.getCrownStyle() == null) return
        action(R.string.deck_in_style_same, R.drawable.gl_ic_copy) { editor.applyStyleToAll(element, true) }
        action(R.string.deck_in_style_all, R.drawable.gl_ic_copy) { editor.applyStyleToAll(element, false) }
    }

    fun name(get: () -> String?, set: (String) -> Unit) = words(R.string.deck_in_name, get, set = set)

    /** The card that starts the page of a button with one key. */
    fun basics(name: () -> String?, setName: (String) -> Unit, key: () -> String?, usable: () -> Boolean = { true }) = card(R.string.deck_in_basic) {
        name(name, setName)
        key(str(R.string.deck_in_key), key, usable)
        icon()
    }

    /** A colour, over a check pattern where it can be seen through. */
    private class Dot(context: Context) : View(context) {
        private val d = resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * d
            this.color = 0x66FFFFFF
        }
        private val clip = android.graphics.Path()
        var color = 0
            set(value) { if (field != value) { field = value; invalidate() } }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            clip.reset()
            clip.addCircle(w / 2f, h / 2f, w / 2f, android.graphics.Path.Direction.CW)
        }

        override fun onDraw(canvas: Canvas) {
            val r = width / 2f
            if (Color.alpha(color) < 255) {
                canvas.save()
                canvas.clipPath(clip)
                canvas.drawColor(0xFF8A8A8A.toInt())
                paint.color = 0xFF5E5E5E.toInt()
                canvas.drawRect(0f, 0f, r, r, paint)
                canvas.drawRect(r, r, 2 * r, 2 * r, paint)
                canvas.restore()
            }
            paint.color = color
            canvas.drawCircle(r, r, r, paint)
            canvas.drawCircle(r, r, r - 0.75f * d, rim)
        }
    }

    private companion object {
        /** How much of a row its name gets, in dp. */
        const val LABEL = 72
    }
}
