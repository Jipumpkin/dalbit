// After ui-prototype/build/src/Overlay.html and src_p/Overlay.html; the two pills and the hold gauge after ui-prototype/u2
package com.limelight.ui.tint

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.LayerDrawable
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.limelight.ui.glass.GlassLook
import com.limelight.ui.glass.squircle

/** A tile of the dock. */
class DockTile(val label: CharSequence, val icon: Int, val onClick: () -> Unit) {
    /** What it stands for is in use: a green dot. */
    var on = false
    /** Makes it a tile that is tapped to switch and held to open; the first value is whether it is on. */
    var holdOn: Boolean? = null
    var onHold: (() -> Unit)? = null
    var holdLabel: CharSequence? = null
}

/** A way out of the stream, over the tiles. [ink] is for the tint [fill]: on glass it is white. */
class DockExit(val label: CharSequence, val icon: Int, val ink: Int, val fill: Int, val onClick: () -> Unit)

object Dock {
    /** `rgba(30,30,30,.72)`, the kit's tint over the dock's gradient. */
    const val FILL = 0xB81E1E1E.toInt()
    const val DANGER = 0xB8781C18.toInt()
    const val WARN = 0xB86E4208.toInt()
    /** [Tint.TEXT2] on glass: the clearer that is, the lighter are the words, so that they can be read without a shade (DockGlassTest). */
    val soft: Int get() = (0xC0 + 0x3F * GlassLook.clear.coerceAtLeast(0f)).toInt() shl 24 or 0xFFFFFF

    /**
     * The dock for [ui]'s window: one line of tiles where it is wide, a grid of three where it is tall. Of glass it is one pane with
     * all the tiles on it and a pill for each of the others; without that each of all is a tint. Of [info], what is being streamed, the
     * first gets narrower where there is too little room.
     */
    fun build(ui: TintUi, info: List<YieldLine>, exits: List<DockExit>, tiles: List<DockTile>): View {
        val tall = ui.widthDp < ui.heightDp
        val side = when { ui.compact -> 16; tall -> 24; else -> 40 }
        val room = if (ui.glass != null) DockGlass.ROOM else 0
        val over = if (ui.glass != null) ui.apart else ui.parts
        val dock = ui.column(if (ui.compact) 10 else 14).apply {
            // The tiles are where they are without the pane
            setPadding(ui.dp(side), ui.dp(8), ui.dp(side), ui.dp((if (ui.compact) 14 else 26) - room))
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        }
        dock.addView(View(ui.context).apply {
            background = TintDrawable.card(ui.context, -1f, 0x73FFFFFF)
            over += this
        }, LinearLayout.LayoutParams(ui.dp(44), ui.dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        over += info
        // As wide as its words
        val place = FrameLayout(ui.context).apply {
            addView(ui.yielding(10).apply {
                for (one in info) {
                    addView(one)
                    gives(one) { one.narrowest }
                }
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL or Gravity.START))
        }

        val pills = ui.line(10)
        for (e in exits) pills.addView(exit(ui, e).also { over += it }, if (tall) LinearLayout.LayoutParams(0, ui.dp(48), 1f)
            else LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(48)))
        if (tall) {
            dock.addView(place, wide())
            dock.addView(pills, wide())
        } else {
            dock.addView(ui.line(10).apply {
                addView(place, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(pills)
            }, wide())
        }

        // Room for a label of two lines, more of it with the system's larger text
        val label = if (ui.compact) 12f else 13f
        val gap = if (ui.compact) 8 else 10
        val inLine = if (tall) 3 else tiles.size
        // Four Korean letters fit a line, whatever the system's text size: a word is not broken on a phone's narrow tiles
        val widest = ui.dp(((ui.widthDp - side * 2f - 2 * room - gap * (inLine - 1)) / inLine - 8f) / 4.3f).toFloat()
        val size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, label, ui.context.resources.displayMetrics).coerceAtMost(widest)
        val more = (size - ui.dp(label)).coerceAtLeast(0f) * 2.6f
        val height = ui.dp(when { ui.compact -> 84; tall -> 96; else -> 100 }) + more.toInt()
        val grid = ui.column(gap)
        if (ui.glass != null) {
            grid.setPadding(ui.dp(room), ui.dp(room), ui.dp(room), ui.dp(room))
            solid(grid)
            ui.pane = grid
        }
        dock.addView(grid, wide())
        for (line in tiles.chunked(inLine)) {
            grid.addView(ui.line(gap).apply {
                val labels = ArrayList<TextView>()
                for (t in line) {
                    val view = tile(ui, t, size, labels)
                    if (ui.firstFocus == null) ui.firstFocus = view
                    ui.parts += view
                    addView(view, LinearLayout.LayoutParams(0, height, 1f))
                }
                // Every label keeps the room of the tallest (two lines, or Korean beside Latin), so the icons stay level
                addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                    val tallest = labels.maxOf { it.height }
                    if (labels.any { it.height < tallest }) view.post { for (label in labels) label.minHeight = tallest }
                }
            }, wide())
        }
        // The shadow of the glass is outside of it
        if (ui.glass != null) for (one in ui.apart) {
            letOut(one, dock)
            // Else it is faded as a picture of the size of the view, without that
            one.forceHasOverlappingRendering(false)
        }
        return dock
    }

