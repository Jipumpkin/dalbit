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
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import com.limelight.R
import com.limelight.ui.UiDismissKeyHandler
import kotlin.math.abs

/** What lies between the stream and a page. */
enum class TintGround { SCRIM, DARK, DOCK, RIGHT, LEFT }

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
 * stream's window to have the focus back runs without delay.
 */
class TintWindow(base: Context) : Dialog(base, R.style.TintWindow) {
    private val scrim = View(context).apply { setBackgroundColor(0x47000000) }
    private val dark = View(context).apply { setBackgroundColor(0x8C000000.toInt()) }
    private val dock = EdgeGradientView(context).apply { edge = EdgeGradientView.Edge.BOTTOM }
    private val side = EdgeGradientView(context)
    private val holder = FrameLayout(context)
    private val root = Root(context)

    private var page: TintPage? = null
    private var shown: View? = null
    private var closing = false
    /** Which of a page's views had the focus, counted in order, by the page's name. */
    private val lastFocus = HashMap<String, Int>()

    /** On show and taking input. */
    val isOpen: Boolean get() = isShowing && !closing

    init {
        val fill = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        for (v in listOf(scrim, dark, dock, side)) {
            v.alpha = 0f
            v.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            root.addView(v, fill)
        }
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
    }

    /** Shows [next], opening the window if it is not up. */
    fun present(next: TintPage) {
        rememberFocus()
        page = next
        val wasOpen = isOpen
        if (!wasOpen) open()
        if (!isShowing) return
        val from = shown
        shown = null
        if (from != null) leave(from)
        if (root.width > 0) place(true) else root.pendingEnter = true
        fun ground(v: View, on: Boolean) = v.animate().alpha(if (on) 1f else 0f).setDuration(if (on) ENTER_MS else LEAVE_MS).start()
        ground(scrim, next.ground == TintGround.SCRIM)
        ground(dark, next.ground == TintGround.DARK)
        ground(dock, next.ground == TintGround.DOCK)
        val edge = when (next.ground) {
            TintGround.RIGHT -> EdgeGradientView.Edge.RIGHT
            TintGround.LEFT -> EdgeGradientView.Edge.LEFT
            else -> null
        }
        if (edge != null && edge != side.edge) {
            side.animate().cancel()
            side.alpha = 0f
            side.edge = edge
            side.requestLayout()
        }
        ground(side, edge != null)
    }

