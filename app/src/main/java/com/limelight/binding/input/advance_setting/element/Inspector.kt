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
import android.widget.EditText
import android.widget.LinearLayout
import androidx.core.widget.doAfterTextChanged
import com.limelight.R
import com.limelight.binding.input.advance_setting.superpage.DeckPage
import com.limelight.binding.input.advance_setting.superpage.SuperPageLayout
import com.limelight.ui.tint.BounceScrollView
import com.limelight.ui.tint.Dock
import com.limelight.ui.tint.Tint
import com.limelight.ui.tint.TintAction
import com.limelight.ui.tint.TintDrawable
import com.limelight.ui.tint.TintRow
import com.limelight.ui.tint.TintSegments
import com.limelight.ui.tint.TintUi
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
        page.setPageReturnListener(object : SuperPageLayout.ReturnListener {
            override fun returnCallBack() {
                if (!back()) editor.closeInfoPage()
            }
        })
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

    // --- Parts with the page to themselves ---

    /** Those that are open, one behind the other. */
    private val parts = ArrayList<Int>()
    /** Where the page was, and what was pressed on it, when the first of them was opened. */
    private var leftAt = 0
    private var leftBy: String? = null
    /** The button from whose settings these were opened, and to which Back goes. */
    private var from: Long? = null

    fun open(part: Int) {
        flush()
        if (parts.isEmpty()) {
            leftAt = scrollY
            leftBy = nameOf(page.findFocus())
        }
        parts.add(part)
        turn(null)
    }

    /** One step back within the settings, if there is one. */
    fun back(): Boolean {
        flush()
        if (parts.isEmpty()) return from?.let { editor.reopenSettings(it) } == true
        parts.removeAt(parts.lastIndex)
        turn(if (parts.isEmpty()) leftBy else null)
        if (parts.isEmpty()) scrollY = leftAt
        return true
    }

    private fun backTo(): CharSequence = when (parts.size) {
        0 -> from?.let(editor::findElementById)?.let { str(it.kind().name) } ?: ""
        1 -> str(element.kind().name)
        else -> element.partTitle(parts[parts.size - 2])
    }

    /** Opened anew, [from] another button's settings or not. */
    fun start(from: Element?) {
        val changed = parts.isNotEmpty() || this.from != from?.elementId
        parts.clear()
        this.from = from?.elementId
        if (changed) page.rebuild()
    }

    /** Takes the place of [old], whose button this one's has replaced. */
    fun replace(old: Inspector) {
        parts.addAll(old.parts.takeWhile { element.hasPart(it) })
        leftAt = old.leftAt
        leftBy = old.leftBy
        from = old.from
    }

    private fun nameOf(view: View?) = view?.contentDescription?.toString()?.substringBefore(',')

    /** Builds the page anew; with a keyboard or gamepad the focus goes to [focusOn], or to the first thing. */
    private fun turn(focusOn: String?) {
        val byKeys = page.hasFocus() && !page.isInTouchMode
        stopTyping()
        page.rebuild()
        if (byKeys && page.getFocusables(View.FOCUS_FORWARD).firstOrNull { focusOn != null && nameOf(it) == focusOn }?.requestFocus() != true)
            editor.superPagesController.takeFocus()
    }

    /** The rows here depend on [what]: they are made anew when it is something else. */
    fun follow(what: () -> Any?) {
        val made = what()
        var stale = false
        ui.keep {
            if (stale || what() == made) return@keep
            stale = true
            page.post {
                val place = scrollY
                turn(nameOf(page.findFocus()))
                scrollY = place
            }
        }
    }

    private fun stopTyping() {
        val field = page.findFocus() as? EditText ?: return
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(field.windowToken, 0)
        field.clearFocus()
    }

    private fun str(id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)
    private fun wide() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    private fun share() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    // --- The page around the rows ---

    private fun build(ui: TintUi, twoColumns: Boolean): View {
        this.ui = ui
        val gap = if (ui.compact) 10 else 12
        val part = parts.lastOrNull()
        first = ui.column(gap)
        second = if (twoColumns && part == null) ui.column(gap) else first
        // Where there is little height the button itself, beside the page, has to do
        if (part == null && ui.heightDp >= 600f) first.addView(CrownInspectorPreviewView(context).apply {
            // Dark enough that the buttons behind the page aren't taken for it
            background = TintDrawable.card(context, 26f, 0xD0262628.toInt())
            bind(element)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(96)))
        with(element) { if (part == null) describe() else describePart(part) }
        val body = if (second !== first) ui.line(16).apply {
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
        val part = parts.lastOrNull()
        val icon = ui.icon(0, 20)
        if (part != null || from != null) addView(ui.roundButton(R.drawable.gl_ic_back, str(R.string.tint_back_to, backTo())) { back() })
        else addView(ui.line().apply {
            gravity = Gravity.CENTER
            background = TintDrawable.card(context, 14f, Tint.FILL2)
            addView(icon)
        }, LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)))
        val name = Dock.onPicture(ui.text("", 18f, bold = true), ui).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        addView(ui.column().apply {
            addView(Dock.onPicture(ui.text(str(if (part == null) R.string.deck_in_kind else element.kind().name), 12f, Tint.TEXT2), ui))
            addView(name)
        }, share())
        addView(ui.roundButton(R.drawable.gl_ic_x, str(R.string.game_menu_close)) { editor.closeInfoPage() })
        ui.keep {
            val kind = element.kind()
            name.text = if (part == null) str(kind.name) else element.partTitle(part)
            icon.setImageResource(kind.icon)
        }
    }

    private fun footer(ui: TintUi): View = ui.line(10).apply {
        if (parts.isNotEmpty()) {
            addView(ui.button(TintAction(str(R.string.crown_edit_done), TintAction.Style.ACCENT) { back() }), share())
            return@apply
        }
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
        val view = ui.text("", 12f, Tint.TEXT3).apply { setLineSpacing(0f, 1.25f) }
        rows.addView(view, wide())
        ui.keep { view.text = text() }
    }

    /** A short summary line that expands on tap to reveal the full explanation underneath. */
    fun note(summary: () -> CharSequence, detail: () -> CharSequence) {
        var expanded = false
        val lead = ui.text("", 12f, Tint.TEXT2).apply { setLineSpacing(0f, 1.25f) }
        val arrow = ui.icon(R.drawable.gl_ic_chev_down, 14, Tint.TEXT3)
        val body = ui.text("", 12f, Tint.TEXT3).apply {
            setLineSpacing(0f, 1.25f)
            setPadding(0, ui.dp(2), 0, ui.dp(4))
            visibility = View.GONE
        }
        val side = ui.dp(8)
        val head = ui.pressable(ui.line(6).apply {
            minimumHeight = ui.dp(40)
            setPadding(side, ui.dp(4), side, ui.dp(4))
            addView(lead, share())
            addView(arrow)
        }, 0, 12f, false) {
            expanded = !expanded
            arrow.animate().rotation(if (expanded) 180f else 0f).setDuration(180).start()
            body.visibility = if (expanded) View.VISIBLE else View.GONE
        }
        ui.keep {
            lead.text = summary()
            body.text = detail()
        }
        rows.addView(head, wide().apply { leftMargin = -side; rightMargin = -side })
        rows.addView(body, wide())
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
        if (lines == 1) return labelled(str(label), field)
        rows.addView(ui.text(str(label), 14f).apply { setPadding(0, ui.dp(4), 0, 0) }, wide())
        rows.addView(field, wide())
    }

    /** Something chosen elsewhere, shown as what it is now. [onRemove]: what the × beside it does. */
    fun choose(label: CharSequence, get: () -> CharSequence, usable: () -> Boolean = { true }, icon: Int = R.drawable.gl_ic_chev_down,
               onRemove: (() -> Unit)? = null, onClick: () -> Unit) {
        val value = ui.text("", 15f).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val box = ui.pressable(ui.line(8).apply {
            minimumHeight = ui.dp(48)
            setPadding(ui.dp(14), 0, ui.dp(12), 0)
            addView(value, share())
            addView(ui.icon(icon, 16, Tint.TEXT3))
        }, TintUi.FIELD, TintUi.FIELD_RADIUS, false, onClick = onClick)
        ui.keep {
            value.text = get()
            box.contentDescription = "$label, ${value.text}"
            ui.usable(box, usable())
        }
        if (ui.firstFocus == null) ui.firstFocus = box
        if (onRemove == null) return labelled(label, box)
        labelled(label, ui.line(4).apply {
            addView(box, share())
            addView(ui.roundButton(R.drawable.gl_ic_x, str(R.string.deck_in_remove, label), 0) { flush(); onRemove() })
        })
    }

    /** A key to send. [set] also gets the key's name. */
    fun key(label: CharSequence, get: () -> String?, usable: () -> Boolean = { true }, onRemove: (() -> Unit)? = null,
            set: (value: String, name: String) -> Unit = { value, name -> editor.bindKey(element, value, name) }) =
        choose(label, { editor.keyTitle(get()) }, usable, onRemove = onRemove) {
            flush()
            editor.pickKey(get()) { value, name -> once { set(value, name) } }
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

    fun action(label: Int, icon: Int = 0, onClick: () -> Unit) = action(str(label), icon, null, onClick)

    fun action(label: CharSequence, icon: Int, caption: CharSequence?, onClick: () -> Unit) = row(TintRow(label).apply {
        this.icon = icon
        this.caption = caption
        this.onClick = {
            // A field doesn't take what is put in it from elsewhere while it is typed in
            stopTyping()
            flush()
            onClick()
        }
    })

    /** The colour of the glass, and the way back to none. */
    fun glass() {
        val dot = Dot(context)
        fun tile(first: View?, label: Int, onClick: () -> Unit) = ui.pressable(ui.line(10).apply {
            minimumHeight = ui.dp(50)
            setPadding(ui.dp(12), ui.dp(4), ui.dp(8), ui.dp(4))
            if (first != null) addView(first, LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)))
            addView(ui.text(str(label), 13f).apply { maxLines = 2; if (first == null) gravity = Gravity.CENTER }, share())
        }, TintUi.FIELD, TintUi.FIELD_RADIUS, true, onClick = onClick)
        val clear = tile(null, R.string.deck_glass_clear) { once { element.setGlassTint(0) } }
        ui.keep {
            dot.color = element.glassTint
            ui.usable(clear, element.glassTint != 0)
        }
        rows.addView(ui.grid(listOf(
            tile(dot, R.string.deck_glass_tint) {
                flush()
                editor.pickGlassTint(element.glassTint) { color -> once { element.setGlassTint(color) } }
            },
            clear,
        ), 2), wide())
    }

    /** Whether something is drawn under what is there in any case; [saved] is the old colour of that, see-through for no. */
    fun ground(saved: () -> Int, some: Int, set: (Int) -> Unit) =
        switch(R.string.deck_glass_ground, get = { Color.alpha(saved()) != 0 }) {
            // What was saved with an old button also says how visible it is, so from here on it has that by itself
            element.setOverallOpacityPercent(element.getOverallOpacityPercent())
            set(if (it) some else some and 0xFFFFFF)
            element.invalidate()
        }

    // --- What most buttons have ---

    /** With the ratio kept, each of the two takes the other along. */
    fun size(fullRange: () -> Boolean = { element.allowsFullCanvasResize() }) {
        number(R.string.deck_in_width, ::leastWide, { if (fullRange()) mostWide() else reach(mostWide(), element.getElementWidth()) },
            { element.getElementWidth() }, most = ::mostWide) {
            if (element.isAspectRatioLocked()) element.resizeFromWidth(it, edits.startWidth, edits.startHeight)
            else element.resizeTo(it, element.getElementHeight())
        }
        number(R.string.deck_in_height, ::leastHigh, { if (fullRange()) mostHigh() else reach(mostHigh(), element.getElementHeight()) },
            { element.getElementHeight() }, most = ::mostHigh) {
            if (element.isAspectRatioLocked()) element.resizeFromWidth((it.toFloat() * edits.startWidth / edits.startHeight).roundToInt(), edits.startWidth, edits.startHeight)
            else element.resizeTo(element.getElementWidth(), it)
        }
    }

    private fun leastWide() = element.leastWidth(element.getElementWidth(), element.getElementHeight())
    private fun leastHigh() = if (!element.isAspectRatioLocked()) element.heightRange.first
        else (leastWide().toFloat() * element.getElementHeight() / maxOf(1, element.getElementWidth())).roundToInt()
    private fun mostWide() = element.getSliderWidthLimit(element.getElementWidth(), element.getElementHeight())
    private fun mostHigh() = if (!element.isAspectRatioLocked()) element.heightRange.last
        else mostWide() * element.getElementHeight() / maxOf(1, element.getElementWidth())

    fun keepRatio() = switch(R.string.crown_popover_aspect_lock, get = { element.isAspectRatioLocked() }) { element.setAspectRatioLocked(it) }

    /** As far as a button mostly goes, so a finger can hit a size; typing it or the handles take it further. */
    fun reach(limit: Int, now: Int) = minOf(limit, maxOf(ui.dp(320), now))

    fun corners(get: () -> Int, set: (Int) -> Unit) =
        number(R.string.crown_popover_radius, { 0 }, { minOf(element.getElementWidth(), element.getElementHeight()) / 2 }, get, set = set)

    fun textSize(get: () -> Int, set: (Int) -> Unit) = number(R.string.deck_in_text, 10..150, get, set = set)

    fun opacity() {
        number(R.string.crown_popover_opacity, 10..100, { element.getOverallOpacityPercent() }, { "$it%" }) { element.setOverallOpacityPercent(it) }
    }

    fun icon() {
        if (!element.supportsCrownIcon()) return
        choose(str(R.string.crown_ctx_icon), {
            str(when (element.resolvedContentMode()) {
                Element.CROWN_CONTENT_MODE_TEXT -> R.string.crown_content_mode_text
                Element.CROWN_CONTENT_MODE_ICON -> R.string.crown_content_mode_icon
                else -> R.string.crown_content_mode_key
            })
        }) {
            flush()
            editor.openIconWindow(element)
        }
    }

    fun position() {
        number(R.string.deck_in_x, { element.rangeX.first }, { element.rangeX.last }, { element.getElementCentralX() }) { element.setElementCentralX(it) }
        number(R.string.deck_in_y, { element.rangeY.first }, { element.rangeY.last }, { element.getElementCentralY() }) { element.setElementCentralY(it) }
    }

    /** Which of two buttons on top of each other is above. The button leaves the screen for a moment, so only at rest. */
    fun layer() {
        var next: Int? = null
        val bar = ui.slider(str(R.string.deck_in_layer), { 40 }, { 140 }, { next ?: element.layer }, { it.toString() }, inline = true,
            onRest = { v -> next = null; if (v != element.layer) once { element.setElementLayer(v) } },
            onType = { editor.prompts.number(str(R.string.deck_in_layer), 40..140, element.layer) { once { element.setElementLayer(it) } } }) { next = it }
        rows.addView(bar, wide())
    }

    /** Giving this button's look to others. */
    fun styles() {
        action(R.string.deck_in_style_same, R.drawable.gl_ic_copy) { editor.applyStyleToAll(element, true) }
        action(R.string.deck_in_style_all, R.drawable.gl_ic_copy) { editor.applyStyleToAll(element, false) }
    }

    fun name(get: () -> String?, set: (String) -> Unit) = words(R.string.deck_in_name, get, hint = { str(R.string.deck_in_name_hint) }, set = set)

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
        const val LABEL = 84
    }
}
