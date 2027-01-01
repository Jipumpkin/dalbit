package com.limelight.ui.tint

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.ui.geometry.Rect
import com.limelight.Game
import com.limelight.R
import com.limelight.ui.StreamBackdrop
import com.limelight.ui.UiDismissKeyHandler
import com.limelight.ui.glass.GlassSupport
import com.limelight.ui.glass.MenuFeel
import com.limelight.ui.glass.WindowMotion
import com.limelight.ui.glass.WindowMotion.Calm
import kotlin.math.abs
import kotlin.math.roundToInt

/** What lies between the stream and a page. DEEP is for where bright letters would show through: over the layout editor, or behind many rows. */
enum class TintGround {
    SCRIM, DARK, DEEP, DOCK, RIGHT, LEFT;

    /** The page is a window in the middle of the screen. */
    internal val middle get() = this == SCRIM || this == DARK || this == DEEP
}

/**
 * One page of a [TintWindow]. [build] makes its view for the window's size, and makes it again when
 * the size changes, so it must read the current values each time.
 */
class TintPage(
    val ground: TintGround = TintGround.SCRIM,
    /** Back, Esc and the gamepad's B; null closes the window. */
    val onBack: Runnable? = null,
    /** False: only its own buttons leave it. */
    val cancelable: Boolean = true,
    /** The window went away without a choice being made. */
    val onCancel: Runnable? = null,
    /** Pages with a name take the focus back to where it was on them. */
    val name: String? = null,
    val build: (TintUi) -> View,
)

/**
 * The window that menus over the stream are shown in. It covers the whole screen, so no touch, key or
 * gamepad input reaches the stream under it, and it stays up while one page follows another.
 *
 * When it closes it lets go of the input at once and only then fades, so an action that waits for the
 * stream's window to have the focus back runs without delay. Asked for again on its way, it turns round where it is.
 *
 * A dock opened with a button on the stream grows out of that and goes back into it; opened in any other way it comes up from
 * the edge of the screen. With [glass] its tiles lie on a pane of that, which is what the button turns into, and so do the panels.
 *
 * What is in the middle moves as the windows of the other screens do ([WindowMotion]): it pops up over the page before it, and
 * another one takes its place in the same ground.
 */
class TintWindow internal constructor(base: Context, private val glass: DockGlass?) : Dialog(base, R.style.TintWindow) {
    constructor(base: Context) : this(base, null)

    private fun colour(argb: Int) = Shade(View(context).apply { setBackgroundColor(argb) }, brisk = true)
    private val scrim = colour(0x47000000)
    private val dark = colour(0x8C000000.toInt())
    private val deep = colour(0xBF000000.toInt())
    private val dock = EdgeGradientView(context).apply {
        edge = EdgeGradientView.Edge.BOTTOM
        faint = glass != null
    }
    private val side = EdgeGradientView(context)
    private val sideBackdrop: StreamBackdrop? = if (Build.VERSION.SDK_INT >= 31 && GlassSupport.blur) {
        var c: Context? = base
        while (c is android.content.ContextWrapper && c !is Game) c = c.baseContext
        (c as? Game)?.streamBackdrop
    } else null
    private val docked = Shade(dock)
    private val sided = Shade(side)
    private val shades = listOf(scrim, dark, deep, docked, sided)
    private val drop = TintDrop(context).also { it.glass = glass }
    /** In its overlay is the page that a window came over. Nothing there takes a finger or the focus. */
    private val behind = FrameLayout(context)
    private val holder = FrameLayout(context)
    private val root = Root(context)

    private val ticker = Ticker(context, ::step)
    private var sheet: Sheet? = null
    /** Pages that went before, on their way out. */
    private val leaving = ArrayList<Sheet>()
    private var home: Home? = null
    private var closing = false
    /** Until then a finger does nothing. */
    private var deaf = 0L
    /** Which of a page's views had the focus, counted in order, by the page's name. */
    private val lastFocus = HashMap<String, Int>()

    /** On show and taking input. */
    val isOpen: Boolean get() = isShowing && !closing

    /** Something that lies between the stream and a page. */
    private class Shade(val view: View, brisk: Boolean = false) {
        private val there = Dim(brisk)
        val still get() = there.still