    /** Nothing between [view] and [top], or that itself, cuts off what is drawn around it. */
    private fun letOut(view: View, top: ViewGroup) {
        var around = view.parent as? ViewGroup
        while (around != null) {
            around.clipChildren = false
            around.clipToPadding = false
            around = if (around === top) null else around.parent as? ViewGroup
        }
    }

    private fun wide() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    /** A tap on it between what can be pressed is not one outside. */
    @SuppressLint("ClickableViewAccessibility")
    private fun solid(view: View) = view.setOnTouchListener { _, _ -> true }

    /** The ground of [info], a pill beside the ways out. [startDp] is what lies before its words. */
    fun ground(ui: TintUi, info: LinearLayout, startDp: Int) {
        // A line of text has more room over its letters than under them
        info.setPadding(ui.dp(startDp), ui.dp(2), ui.dp(20), ui.dp(5))
        info.minimumHeight = ui.dp(48)
        info.background = ui.glass?.pill(info, DockLook.PLAIN) ?: TintDrawable.create(ui.context, -1f, FILL)
        solid(info)
    }

    /** Words straight on the picture, with a shade so they read over a bright one. */
    fun onPicture(text: TextView, ui: TintUi): TextView = text.apply {
        setShadowLayer(6 * resources.displayMetrics.density, 0f, ui.dp(1).toFloat(), 0x99000000.toInt())
    }

    private fun exit(ui: TintUi, e: DockExit): View {
        val pill = ui.line(8).apply {
            gravity = Gravity.CENTER
            val pad = ui.dp(if (ui.compact) 10 else 16)
            setPadding(pad, 0, pad, 0)
            val ink = if (ui.glass != null) Tint.TEXT else e.ink
            addView(ui.icon(e.icon, 18, ink))
            addView(ui.text(e.label, 14f, ink, true).apply { maxLines = 1 })
        }
        ui.pressable(pill, 0, -1f, true) { e.onClick() }
        val ground = ui.glass?.pill(pill, when (e.fill) { DANGER -> DockLook.DANGER; WARN -> DockLook.WARN; else -> DockLook.PLAIN })
        pill.background = LayerDrawable(arrayOf(ground ?: TintDrawable.create(ui.context, -1f, e.fill), pill.background))
        return pill
    }

    /** Pressed, only its icon and name get larger: neither the pane under it nor a ground in the accent colour changes. */
    private fun tile(ui: TintUi, t: DockTile, size: Float, labels: MutableList<TextView>): View {
        val radius = 24f
        val words = ui.column(if (ui.compact) 6 else 8).apply {
            gravity = Gravity.CENTER
            setPadding(ui.dp(4), 0, ui.dp(4), 0)
            addView(ui.icon(t.icon, 24))
            addView(ui.text(t.label, 12f).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
                gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
                maxLines = 2
                labels += this
            })
        }
        val fill = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        val tile: FrameLayout
        if (t.holdOn != null) {
            tile = HoldTile(ui.context, ui.dp(radius).toFloat(), t, bare = ui.glass != null, words, ui.compact)
        } else {
            tile = FrameLayout(ui.context)
            ui.pressable(tile, 0, radius, true, grows = words) { t.onClick() }
            if (ui.glass == null) tile.background = LayerDrawable(arrayOf(TintDrawable.create(ui.context, radius, FILL), tile.background))
        }
        tile.addView(words, fill)
        if (t.on) tile.addView(View(ui.context).apply { background = TintDrawable.card(ui.context, -1f, Tint.OK) },
            FrameLayout.LayoutParams(ui.dp(8), ui.dp(8), Gravity.TOP or Gravity.END).apply {
                topMargin = ui.dp(10)
                rightMargin = ui.dp(10)
            })
        // One thing to the screen reader, with its state
        tile.contentDescription = t.label
        words.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        if (t.holdOn == null) ViewCompat.setAccessibilityDelegate(tile, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = "android.widget.Button"
                if (t.on) { info.isCheckable = true; info.isChecked = true }
            }
        })
        return tile
    }
}