    private fun open() {
        val owner = (context as? android.content.ContextWrapper)?.baseContext as? Activity
        if (owner != null && (owner.isFinishing || owner.isDestroyed)) return
        if (closing) {
            // Asked for again while it was fading: that window has let its input go, so start afresh
            root.animate().cancel()
            super.dismiss()
            closing = false
        }
        root.alpha = 1f
        // Not focusable until the bars are hidden, so they don't come up with the window
        window?.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        window?.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        show()
        hideBars()
        window?.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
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

    /** Puts the current page's view in, made for the window's size now. */
    private fun place(animate: Boolean) {
        val p = page ?: return
        // The same page for another size: keep the place on it
        if (!animate) rememberFocus()
        val d = context.resources.displayMetrics.density
        val ui = TintUi(context, this, (holder.width - holder.paddingLeft - holder.paddingRight) / d,
            (holder.height - holder.paddingTop - holder.paddingBottom) / d)
        val view = p.build(ui)
        holder.removeAllViews()
        holder.addView(view)
        shown = view
        if (animate) {
            view.alpha = 0f
            if (p.ground.away != 0) {
                view.translationX = p.ground.away * 48 * d
            } else {
                view.translationY = (if (p.ground == TintGround.DOCK) 48 else 24) * d
            }
            if (p.ground == TintGround.SCRIM || p.ground == TintGround.DARK) {
                view.scaleX = 0.97f
                view.scaleY = 0.97f
            }
            view.animate().alpha(1f).translationX(0f).translationY(0f).scaleX(1f).scaleY(1f)
                .setDuration(ENTER_MS).setInterpolator(UP).start()
        }
        val first = p.name?.let { lastFocus[it] }?.let { focusables(view).getOrNull(it) } ?: ui.firstFocus
        if (first != null) {
            if (Build.VERSION.SDK_INT >= 26) first.isFocusedByDefault = true
            // With a keyboard or gamepad in use, start where a choice is made, not on the back button
            view.post { if (!view.isInTouchMode && shown === view) first.requestFocus() }
        }
    }

    private fun focusables(view: View): List<View> = view.getFocusables(View.FOCUS_FORWARD)

    private fun rememberFocus() {
        val name = page?.name ?: return
        val view = shown ?: return
        val at = focusables(view).indexOf(view.findFocus() ?: return)
        if (at >= 0) lastFocus[name] = at
    }

    /** The page before fades out over the new one's entrance, taking no more input. */
    private fun leave(view: View) {
        view.animate().cancel()
        root.overlay.add(view)
        view.animate().alpha(0f).setDuration(LEAVE_MS).withEndAction { root.overlay.remove(view) }.start()
    }

    /** Lets the input go, runs [then], and fades away. */
    fun close(then: Runnable? = null) = shut(then, 16 * context.resources.displayMetrics.density)

    /** The page moves on to [slideTo] as it fades. */
    private fun shut(then: Runnable?, slideTo: Float) {
        if (!isOpen) {
            then?.run()
            return
        }
        closing = true
        window?.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        shown?.animate()?.cancel()
        val away = page?.ground?.away ?: 0
        shown?.animate()?.apply {
            if (away != 0) translationX(away * 48 * context.resources.displayMetrics.density) else translationY(slideTo)
        }?.setInterpolator(null)?.setDuration(CLOSE_MS)?.start()
        root.animate().alpha(0f).setDuration(CLOSE_MS).withEndAction { finishClosing() }.start()
        then?.run()
    }

    private fun finishClosing() {
        if (!closing) return
        super.dismiss()
        afterDismiss()
    }

    /** At once, without fading; for when the screen under it goes away. */
    override fun dismiss() {
        root.animate().cancel()
        super.dismiss()
        afterDismiss()
    }

    private fun afterDismiss() {
        closing = false
        page = null
        shown = null
        lastFocus.clear()
        holder.removeAllViews()
        for (v in listOf(scrim, dark, dock, side)) { v.animate().cancel(); v.alpha = 0f }
    }

    /** Closes without a choice: a tap outside, or Back on a page that has nothing before it. */
    fun cancelPage() {
        val p = page ?: return
        if (!p.cancelable) return
        close(p.onCancel)
    }

    private fun goBack() {
        if (!isOpen) return
        val p = page ?: return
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
        var pendingEnter = false

        init {
            // Outside the page
            setOnClickListener { cancelPage() }
            isFocusable = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
        }

        // --- Pulling the dock back down ---

        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var dragging = false
        private var tracker: VelocityTracker? = null

        /** True once the finger clearly pulls down. */
        private fun pulls(ev: MotionEvent): Boolean {
            if (page?.ground != TintGround.DOCK || page?.cancelable != true || !isOpen) return false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x
                    downY = ev.y
                    dragging = false
                    tracker?.recycle()
                    tracker = VelocityTracker.obtain()
                }
                MotionEvent.ACTION_MOVE -> if (!dragging && ev.y - downY > slop && ev.y - downY > abs(ev.x - downX)) {
                    dragging = true
                    // From here, or the dock would jump by the slop
                    downY = ev.y
                }
            }
            tracker?.addMovement(ev)
            return dragging
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = pulls(ev)

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(ev: MotionEvent): Boolean {
            val was = dragging
            if (!pulls(ev)) return super.onTouchEvent(ev)
            if (!was) {
                // Not a tap outside any more
                val cancel = MotionEvent.obtain(ev)
                cancel.action = MotionEvent.ACTION_CANCEL
                super.onTouchEvent(cancel)
                cancel.recycle()
            }
            val view = shown ?: return true
            val height = view.height.coerceAtLeast(1).toFloat()
            val pulled = (ev.y - downY).coerceIn(0f, height)
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    view.animate().cancel()
                    dock.animate().cancel()
                    view.alpha = 1f
                    view.translationY = pulled
                    dock.alpha = 1f - pulled / height
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    val speed = tracker?.let { it.computeCurrentVelocity(1000); it.yVelocity } ?: 0f
                    val fast = 600 * resources.displayMetrics.density
                    if (ev.actionMasked == MotionEvent.ACTION_UP && (speed > fast || (pulled > height * 0.3f && speed > -fast))) {
                        shut(null, height)
                    } else {
                        view.animate().translationY(0f).setDuration(ENTER_MS).setInterpolator(UP).start()
                        dock.animate().alpha(1f).setDuration(LEAVE_MS).start()
                    }
                }
            }
            return true
        }

        override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
            if (Build.VERSION.SDK_INT >= 28) {
                val c = insets.displayCutout
                val l = c?.safeInsetLeft ?: 0
                val t = c?.safeInsetTop ?: 0
                val r = c?.safeInsetRight ?: 0
                val b = c?.safeInsetBottom ?: 0
                if (l != holder.paddingLeft || t != holder.paddingTop || r != holder.paddingRight || b != holder.paddingBottom) {
                    holder.setPadding(l, t, r, b)
                    if (width > 0) post { if (isOpen) place(false) }
                }
            }
            return insets
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            val enter = pendingEnter
            pendingEnter = false
            // Not in the middle of a layout pass
            post { if (isOpen && page != null) place(enter) }
        }

        override fun onConfigurationChanged(newConfig: Configuration?) {
            super.onConfigurationChanged(newConfig)
            hideBars()
        }

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            super.onLayout(changed, left, top, right, bottom)
            val wide = (SIDE_WIDTH * resources.displayMetrics.density).toInt() + maxOf(holder.paddingLeft, holder.paddingRight)
            if (side.edge == EdgeGradientView.Edge.LEFT) side.layout(0, 0, wide.coerceAtMost(right - left), bottom - top)
            else side.layout((right - left - wide).coerceAtLeast(0), 0, right - left, bottom - top)
            // The gradient covers the lower part only, as far up as the dock reaches
            val dockH = shown?.height ?: 0
            if (page?.ground == TintGround.DOCK && dockH > 0) {
                val reach = (dockH + 150 * resources.displayMetrics.density).toInt().coerceAtMost(bottom - top)
                dock.layout(0, bottom - top - reach, right - left, bottom - top)
            }
        }
    }

    companion object {
        const val ENTER_MS = 340L
        private const val SIDE_WIDTH = 600
        /** Which way a page at a side of the screen leaves; 0 for the others. */
        private val TintGround.away get() = when (this) { TintGround.RIGHT -> 1; TintGround.LEFT -> -1; else -> 0 }
        private const val LEAVE_MS = 130L
        private const val CLOSE_MS = 160L
        private val UP = PathInterpolator(0.3f, 1.3f, 0.5f, 1f)
    }
}