        fun turn(on: Boolean) { there.on = on }

        fun clear() {
            there.on = false
            there.settle()
            view.alpha = 0f
        }

        fun step(t: Double) {
            if (there.still) return
            there.step(t)
            view.alpha = there.x.toFloat()
        }
    }

    /** What is in the middle: one page after another can be in it. [wide], [high]: how large the words of the last one are. */
    private class Middle {
        val motion = WindowMotion()
        var wide = 0
        var high = 0
    }

    /** A page, its view once the window has a size, and how far it is in. */
    private class Sheet(var page: TintPage, val middle: Middle?) {
        var view: View? = null
        var ui: TintUi? = null
        /** Of the dock and of what is at the side. */
        val motion = SheetMotion()
        /** Another page is in its [middle] now: only its words are left. */
        var last = false
        /** It comes into a [middle] that is there, which does not yet know how large it is. */
        var arrives = false
        /** What it is in the overlay of on its way out. */
        var over: ViewGroup? = null
        /** Not null: it comes out of the button, or goes back into it. */
        var grow: DockMotion? = null
        /** Where it and what it is made of lie in the window; null after a layout. */
        var box: Rect? = null
        val parts = ArrayList<Pair<View, Rect>>()
        val apart = ArrayList<Pair<View, Rect>>()
        /** It is drawn by where it lies, so not before that is known. */
        val waits get() = view != null && (arrives || box == null && (grow != null || ui?.pane != null))

        fun turn(open: Boolean) {
            middle?.motion?.turn(open)
            grow?.turn(open)
            if (grow == null) motion.turn(open)
            else if (open) { motion.turn(true); motion.settle() }
        }

        val still get() = if (middle != null) middle.motion.still else motion.still && grow?.still != false
        val gone get() = view == null || when {
            middle == null -> motion.gone || grow?.let { !it.open && it.still } == true
            last -> middle.motion.shape().gone == 0f || middle.motion.unseen
            else -> !middle.motion.open && middle.motion.unseen
        }
    }

    /** The button on the stream that the window was opened with, as opaque as it is at rest. It is the dock while that is up. */
    private class Home(val button: View, private val rest: Float) {
        private val away = Calm(0.004)
        val still get() = away.still
        val shown get() = button.isShown && button.isEnabled && button.width > 0

        fun hide(on: Boolean, atOnce: Boolean = false) {
            away.to = if (on) 1.0 else 0.0
            if (!atOnce) return
            away.settle()
            button.alpha = rest * (1 - away.x).toFloat()
        }

        fun step(t: Double) {
            if (away.still) return
            away.step(t, TintFeel.response(away.to == 1.0))
            button.alpha = rest * (1 - away.x).toFloat()
        }

        /** How opaque what comes out of it is, [far] from it. */
        fun solid(far: Float) = rest + (1 - rest) * far
    }