/** A line in which, where there is too little room, one part gets narrower down to its least, and then the next. */
@SuppressLint("ViewConstructor")
class YieldLine(context: Context) : LinearLayout(context) {
    private val giving = ArrayList<Pair<View, () -> Int>>()
    /** How narrow it can get, known once it has been measured. */
    var narrowest = 0
        private set

    /** [part], which is in the line, can get as narrow as [least], in pixels. Those said first do so first. */
    fun gives(part: View, least: () -> Int) {
        giving += part to least
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        for ((part, _) in giving) part.layoutParams.width = ViewGroup.LayoutParams.WRAP_CONTENT
        val shown = (0 until childCount).map(::getChildAt).filter { it.visibility != GONE }
        var wide = paddingLeft + paddingRight + (dividerDrawable?.intrinsicWidth ?: 0) * (shown.size - 1).coerceAtLeast(0)
        for (part in shown) {
            part.measure(getChildMeasureSpec(free, 0, part.layoutParams.width), free)
            wide += part.measuredWidth
        }
        var over = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) 0 else wide - MeasureSpec.getSize(widthMeasureSpec)
        narrowest = wide
        for ((part, least) in giving) {
            if (part.visibility == GONE) continue
            val most = (part.measuredWidth - least()).coerceAtLeast(0)
            narrowest -= most
            val less = over.coerceIn(0, most)
            if (less > 0) part.layoutParams.width = part.measuredWidth - less
            over -= less
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

/**
 * A tile with two uses: a tap switches it (accent when on), holding it opens something. While it is
 * held a bar near its lower edge fills up and the [words] make room for that, so it shows that more
 * happens at the end; let go halfway and nothing does. The keyboard's and gamepad's confirm key work the
 * same, and a right click opens at once. [bare]: it lies on glass and has no ground of its own while it is off.
 */
@SuppressLint("ViewConstructor")
class HoldTile(context: Context, private val radius: Float, private val tile: DockTile, bare: Boolean,
               private val words: View, compact: Boolean) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private val off = if (bare) 0 else Dock.FILL
    private val ground = (if (bare) TintDrawable(0, radius, 0, 0) else TintDrawable(off, radius)).apply { setDensity(density) }
    private val accentPath = Path()
    private val groove = Path()
    private val edge = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = density }
    private val side = (if (compact) 18 else 20) * density
    private val accentInset = (if (compact) 4 else 6) * density
    private val barThick = (if (compact) 5 else 6) * density
    private val barPad = (if (compact) 3 else 4) * density
    private val under = accentInset + barPad
    internal var accentTopPx = 0f
        private set
    internal var accentBottomPx = 0f
        private set
    internal var barTopPx = 0f
        private set
    internal var barBottomPx = 0f
        private set

    private var on = tile.holdOn == true
    private var colour = if (on) 1f else 0f
    private var colouring: ValueAnimator? = null
    /** How full the bar is, and how much there is of it, 0 to 1. */
    internal var level = 0f
        private set
    internal var seen = 0f
        private set
    private var steppedAt = 0L
    private var downAt = 0L
    private var holding = false

