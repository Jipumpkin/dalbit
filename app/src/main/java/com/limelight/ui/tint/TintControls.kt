package com.limelight.ui.tint

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.limelight.ui.glass.SquirclePath
import kotlin.math.roundToInt

/** `.toggle` in the kit: only draws; the row it sits in is what gets pressed. */
class TintToggle(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33000000 }
    private val track = SquirclePath()
    private var place = 0f
    private var moving: ValueAnimator? = null

    var isOn = false
        private set

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun set(on: Boolean, animate: Boolean) {
        isOn = on
        moving?.cancel()
        val to = if (on) 1f else 0f
        if (!animate) {
            place = to
            invalidate()
            return
        }
        moving = ValueAnimator.ofFloat(place, to).apply {
            duration = 220
            interpolator = PathInterpolator(0.3f, 1.2f, 0.5f, 1f)
            addUpdateListener { place = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension((51 * d).roundToInt(), (31 * d).roundToInt())

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        paint.color = ColorUtils.blendARGB(TRACK, Tint.OK, place.coerceIn(0f, 1f))
        canvas.drawPath(track.of(0f, 0f, width.toFloat(), h, -1f), paint)
        val r = h / 2 - 2 * d
        val x = 2 * d + r + (width - 2 * (2 * d + r)) * place.coerceIn(0f, 1f)
        canvas.drawCircle(x, h / 2 + 1f * d, r, shade)
        paint.color = -1
        canvas.drawCircle(x, h / 2, r, paint)
    }

    private companion object {
        const val TRACK = 0x5C787880
    }
}

/** `.radio` in the kit; only draws. */
class TintRadio(context: Context, private val on: Boolean) : View(context) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension((24 * d).roundToInt(), (24 * d).roundToInt())

    override fun onDraw(canvas: Canvas) {
        paint.color = if (on) Tint.ACCENT else 0x66FFFFFF
        paint.strokeWidth = (if (on) 7f else 2f) * d
        canvas.drawCircle(width / 2f, height / 2f, width / 2f - paint.strokeWidth / 2f, paint)
    }
}

/**
 * `.cap-bar` in the kit: a few choices side by side; a light capsule slides to the one in use.
 * With [fill] they share the width they are given. An index of -1: none of them is. [glass]: it lies on that, which can be
 * lighter than the tint. Its ground is a darker one there, so that the words can be read.
 */