    init {
        val fill = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        for (v in shades.map { it.view }) {
            v.alpha = 0f
            v.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            root.addView(v, fill)
        }
        root.addView(drop, fill)
        root.addView(behind, fill)
        root.addView(holder, fill)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(root)
        val w = window ?: return
        w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        w.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        w.setWindowAnimations(0)
        if (Build.VERSION.SDK_INT >= 28) {
            w.attributes = w.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30)
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false)
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }

    /** Shows [next], opening the window if it is not up. [from]: the button on the stream that asked for it. */
    @JvmOverloads
    fun present(next: TintPage, from: View? = null) {
        rememberFocus()
        val fresh = !isShowing
        if (!isOpen && !open()) return
        if (!isShowing) return
        val before = sheet
        // The same page again, or one that is still on its way out: it goes on from where it is
        fun same(s: Sheet) = next.name != null && s.page.name == next.name && s.page.ground == next.ground
        // One window that follows another takes over what that is in
        val into = before?.middle?.takeIf { next.ground.middle && before.ui?.words != null && !it.motion.unseen }
        val now = before?.takeIf(::same) ?: (if (into == null) leaving.find { !it.last && same(it) } else null)
            ?: Sheet(next, into ?: if (next.ground.middle) Middle() else null)
        now.page = next
        if (before != null && before !== now) leave(before, now)
        leaving.remove(now)
        sheet = now
        if (fresh && from != null && next.ground == TintGround.DOCK) {
            home = Home(from, from.alpha)
            now.grow = DockMotion()
        }
        // The second tap of a double one was for the button or the page that was there before. Here it could be on anything, or beside it
        if (now !== before && (before != null || home != null)) deaf = SystemClock.uptimeMillis() + MenuFeel.Deaf
        now.turn(true)
        glass?.open(::redrawGlass)
        scrim.turn(next.ground == TintGround.SCRIM)
        dark.turn(next.ground == TintGround.DARK)
        deep.turn(next.ground == TintGround.DEEP)
        docked.turn(next.ground == TintGround.DOCK)
        val edge = resolvedEdge(next.ground)
        if (edge != null) {
            val isSheet = edge == EdgeGradientView.Edge.BOTTOM || edge == EdgeGradientView.Edge.TOP
            if (edge != side.edge || side.sheet != isSheet) {
                sided.clear()
                side.edge = edge
                side.sheet = isSheet
                side.requestLayout()
            }
        }
        sided.turn(edge != null)
        side.setBlurBackdrop(sideBackdrop, edge != null)
        // With a grown dock it hides once that is drawn over it
        if (now.grow == null || now.view != null) home?.hide(next.ground == TintGround.DOCK)
        // Otherwise the window's size brings it in
        if (root.width > 0) place() else ticker.go()
    }

    /** False: there is nothing to open it over. */
    private fun open(): Boolean {
        val owner = (context as? android.content.ContextWrapper)?.baseContext as? Activity
        if (owner != null && (owner.isFinishing || owner.isDestroyed)) return false
        if (closing) {
            closing = false
            window?.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
            return true
        }
        // Not focusable until the bars are hidden, so they don't come up with the window
        window?.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        window?.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        show()
        hideBars()
        window?.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        return true
    }

    @Suppress("DEPRECATION")
    private fun hideBars() {
        val w = window ?: return
        if (Build.VERSION.SDK_INT >= 30) {
            w.insetsController?.let {
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                it.hide(WindowInsets.Type.systemBars())
            }
        } else {
            w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }

    /** Puts the current page's view in, made for the window's size now. It stands where the one before it stood. */
    private fun place() {
        val now = sheet ?: return
        // The same page for another size: keep the place on it
        rememberFocus()
        val d = context.resources.displayMetrics.density
        val ui = TintUi(context, this, (root.width - holder.paddingLeft - holder.paddingRight) / d,
            (root.height - holder.paddingTop - holder.paddingBottom) / d)
        ui.glass = glass
        val view = now.page.build(ui)
        takeOut(now)
        if (now.view != null && !now.arrives) now.middle?.motion?.fits()
        holder.removeAllViews()
        // The shadow of a window that is still small lies where its larger one will
        holder.clipChildren = now.middle == null
        holder.clipToPadding = now.middle == null
        holder.addView(view)
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (now !== sheet || now.view !== view) return@addOnLayoutChangeListener
            now.box = null
            now.middle?.let { fit(now, it) }
            if (now.waits) ticker.go()
        }
        now.view = view
        now.ui = ui
        now.box = null
        draw(now)
        ticker.go()
        val first = now.page.name?.let { lastFocus[it] }?.let { focusables(view).getOrNull(it) } ?: ui.firstFocus
        if (first != null) {
            if (Build.VERSION.SDK_INT >= 26) first.isFocusedByDefault = true
            // With a keyboard or gamepad in use, start where a choice is made, not on the back button
            view.post { if (!view.isInTouchMode && sheet?.view === view) first.requestFocus() }
        }
    }

    /** The game's picture is a new one, or the glass moves over it. */
    private fun redrawGlass() {
        drop.invalidate()
        sheet?.ui?.let(::redrawGlass)
        for (old in leaving) old.ui?.let(::redrawGlass)
    }

    private fun redrawGlass(ui: TintUi) {
        ui.apart.forEach(View::invalidate)
        ui.plate?.invalidate()
    }

    private fun focusables(view: View): List<View> = view.getFocusables(View.FOCUS_FORWARD)

    private fun rememberFocus() {
        val name = sheet?.page?.name ?: return
        val view = sheet?.view ?: return
        val at = focusables(view).indexOf(view.findFocus() ?: return)
        if (at >= 0) lastFocus[name] = at
    }

    /** The page before goes, taking no more input: under a window, and over anything else. */
    private fun leave(before: Sheet, now: Sheet) {
        val view = before.view ?: return
        val middle = before.middle
        if (middle != null && middle === now.middle) {
            now.arrives = true
            // Nobody has seen it: what was there before it is still the last
            if (before.arrives) return
            for (old in leaving.filter { it.last && it.middle === middle }) {
                takeOut(old)
                leaving.remove(old)
            }
            before.ui?.words?.let {
                middle.wide = it.width
                middle.high = it.height
            }
            before.last = true
            before.ui?.plate?.visibility = View.INVISIBLE
            middle.motion.swap()
        } else if (middle != null) middle.motion.turn(false)
        else before.motion.fade()
        val over = if (now.middle != null && !before.last) behind else root
        over.overlay.add(view)
        before.over = over
        leaving += before
    }

    private fun takeOut(old: Sheet) {
        old.view?.let { old.over?.overlay?.remove(it) }
        old.over = null
    }

    /** [now] has been laid out: what it is in starts from the size it had with the page before. */
    private fun fit(now: Sheet, middle: Middle) {
        val words = now.ui?.words
        if (words != null && now.arrives) {
            middle.motion.resized(middle.wide - words.width, middle.high - words.height, other = true)
            // No later frame would put it right
            if (ticker.off) middle.motion.settle()
        }
        now.arrives = false
        middle.wide = words?.width ?: 0
        middle.high = words?.height ?: 0
        draw(now)
    }

    /** Everything goes on by [t] seconds. True as long as something moves. */
    private fun step(t: Double): Boolean = go(t).also { glass?.moves(it) }

    private fun go(t: Double): Boolean {
        for (shade in shades) shade.step(t)
        for (old in leaving) if (!old.last) advance(old, t)
        val now = sheet
        if (now != null) advance(now, t)
        // They go by what the others are in
        for (old in leaving) if (old.last) draw(old)
        for (old in leaving.filter { it.gone }) {
            leaving.remove(old)
            takeOut(old)
            if (old.ui?.pane != null && sheet?.page?.ground != TintGround.DOCK) drop.hide()
        }
        home?.step(t)
        if (closing && now?.gone != false && leaving.isEmpty() && shades.all { it.still }) {
            finishClosing()
            return false
        }
        return now != null && now.view != null && (!now.still || now.waits && root.windowVisibility == View.VISIBLE) || leaving.isNotEmpty() || shades.any { !it.still } || home?.still == false
    }

    private fun advance(some: Sheet, t: Double) {
        val view = some.view ?: return
        // What grows needs to know how large it gets, and a pane is drawn where the tiles are
        if ((some.grow != null || some.ui?.pane != null) && some === sheet && !measure(some, view)) return
        if (some.arrives) return
        some.middle?.motion?.step(t)
        some.grow?.step(t)
        some.motion.step(t)
        draw(some)
    }

    private fun isPortraitRoot(): Boolean = root.height > root.width

    private fun resolvedEdge(ground: TintGround): EdgeGradientView.Edge? = when (ground) {
        TintGround.RIGHT -> if (isPortraitRoot()) EdgeGradientView.Edge.BOTTOM else EdgeGradientView.Edge.RIGHT
        TintGround.LEFT -> if (isPortraitRoot()) EdgeGradientView.Edge.TOP else EdgeGradientView.Edge.LEFT
        else -> null
    }

    /** Shows [some] as far in as it is. */
    private fun draw(some: Sheet) {
        val view = some.view ?: return
        some.middle?.let { return drawMiddle(some, view, it) }
        val motion = some.motion
        val grow = some.grow
        val off = SIDE_DP * context.resources.displayMetrics.density * motion.off
        if (some.ui?.pane != null) redrawGlass()
        if (grow != null) {
            view.alpha = if (some.box == null && some === sheet) 0f else motion.all
            if (some.box != null) grown(some, view, grow)
            return
        }
        when (some.page.ground) {
            TintGround.RIGHT -> if (isPortraitRoot()) {
                view.translationX = 0f
                view.translationY = off
            } else {
                view.translationY = 0f
                view.translationX = off
            }
            TintGround.LEFT -> if (isPortraitRoot()) {
                view.translationX = 0f
                view.translationY = -off
            } else {
                view.translationY = 0f
                view.translationX = -off
            }
            TintGround.DOCK -> {
                view.translationY = off
                if (some.ui?.pane != null) {
                    val box = some.box
                    if (box != null) drop.show(box.translate(0f, off), DockGlass.CORNER * context.resources.displayMetrics.density, motion.all, 0f, null)
                    else if (some === sheet) {
                        view.alpha = 0f
                        return
                    }
                }
            }
            else -> {}
        }
        view.alpha = motion.all
    }

    /** All of it is as large as [WindowMotion] says. Its words hang at the top of the ground and end where that ends. */
    private fun drawMiddle(some: Sheet, view: View, middle: Middle) {
        val now = middle.motion.shape()
        view.scaleX = now.size
        view.scaleY = now.size
        val words = some.ui?.words
        if (words == null) {
            view.alpha = now.there
            return
        }
        // Not a picture of all of it that is faded: that would end where the view does, and cut off the shadow
        if (!some.last) some.ui?.plate?.show(now.there, now.more.width, now.more.height)
        (view as? ViewGroup)?.clipChildren = now.more.width <= 0f && now.more.height <= 0f
        val ink = if (some.last) now.gone else now.ink
        // The first frame has enough to do with the glass, and nobody would see them in it yet
        val seen = (ink * now.there).let { if (it < FAINT) 0f else it }
        words.alpha = seen
        // As a picture while it moves: every letter would be drawn anew for each size
        val layer = if (seen > 0f && (now.moves || ink < 1f)) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE
        if (words.layerType != layer) words.setLayerType(layer, null)
        val wide = middle.wide + now.more.width
        val high = middle.high + now.more.height
        words.translationY = ((words.height - high) / 2).roundToInt().toFloat()
        words.clipBounds = if (wide >= words.width && high >= words.height) null else {
            val side = ((words.width - wide) / 2).roundToInt().coerceAtLeast(0)
            android.graphics.Rect(side, 0, words.width - side, high.roundToInt().coerceIn(0, words.height))
        }
    }

    /** Looks up where [some] and its parts are. False before they have been laid out. */
    private fun measure(some: Sheet, view: View): Boolean {
        if (some.box != null) return true
        if (view.width == 0 || view.isLayoutRequested || view.parent !== holder) return false
        val at = android.graphics.Rect()
        fun place(v: View): Rect {
            at.set(0, 0, v.width, v.height)
            root.offsetDescendantRectToMyCoords(v, at)
            return Rect(at.left.toFloat(), at.top.toFloat(), at.right.toFloat(), at.bottom.toFloat())
        }
        some.parts.clear()
        some.apart.clear()
        some.ui?.apart?.mapTo(some.apart) { it to place(it) }
        some.ui?.parts?.mapTo(some.parts) { it to place(it) }
        some.ui?.pane?.let {
            some.box = place(it)
            return true
        }
        // Around the tiles, not around the room beside them
        val out = OUT * context.resources.displayMetrics.density
        some.box = place(view).let {
            Rect(it.left + view.paddingLeft - out, it.top, it.right - view.paddingRight + out, it.bottom - view.paddingBottom + out)
        }
        return true
    }

    private val spot = IntArray(2)

    /** The dock on its way out of the button or back: the drop, and on it what there already is ground for. */
    private fun grown(some: Sheet, view: View, grow: DockMotion) {
        val home = home ?: return
        val menu = some.box ?: return
        val d = context.resources.displayMetrics.density
        val button = home.button
        val parent = button.parent as? View ?: return
        parent.getLocationOnScreen(spot)
        val x = spot[0] + button.x
        val y = spot[1] + button.y
        root.getLocationOnScreen(spot)
        val rest = Rect(x - spot[0], y - spot[1], x - spot[0] + button.width, y - spot[1] + button.height)
        // As large as the press just now makes it
        val more = rest.width * (button.scaleX - 1) / 2
        val pane = some.ui?.pane != null
        val shape = grow.shape(rest, rest.inflate(more), menu, (if (pane) DockGlass.CORNER else CORNER) * d)
        // Back in the button it draws itself together a little. By its share of a menu this wide that would leave nothing of it
        val box = if (grow.far < 0) rest.inflate(rest.width * grow.far * 2) else if (!pane) shape.box else shape.box.let {
            // A pane is seen to the end. As wide as it is, what it swings over would reach the edge of the screen
            Rect(menu.left - TintFeel.little(menu.left - it.left, SWING * d), it.top, menu.right + TintFeel.little(it.right - menu.right, SWING * d), it.bottom)
        }

        // It hangs at the side of the drop that is near the button, and is cut off at the other
        val atX = (((rest.center.x - menu.left) / menu.width - 0.5f) * 1.2f + 0.5f).coerceIn(0f, 1f)
        val fromX = menu.left + atX * menu.width
        val toX = box.left + atX * box.width
        // As high as the drop, so nothing hangs out of it above or below
        val size = box.height / menu.height
        view.pivotX = fromX - holder.left - view.left
        view.pivotY = menu.center.y - holder.top - view.top
        view.scaleX = size
        view.scaleY = size
        view.translationX = toX - fromX
        view.translationY = box.center.y - menu.center.y
        val arrived = grow.open && grow.still
        for ((part, at) in some.parts) {
            // How far inside the drop it is, at the side where that is least
            val inside = minOf(toX + (at.left - fromX) * size - box.left, box.right - toX - (at.right - fromX) * size,
                box.center.y + (at.top - menu.center.y) * size - box.top, box.bottom - box.center.y - (at.bottom - menu.center.y) * size)
            part.alpha = if (arrived) 1f else shape.ink * TintFeel.part((inside / d).toDouble(), -8.0, 6.0).toFloat()
        }
        // The pills over the pane come once it is nearly there and under them, and go first
        val late = TintFeel.part(grow.far.toDouble(), 0.5, 0.95)
        for ((part, at) in some.apart) {
            val under = minOf(toX + (at.left - fromX) * size - box.left, box.right - toX - (at.right - fromX) * size)
            part.alpha = if (arrived) 1f else (late * TintFeel.part((under / d).toDouble(), -24.0, 0.0)).toFloat()
        }
        // Tiles with a ground of their own need no drop any more; the pane is what it was to become
        val there = if (pane) 1f else 1 - TintFeel.part(grow.far.toDouble(), 0.78, 1.0).toFloat()
        drop.show(box, minOf(shape.r, box.height / 2), there * home.solid(grow.away) * some.motion.all, shape.own, button, grow.away)
        if (some === sheet) home.hide(grow.open || !grow.still, atOnce = grow.far < 0.5f)
    }

    /** Lets the input go, runs [then], and goes away: the dock into the button it came from, the others the way they came. */
    fun close(then: Runnable? = null) = close(then, false)

    /** @param down the dock was pulled down, and goes there */
    private fun close(then: Runnable?, down: Boolean) {
        if (!isOpen) {
            then?.run()
            return
        }
        closing = true
        window?.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        sheet?.let {
            wayHome(it, down)
            it.turn(false)
        }
        if (sheet?.grow == null) home?.hide(false)
        for (shade in shades) shade.turn(false)
        ticker.go()
        then?.run()
    }

    /** At rest a dock can go either way: into the button if there is one, unless it is pulled down. */
    private fun wayHome(now: Sheet, down: Boolean) {
        if (now.page.ground != TintGround.DOCK) return
        val back = !down && home?.shown == true
        if (!back && now.grow?.still == true) {
            now.grow = null
            if (now.ui?.pane == null) drop.hide()
        } else if (back && now.grow == null && now.motion.there) {
            now.grow = DockMotion().apply { turn(true); settle() }
        }
    }

    private fun finishClosing() {
        if (!closing) return
        super.dismiss()
        afterDismiss()
    }

    /** At once, without fading; for when the screen under it goes away. */
    override fun dismiss() {
        super.dismiss()
        afterDismiss()
    }

    private fun afterDismiss() {
        ticker.stop()
        closing = false
        sheet = null
        leaving.forEach(::takeOut)
        leaving.clear()
        home?.hide(false, atOnce = true)
        home = null
        lastFocus.clear()
        holder.removeAllViews()
        drop.hide()
        side.setBlurBackdrop(null, false)
        glass?.close()
        for (shade in shades) shade.clear()
    }

    /** Closes without a choice: a tap outside, or Back on a page that has nothing before it. */
    fun cancelPage() = cancelPage(false)

    private fun cancelPage(down: Boolean) {
        val p = sheet?.page ?: return
        if (!p.cancelable) return
        close(p.onCancel, down)
    }

    private fun goBack() {
        if (!isOpen) return
        val p = sheet?.page ?: return
        if (p.onBack != null) p.onBack.run() else cancelPage()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (UiDismissKeyHandler.handle(event.action, event.keyCode, { if (!event.isCanceled) goBack() })) return true
        return super.dispatchKeyEvent(event)
    }

    /** Where the system's back gesture arrives when it is not sent as a key. */
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = goBack()

    @SuppressLint("ViewConstructor")
    private inner class Root(context: Context) : FrameLayout(context) {
        init {
            // Outside the page
            setOnClickListener { cancelPage() }
            isFocusable = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
        }

        // --- Pulling the dock back down: like the swipe that opens it, it goes at once, not with the finger ---

        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var pulling = false

        /** True once the finger clearly goes down. */
        private fun pulls(ev: MotionEvent): Boolean {
            val page = sheet?.page
            if (page?.ground != TintGround.DOCK || !page.cancelable || !isOpen) return false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x
                    downY = ev.y
                    pulling = false
                }
                MotionEvent.ACTION_MOVE -> if (ev.y - downY > slop && ev.y - downY > abs(ev.x - downX)) pulling = true
            }
            return pulling
        }

        // --- A page on its way in takes a touch where it will lie, not where it is just now ---

        private var coming: View? = null
        private var taken = false
        private var heard = true

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            val down = ev.actionMasked == MotionEvent.ACTION_DOWN
            if (down) heard = ev.eventTime >= deaf
            if (!heard) return true
            if (down) coming = if (isOpen && sheet?.still == false) sheet?.view else null
            val view = coming ?: return super.dispatchTouchEvent(ev)
            // Not laid out yet, or made anew since: this touch means nothing
            if (view.width == 0 || view.parent !== holder) return true
            if (down) {
                pulls(ev)
                taken = inPlace(view, ev) && pass(view, ev)
            } else if (taken && pulls(ev)) {
                taken = false
                val cancel = MotionEvent.obtain(ev)
                cancel.action = MotionEvent.ACTION_CANCEL
                pass(view, cancel)
                cancel.recycle()
            } else if (taken) {
                pass(view, ev)
            }
            if (!taken) onTouchEvent(ev)
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) coming = null
            return true
        }

        private fun inPlace(view: View, ev: MotionEvent): Boolean {
            val x = ev.x - holder.left - view.left
            val y = ev.y - holder.top - view.top
            return x >= 0 && y >= 0 && x < view.width && y < view.height
        }

        private fun pass(view: View, ev: MotionEvent): Boolean {
            val there = MotionEvent.obtain(ev)
            there.offsetLocation(-(holder.left + view.left).toFloat(), -(holder.top + view.top).toFloat())
            return view.dispatchTouchEvent(there).also { there.recycle() }
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = pulls(ev)

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(ev: MotionEvent): Boolean {
            val was = pulling
            if (!pulls(ev)) return super.onTouchEvent(ev)
            if (!was) {
                // Not a tap outside any more
                val cancel = MotionEvent.obtain(ev)
                cancel.action = MotionEvent.ACTION_CANCEL
                super.onTouchEvent(cancel)
                cancel.recycle()
            }
            if (ev.actionMasked != MotionEvent.ACTION_CANCEL && ev.y - downY > PULL_DP * resources.displayMetrics.density) cancelPage(true)
            return true
        }

        override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
            // The page moves into what the keyboard leaves free
            val typing = if (Build.VERSION.SDK_INT >= 30) insets.getInsets(WindowInsets.Type.ime()).bottom else 0
            val place = holder.layoutParams as LayoutParams
            if (place.bottomMargin != typing) {
                place.bottomMargin = typing
                holder.layoutParams = place
            }
            if (Build.VERSION.SDK_INT >= 28) {
                val c = insets.displayCutout
                val l = c?.safeInsetLeft ?: 0
                val t = c?.safeInsetTop ?: 0
                val r = c?.safeInsetRight ?: 0
                val b = c?.safeInsetBottom ?: 0
                if (l != holder.paddingLeft || t != holder.paddingTop || r != holder.paddingRight || b != holder.paddingBottom) {
                    holder.setPadding(l, t, r, b)
                    if (width > 0) post { if (isOpen) place() }
                }
            }
            return insets
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            // Not in the middle of a layout pass
            post { if (isOpen) place() }
        }

        override fun onConfigurationChanged(newConfig: Configuration?) {
            super.onConfigurationChanged(newConfig)
            hideBars()
        }

        /** How high the dock is, or was last. */
        private var dockHigh = 0

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            super.onLayout(changed, left, top, right, bottom)
            drop.fit()
            val now = sheet
            now?.page?.ground?.let(::resolvedEdge)?.let { wanted ->
                val isSheet = wanted == EdgeGradientView.Edge.BOTTOM || wanted == EdgeGradientView.Edge.TOP
                if (side.edge != wanted) side.edge = wanted
                if (side.sheet != isSheet) side.sheet = isSheet
            }
            val w = right - left
            val h = bottom - top
            when (side.edge) {
                EdgeGradientView.Edge.BOTTOM -> {
                    val sheetH = now?.view?.measuredHeight?.takeIf { it > 0 } ?: (h * 0.54f).toInt()
                    val pad = (24 * resources.displayMetrics.density).toInt()
                    val reach = ((sheetH + pad) / EdgeGradientView.SOLID).toInt().coerceAtMost(h)
                    side.layout(0, h - reach, w, h)
                }
                EdgeGradientView.Edge.TOP -> {
                    val sheetH = now?.view?.measuredHeight?.takeIf { it > 0 } ?: (h * 0.54f).toInt()
                    val pad = (24 * resources.displayMetrics.density).toInt()
                    val reach = ((sheetH + pad) / EdgeGradientView.SOLID).toInt().coerceAtMost(h)
                    side.layout(0, 0, w, reach)
                }
                EdgeGradientView.Edge.LEFT -> {
                    val wide = (SIDE_WIDTH * resources.displayMetrics.density).toInt() + maxOf(holder.paddingLeft, holder.paddingRight)
                    side.layout(0, 0, wide.coerceAtMost(w), h)
                }
                EdgeGradientView.Edge.RIGHT -> {
                    val wide = (SIDE_WIDTH * resources.displayMetrics.density).toInt() + maxOf(holder.paddingLeft, holder.paddingRight)
                    side.layout((w - wide).coerceAtLeast(0), 0, w, h)
                }
            }
            // The gradient covers the lower part only, as far up as the dock reaches, also while that goes under a window
            if (now?.page?.ground == TintGround.DOCK) now.view?.height?.takeIf { it > 0 }?.let { dockHigh = it }
            if (dockHigh > 0) {
                val reach = (dockHigh + 150 * resources.displayMetrics.density).toInt().coerceAtMost(bottom - top)
                dock.layout(0, bottom - top - reach, right - left, bottom - top)
            }
            // A dock that comes back before it is gone was made anew, and is not to miss a frame
            val view = now?.view
            if (view != null && now.middle == null && now.grow == null && now.box == null && now.motion.all > 0f && measure(now, view)) draw(now)
        }
    }

    companion object {
        /** About how long a page takes to come, and one that another follows to fade. */
        const val ENTER_MS = 340L
        internal const val LEAVE_MS = 130L
        /** Letters with less than this of them there are not drawn. */
        private const val FAINT = 0.05f
        /** How far from its place a page at an edge of the screen comes in. */
        internal const val SIDE_DP = 48
        private const val SIDE_WIDTH = 600
        /** How far the drop reaches beyond the tiles, and the radius of its corners around theirs. */
        private const val OUT = 12
        private const val CORNER = 36
        /** How far a pane may swing over to a side. */
        private const val SWING = 10
        /** How far down closes the dock. Short: its tiles are close to the bottom edge. */
        private const val PULL_DP = 32
    }
}