    init {
        val press = TintPressDrawable(0, Tint.PRESS, radius, density)
        background = LayerDrawable(arrayOf(ground, press))
        TintPress(this, press, TintPress.HIGH, TintPress.WIDE, words)
        setWillNotDraw(false)
        isClickable = true
        isLongClickable = true
        isFocusable = true
        if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
        if (android.os.Build.VERSION.SDK_INT >= 23) setOnContextClickListener { open(); true }
        paintGround()
        ViewCompat.setAccessibilityDelegate(this, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = "android.widget.Switch"
                info.isCheckable = true
                info.isChecked = on
                info.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                    AccessibilityNodeInfoCompat.ACTION_LONG_CLICK, tile.holdLabel))
            }
        })
    }

    private fun paintGround() {
        invalidate()
    }

    private fun switch() {
        on = !on
        colouring?.cancel()
        colouring = ValueAnimator.ofFloat(colour, if (on) 1f else 0f).apply {
            duration = 200
            addUpdateListener { colour = it.animatedValue as Float; paintGround() }
            start()
        }
        tile.onClick()
    }

    private fun open() {
        stop(false)
        tile.onHold?.invoke()
    }

    private fun hold() {
        if (holding) return
        holding = true
        downAt = SystemClock.uptimeMillis()
        isPressed = true
        steppedAt = downAt
        removeCallbacks(step)
        postOnAnimation(step)
        postDelayed(full, TAP_MS + FILL_MS)
    }

    /** By the clock and not an animator: where the system has no animations, the bar still says how long to hold. */
    private val step = Runnable { step() }

    private fun step() {
        val now = SystemClock.uptimeMillis()
        val passed = now - steppedAt
        steppedAt = now
        // A tap is over before anything shows
        val filling = if (holding) now - downAt - TAP_MS else -1L
        if (filling >= 0) {
            level = (filling / FILL_MS.toFloat()).coerceAtMost(1f)
            seen = maxOf(seen, (filling / COME_MS).coerceAtMost(1f))
            show()
        } else if (seen > 0f) {
            if (level > 0f) level = (level - passed / EMPTY_MS).coerceAtLeast(0f)
            else seen = (seen - passed / GO_MS).coerceAtLeast(0f)
            show()
        }
        if (holding || seen > 0f) postOnAnimation(step)
    }

    private fun show() {
        words.translationY = -LIFT * density * seen * (2 - seen)
        invalidate()
    }

    private val full = Runnable {
        if (!holding) return@Runnable
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        open()
    }

    /** Let go: a tap if [counts] and it was short; otherwise the bar only runs out. */
    private fun stop(counts: Boolean) {
        if (!holding) return
        holding = false
        isPressed = false
        removeCallbacks(full)
        if (counts && SystemClock.uptimeMillis() - downAt < TAP_MS) performClick()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        // The right button is the context click
        if (event.actionMasked == MotionEvent.ACTION_DOWN && event.isFromSource(android.view.InputDevice.SOURCE_MOUSE)
            && event.buttonState and MotionEvent.BUTTON_PRIMARY == 0) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> hold()
            MotionEvent.ACTION_MOVE -> {
                val slack = 12 * density
                if (event.x < -slack || event.y < -slack || event.x > width + slack || event.y > height + slack) stop(false)
            }
            MotionEvent.ACTION_UP -> stop(true)
            MotionEvent.ACTION_CANCEL -> stop(false)
        }
        return true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode !in CONFIRM) return super.onKeyDown(keyCode, event)
        if (event.repeatCount == 0) hold()
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode !in CONFIRM) return super.onKeyUp(keyCode, event)
        stop(!event.isCanceled)
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        switch()
        return true
    }

    /** From the screen reader. */
    override fun performLongClick(): Boolean {
        open()
        return true
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) stop(false)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(full)
        removeCallbacks(step)
        colouring?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        accentTopPx = accentInset
        accentBottomPx = h - accentInset
        squircle(accentPath, accentInset, accentTopPx, w - accentInset, accentBottomPx,
            (radius - accentInset).coerceAtLeast(0f))
        barBottomPx = h - under
        barTopPx = barBottomPx - barThick
        squircle(groove, side, barTopPx, w - side, barBottomPx, -1f)
        // The line lies around it
        val out = density / 2
        squircle(edge, side - out, barTopPx - out, w - side + out, barBottomPx + out, -1f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (colour > 0f && !accentPath.isEmpty) {
            paint.style = Paint.Style.FILL
            paint.color = ColorUtils.setAlphaComponent(Tint.ACCENT, ((Tint.ACCENT ushr 24) * colour).toInt())
            canvas.drawPath(accentPath, paint)
        }
        if (seen <= 0f) return
        paint.style = Paint.Style.FILL
        paint.color = faded(GROOVE)
        canvas.drawPath(groove, paint)
        paint.style = Paint.Style.STROKE
        paint.color = faded(EDGE)
        canvas.drawPath(edge, paint)
        if (level <= 0f) return
        paint.style = Paint.Style.FILL
        paint.color = faded(-1)
        // It comes in from the left, with its round end first
        canvas.save()
        canvas.clipPath(groove)
        canvas.translate(-(width - 2 * side) * (1 - level), 0f)
        canvas.drawPath(groove, paint)
        canvas.restore()
    }

    private fun faded(color: Int) = ColorUtils.setAlphaComponent(color, ((color ushr 24) * seen).toInt())

    private companion object {
        val CONFIRM = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_SPACE)
        /** Let go before this it is a tap; then the bar comes, and is full after [FILL_MS]. */
        const val TAP_MS = 140L
        const val FILL_MS = 440L
        const val COME_MS = 80f
        const val EMPTY_MS = 180f
        const val GO_MS = 120f
        /** In dp: how far the words go up while the bar shows. */
        const val LIFT = 5
        const val GROOVE = 0x73000000
        const val EDGE = 0x42FFFFFF
    }
}
