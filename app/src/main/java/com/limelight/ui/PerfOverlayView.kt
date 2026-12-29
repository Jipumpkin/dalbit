// No reference: drawn after ui-prototype/build/src/PerfMon.html
package com.limelight.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.InsetDrawable
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.limelight.R
import com.limelight.binding.video.PerfSample
import com.limelight.ui.tint.Tint
import com.limelight.ui.tint.TintDrawable
import com.limelight.utils.NetworkProfileDetector
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The stream's numbers in a pill at the edge of the picture. A tap opens charts of the last half minute
 * under it. In detailed mode the numbers the pill has no room for stay on the screen as well, and let
 * touches through to the game.
 */
class PerfOverlayView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    private val history = ArrayDeque<PerfSample>()
    private var details = false
    private var atBottom = false
    private var targetFps = 60f
    private var targetMbps = 20f
    private var network = 0
    private var openMenu: Runnable? = null
    private var onTouchDown: Runnable? = null
    private var expanded = false

    private var pillText: TextView? = null
    private var charts = emptyList<Chart>()
    private var values = emptyMap<Int, TextView>()

    init {
        orientation = VERTICAL
    }

    /**
     * [openMenu], when set, is what a tap on the pill does in place of the charts. [onTouchDown] hears of
     * every touch that begins on the pill.
     */
    fun setUp(details: Boolean, atBottom: Boolean, targetFps: Float, targetMbps: Float, network: Int,
              openMenu: Runnable?, onTouchDown: Runnable) {
        this.details = details
        this.atBottom = atBottom
        this.targetFps = targetFps
        this.targetMbps = targetMbps
        this.network = network
        this.openMenu = openMenu
        this.onTouchDown = onTouchDown
        rebuild()
    }

    fun show(sample: PerfSample) {
        history.addLast(sample)
        while (history.size > SAMPLES) history.removeFirst()
        if (pillText == null) rebuild() else refresh()
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        rebuild()
    }

    /** With much larger text a name and its value are too long for one line. */
    private val below get() = resources.configuration.fontScale > 1.4f
    private val density get() = resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).roundToInt()

    private fun text(sizeSp: Float, color: Int = Tint.TEXT, bold: Boolean = false) = TextView(context).apply {
        textSize = sizeSp
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        // Digits of one width: the pill doesn't twitch as they change
        fontFeatureSettings = "tnum"
    }

    private fun column(gapDp: Int) = LinearLayout(context).apply { orientation = VERTICAL; spaced(gapDp) }
    private fun line(gapDp: Int) = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; spaced(gapDp) }

    private fun LinearLayout.spaced(gapDp: Int) {
        showDividers = SHOW_DIVIDER_MIDDLE
        dividerDrawable = android.graphics.drawable.GradientDrawable().apply { setColor(0); setSize(dp(gapDp), dp(gapDp)) }
    }

    private fun rebuild() {
        removeAllViews()
        pillText = null
        charts = emptyList()
        values = emptyMap()
        if (history.isEmpty()) return
        gravity = if (atBottom) Gravity.CENTER_HORIZONTAL else Gravity.START
        // 12dp between what is seen
        spaced(8)
        val pill = pill()
        val panel = if (expanded || details) panel() else null
        if (atBottom && panel != null) addView(panel)
        addView(pill, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        if (!atBottom && panel != null) addView(panel)
        refresh()
    }

    private fun toggle() {
        expanded = !expanded
        rebuild()
        if (!expanded && !details) return
        val panel = getChildAt(if (atBottom) 0 else 1)
        panel.alpha = 0f
        panel.translationY = (if (atBottom) 8 else -8) * density
        panel.animate().alpha(1f).translationY(0f).setDuration(180).start()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun pill(): View = line(12).apply {
        // Seen 40dp high; 48dp take the tap
        background = InsetDrawable(TintDrawable.create(context, 20f, 0xA8161616.toInt()), 0, dp(4), 0, dp(4))
        minimumHeight = dp(48)
        setPadding(dp(16), dp(10), dp(16), dp(10))
        val numbers = text(13f)
        pillText = numbers
        addView(numbers, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val badge = when (network) {
            NetworkProfileDetector.PROFILE_LOCAL -> Triple(R.string.network_profile_local, OK_TEXT, 0x3830D158)
            NetworkProfileDetector.PROFILE_REMOTE -> Triple(R.string.network_profile_remote, 0xFF9FD0FF.toInt(), 0x470A84FF)
            NetworkProfileDetector.PROFILE_METERED -> Triple(R.string.network_profile_metered, Tint.WARN_TEXT, 0x38FF9F0A)
            else -> null
        }
        if (badge != null) addView(text(12f, badge.second).apply {
            setText(badge.first)
            maxLines = 1
            background = TintDrawable.card(context, -1f, badge.third)
            setPadding(dp(9), dp(2), dp(9), dp(2))
        })
        setOnClickListener { openMenu?.run() ?: toggle() }
        // The keys and the gamepad belong to the game
        isFocusable = false
        setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) onTouchDown?.run()
            false
        }
    }

    private fun panel(): View {
        val screenW = com.limelight.ui.UiScale.widthDp(context)
        // Low screens, or much larger text: the charts go side by side
        val low = com.limelight.ui.UiScale.heightDp(context) < 600 * resources.configuration.fontScale.coerceIn(1f, 1.5f)
        val width = minOf(if (low && expanded) 640 else 420, screenW - 2 * MARGIN)
        val content = column(12)
        content.background = TintDrawable.create(context, if (low) 28f else 36f, 0xC7161616.toInt())
        val pad = dp(if (low) 14 else 18)
        content.setPadding(pad, pad, pad, pad)
        content.layoutParams = LayoutParams(dp(width), ViewGroup.LayoutParams.WRAP_CONTENT)
        if (expanded) {
            content.addView(line(8).apply {
                addView(text(16f, bold = true).apply { setText(R.string.perf_details) },
                    LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(text(12f, Tint.TEXT3).apply { setText(R.string.perf_tap_to_fold) })
            })
            charts = listOf(
                Chart(R.string.perf_chart_fps, Tint.OK),
                Chart(R.string.perf_chart_network, Tint.ACCENT),
                Chart(R.string.perf_overlay_lite_bandwidth, 0xFFFFD60A.toInt()),
            )
            val group = if (low) line(8) else content
            for (c in charts) group.addView(c.view, if (low) LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                else LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            if (low) content.addView(group)
            content.setOnClickListener { toggle() }
            content.isFocusable = false
        }
        val rows = column(4)
        values = listOf(R.string.perf_decoder, R.string.perf_size, R.string.perf_frames, R.string.perf_variance,
            R.string.perf_host, R.string.perf_ai).associateWith { name ->
            val value = text(12f).apply {
                gravity = if (below) Gravity.START else Gravity.END
                maxLines = if (below) 2 else 1
                ellipsize = TextUtils.TruncateAt.END
            }
            rows.addView((if (below) column(0) else line(12)).apply {
                addView(text(12f, Tint.TEXT2).apply { setText(name); maxLines = 1 })
                addView(value, if (below) LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    else LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            })
            value
        }
        content.addView(rows)
        return content
    }

    private fun refresh() {
        val now = history.last()
        pillText?.text = SpannableStringBuilder().apply {
            item(null, whole(now.fps), "FPS", OK_TEXT)
            item(R.string.perf_network, known(now.networkMs.toFloat()) { it.toInt().toString() }, "ms")
            item(R.string.perf_decode, known(now.decodeMs) { one(it) }, "ms")
            item(null, known(now.mbps) { rate(it) }, "Mbps")
            item(R.string.perf_loss, one(now.lossPercent).removeSuffix(".0") + "%", null)
        }
        // Its width comes from the line it is in, so it would keep the first text's
        pillText?.requestLayout()
        if (charts.isNotEmpty()) {
            charts[0].set(history.map { it.fps }, targetFps, whole(now.fps))
            charts[1].set(history.map { it.networkMs.toFloat() }, 20f, known(now.networkMs.toFloat()) { it.toInt().toString() } + " ms")
            charts[2].set(history.map { it.mbps }, targetMbps, known(now.mbps) { rate(it) } + " Mbps")
        }
        for ((name, view) in values) {
            val value = when (name) {
                R.string.perf_decoder -> now.decoder
                R.string.perf_size -> now.size
                R.string.perf_frames -> "${one(now.receivedFps)} / ${one(now.renderedFps)} FPS"
                R.string.perf_variance -> known(now.networkVarianceMs.toFloat()) { it.toInt().toString() } + " ms"
                R.string.perf_host -> now.hostMs?.let { it.joinToString(" / ") { v -> one(v) } + " ms" }
                else -> now.extra
            }
            view.text = value
            (view.parent as View).visibility = if (value == null) GONE else VISIBLE
        }
    }

    /** One number of the pill; the pill breaks its line between them only. */
    private fun SpannableStringBuilder.item(name: Int?, value: String, unit: String?, color: Int? = null) {
        if (isNotEmpty()) append('\u2003')
        if (name != null) append(context.getString(name).replace(' ', '\u00A0')).append('\u00A0')
        val from = length
        append(value)
        setSpan(StyleSpan(Typeface.BOLD), from, length, 0)
        if (color != null) setSpan(ForegroundColorSpan(color), from, length, 0)
        if (unit != null) append('\u00A0').append(unit)
    }

    private fun known(v: Float, format: (Float) -> String) = if (v < 0f || v.isNaN()) "-" else format(v)
    private fun whole(v: Float) = known(v) { it.roundToInt().toString() }
    private fun one(v: Float) = known(v) { String.format(Locale.getDefault(), "%.1f", it) }
    private fun rate(v: Float) = if (v < 10f) one(v) else whole(v)

    /** A card with a name, the number now and a bar for each second so far. */
    private inner class Chart(name: Int, color: Int) {
        private val now = text(14f, bold = true)
        private val bars = Bars(context, color)
        val view: View = column(8).apply {
            background = TintDrawable.card(context, 20f)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            addView((if (below) column(0) else line(6)).apply {
                addView(text(13f, Tint.TEXT2).apply { setText(name); maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
                    if (below) LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    else LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(now)
            })
            addView(bars, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)))
        }

        /** The bars reach the top at [usual], or at the most there was. */
        fun set(values: List<Float>, usual: Float, label: String) {
            now.text = label
            bars.set(values, maxOf(usual, values.max()))
        }
    }

    private class Bars(context: Context, color: Int) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        private val path = Path()
        private var values = emptyList<Float>()
        private var top = 1f

        fun set(values: List<Float>, top: Float) {
            this.values = values
            this.top = top
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            val gap = if (width > 240 * d) 3 * d else 2 * d
            val w = (width - (SAMPLES - 1) * gap) / SAMPLES
            val r = minOf(2 * d, w / 2)
            values.forEachIndexed { i, v ->
                if (v < 0f || v.isNaN()) return@forEachIndexed
                val slot = SAMPLES - values.size + i
                val h = height * (v / top).coerceIn(0.08f, 1f)
                val x = slot * (w + gap)
                path.reset()
                path.addRoundRect(x, height - h, x + w, height.toFloat(), floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f), Path.Direction.CW)
                paint.alpha = (255 * (0.45f + 0.55f * slot / (SAMPLES - 1))).roundToInt()
                canvas.drawPath(path, paint)
            }
        }
    }

    private companion object {
        const val SAMPLES = 30
        const val MARGIN = 16
        const val OK_TEXT = 0xFF6BE08A.toInt()
    }
}