class TintSegments(context: Context, labels: List<CharSequence>, selected: Int, fill: Boolean, glass: Boolean = false, private val onPick: (Int) -> Unit) :
    FrameLayout(context) {

    private val d = resources.displayMetrics.density
    private val row = LinearLayout(context)
    private val items: List<TextView>
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
    private val capsule = SquirclePath()
    private var index = selected
    private var left = -1f
    private var right = -1f
    private var sliding: ValueAnimator? = null

    val selectedView: View? get() = items.getOrNull(index)

    init {
        setWillNotDraw(false)
        background = TintDrawable.card(context, -1f, if (glass) Tint.DARK else Tint.FILL)
        row.orientation = LinearLayout.HORIZONTAL
        val gap = (4 * d).roundToInt()
        row.setPadding(gap, 0, gap, 0)
        addView(row, LayoutParams(if (fill) LayoutParams.MATCH_PARENT else LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        items = labels.mapIndexed { i, label ->
            TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                setTextSizeUpTo(14f, 1.4f)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(-1)
                // For the ring and the mouse. A press shows nothing: the capsule comes here next, and there would be two of them
                background = android.graphics.drawable.InsetDrawable(TintPressDrawable(0, Tint.PRESS, -1f, d), 0, gap, 0, gap)
                // After the background, which brings a padding of its own
                val pad = ((if (fill) 6 else 16) * d).roundToInt()
                setPadding(pad, 0, pad, 0)
                isClickable = true
                isFocusable = true
                if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
                setOnClickListener { pick(i) }
                row.addView(this, if (fill) LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
                    else LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
            }
        }
        mark()
    }

    private fun mark() = items.forEachIndexed { i, item ->
        item.isSelected = i == index
        item.setTextColor(if (i == index) -1 else Tint.TEXT2)
        // Drawn bold, not a bold face, so the widths stay as they are when the choice moves
        item.paint.isFakeBoldText = i == index
        item.invalidate()
    }

    /** Moves the capsule to what is in use now, without telling anyone. */
    fun show(i: Int) {
        if (i != index) go(i)
    }

    private fun pick(i: Int) {
        if (i == index) return
        go(i)
        onPick(i)
    }

    private fun go(i: Int) {
        val none = index < 0 || i < 0
        index = i
        mark()
        sliding?.cancel()
        val l1 = edge(i, false)
        val r1 = edge(i, true)
        val l0 = if (none) l1 else left
        val r0 = if (none) r1 else right
        sliding = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 260
            interpolator = PathInterpolator(0.3f, 1.1f, 0.4f, 1f)
            addUpdateListener {
                val t = it.animatedValue as Float
                left = l0 + (l1 - l0) * t
                right = r0 + (r1 - r0) * t
                invalidate()
            }
            start()
        }
    }

    private fun edge(i: Int, end: Boolean): Float =
        items.getOrNull(i)?.let { (row.left + if (end) it.right else it.left).toFloat() } ?: 0f

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        if (sliding?.isRunning != true) {
            left = edge(index, false)
            right = edge(index, true)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val gap = 4 * d
        canvas.drawPath(capsule.of(left, gap, right, height - gap, -1f), paint)
    }
}

/** [onRest] gets the value once a drag ends, and after each step made with the keys. `.slider` in the kit, on the platform's [SeekBar], which brings the keys and the accessibility. */
fun tintSlider(context: Context, max: Int, progress: Int, onRest: ((Int) -> Unit)? = null, onMove: (Int) -> Unit): SeekBar {
    val d = context.resources.displayMetrics.density
    return SeekBar(context).apply {
        this.max = max
        progressDrawable = SliderTrack(d)
        thumb = SliderKnob(d)
        thumbOffset = 0
        splitTrack = false
        val side = (6 * d).roundToInt()
        setPadding(side, 0, side, 0)
        background = TintPressDrawable(0, 0, 14 * d, d)
        // The bar has a least height of its own, which it measures itself by
        if (android.os.Build.VERSION.SDK_INT >= 29) minHeight = (48 * d).roundToInt()
        if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
        this.progress = progress
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            private var dragging = false
            override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                if (!fromUser) return
                onMove(value)
                if (!dragging) onRest?.invoke(value)
            }
            override fun onStartTrackingTouch(bar: SeekBar) { dragging = true }
            override fun onStopTrackingTouch(bar: SeekBar) {
                dragging = false
                onRest?.invoke(bar.progress)
            }
        })
    }
}

private class SliderTrack(private val d: Float) : Drawable() {
    private val ground = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x2EFFFFFF }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Tint.ACCENT }
    private val whole = SquirclePath()
    private val part = SquirclePath()

    override fun onLevelChange(level: Int): Boolean { invalidateSelf(); return true }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val y = b.exactCenterY()
        val h = 3 * d
        canvas.drawPath(whole.of(b.left.toFloat(), y - h, b.right.toFloat(), y + h, -1f), ground)
        // To the middle of the knob, which stays inside the track's ends
        val knob = 28 * d
        val x = b.left + knob / 2 + (b.width() - knob) * level / 10000f
        if (level > 0) canvas.drawPath(part.of(b.left.toFloat(), y - h, x, y + h, -1f), fill)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

private class SliderKnob(private val d: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1 }
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x40000000 }

    override fun getIntrinsicWidth() = (28 * d).roundToInt()
    override fun getIntrinsicHeight() = (30 * d).roundToInt()

    override fun draw(canvas: Canvas) {
        val x = bounds.exactCenterX()
        val y = bounds.exactCenterY()
        canvas.drawCircle(x, y + 1.5f * d, 13.5f * d, shade)
        canvas.drawCircle(x, y, 13.5f * d, paint)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
