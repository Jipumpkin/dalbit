package com.limelight.binding.input.advance_setting.element

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.text.InputFilter
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import androidx.core.widget.doAfterTextChanged
import com.limelight.R
import com.limelight.ui.tint.Tint
import com.limelight.ui.tint.TintAction
import com.limelight.ui.tint.TintGround
import com.limelight.ui.tint.TintPage
import com.limelight.ui.tint.TintUi
import com.limelight.ui.tint.TintWindow
import kotlin.math.roundToInt

/** One color, off a board, by its parts or by its code, in a window over the layout editor. */
internal class ColorPicker(private val context: Context) {
    private var window: TintWindow? = null

    fun dismiss() {
        window?.dismiss()
    }

    /** Hue, saturation and value are kept beside the color, for grey has no hue and black has neither. */
    private class Now(color: Int) {
        val hsv = FloatArray(3)
        var alpha = 0
        var rgb = 0
            private set
        val color: Int get() = (alpha shl 24) or (rgb and 0xFFFFFF)

        init { set(color) }

        fun set(color: Int) {
            alpha = Color.alpha(color)
            part(color)
        }

        /** Without its alpha. */
        fun part(color: Int) {
            rgb = color
            val hue = hsv[0]
            val saturation = hsv[1]
            Color.colorToHSV(color, hsv)
            if (hsv[2] == 0f) hsv[1] = saturation
            if (hsv[1] == 0f || hsv[2] == 0f) hsv[0] = hue
        }

        fun byHsv() { rgb = Color.HSVToColor(hsv) }
    }

    fun pick(title: CharSequence, before: Int, onPick: (Int) -> Unit) {
        val now = Now(before)
        val window = window ?: TintWindow(context).also { window = it }
        window.present(TintPage(TintGround.DEEP) { ui ->
            val code = ui.field()
            fun changed(typed: Boolean = false) {
                if (!typed) code.clearFocus()
                ui.sync()
            }
            val board = Board(context, now) { changed() }
            val hues = Hues(context, now) { changed() }
            ui.keep { board.invalidate(); hues.invalidate() }

            val wide = { LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT) }
            val share = { LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
            val twoColumns = ui.widthDp >= 640f
            val low = ui.heightDp < 480f
            val high = ui.dp(if (low) 196 else 240)
            val picture = ui.line(12).apply {
                addView(board, LinearLayout.LayoutParams(0, high, 1f))
                addView(hues, LinearLayout.LayoutParams(ui.dp(44), high))
            }

            val parts = ui.column(if (low) 2 else 6).apply {
                addView(ui.line(12).apply {
                    addView(Swatch(context, before, now).also { ui.keep(it::invalidate) }, LinearLayout.LayoutParams(ui.dp(96), ui.dp(48)))
                    addView(code, share())
                }, wide())
                fun part(label: Int, shift: Int) = addView(ui.slider(context.getString(label), { 0 }, { 255 }, { now.color ushr shift and 0xFF },
                    { it.toString() }, inline = true) {
                    now.part((now.rgb and (0xFF shl shift).inv()) or (it shl shift))
                    changed()
                }, wide())
                part(R.string.deck_color_red, 16)
                part(R.string.deck_color_green, 8)
                part(R.string.deck_color_blue, 0)
                addView(ui.slider(context.getString(R.string.crown_popover_opacity), { 0 }, { 100 }, { (now.alpha / 2.55f).roundToInt() },
                    { "$it%" }, inline = true) {
                    now.alpha = (it * 2.55f).roundToInt()
                    changed()
                }, wide())
            }
            codeField(code, ui, now) { changed(typed = true) }

            val body = if (twoColumns) ui.line(24).apply {
                addView(picture, share())
                addView(parts, share())
            } else ui.column(14).apply {
                addView(picture, wide())
                addView(parts, wide())
            }
            val content = ui.column(if (ui.compact) 10 else 14).apply {
                val header = ui.header(title, null, null)
                addView(header)
                addView(ui.scroll(body), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(ui.line(10).apply {
                    addView(ui.button(TintAction(context.getString(R.string.cancel)) { window.close() }), share())
                    val ok = ui.button(TintAction(context.getString(android.R.string.ok), TintAction.Style.ACCENT) {
                        // A half typed code first goes back to the color it would have been
                        if (code.currentTextColor == Tint.DANGER_TEXT) code.clearFocus()
                        else window.close { if (now.color != before) onPick(now.color) }
                    })
                    addView(ok, share())
                    ui.firstFocus = ok
                }, wide())
                // Above a phone's keyboard there is only room for the code
                if (low && Build.VERSION.SDK_INT >= 30) setOnApplyWindowInsetsListener { _, insets ->
                    val seen = if (insets.isVisible(WindowInsets.Type.ime())) View.GONE else View.VISIBLE
                    header.visibility = seen
                    picture.visibility = seen
                    for (i in 1 until parts.childCount) parts.getChildAt(i).visibility = seen
                    insets
                }
            }
            ui.sync()
            ui.panel(if (twoColumns) 760 else 420, content)
        })
    }

    /** `#AARRGGBB`; with six digits the color stays as see-through as it is. */
    private fun codeField(field: EditText, ui: TintUi, now: Now, onTyped: () -> Unit) {
        field.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        field.imeOptions = field.imeOptions or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_FORCE_ASCII
        field.filters = arrayOf(InputFilter.LengthFilter(9), InputFilter { text, from, to, _, _, _ ->
            text.subSequence(from, to).filter { it == '#' || it.isDigit() || it.uppercaseChar() in 'A'..'F' }.toString().uppercase()
        })
        field.contentDescription = context.getString(R.string.deck_color_code)
        var own = false
        ui.keep {
            if (!field.isFocused) {
                own = true
                field.setText(String.format("#%08X", now.color))
                field.setTextColor(Tint.TEXT)
                own = false
            }
        }
        field.doAfterTextChanged {
            if (own) return@doAfterTextChanged
            val digits = it.toString().removePrefix("#")
            val typed = digits.toLongOrNull(16)?.toInt()?.takeIf { digits.length == 6 || digits.length == 8 }
            field.setTextColor(if (typed == null) Tint.DANGER_TEXT else Tint.TEXT)
            if (typed == null) return@doAfterTextChanged
            if (digits.length == 8) now.set(typed) else now.part(typed)
            onTyped()
        }
        field.setOnFocusChangeListener { _, has -> if (!has) ui.sync() }
    }

    /** A picture with a round knob on it that goes where the finger goes. */
    private abstract class Pad(context: Context, val now: Now, private val onMoved: () -> Unit) : View(context) {
        protected val d = resources.displayMetrics.density
        protected val picture = Paint(Paint.ANTI_ALIAS_FLAG)
        private val knob = Paint(Paint.ANTI_ALIAS_FLAG)
        private val area = RectF()
        protected var over: Paint? = null

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO // the sliders do the same
        }

        abstract fun paint()
        abstract fun knobAt(): Pair<Float, Float>
        abstract val knobColor: Int
        abstract fun moveTo(x: Float, y: Float)

        override fun onDraw(canvas: Canvas) {
            paint()
            area.set(0f, 0f, width.toFloat(), height.toFloat())
            canvas.drawRoundRect(area, 16 * d, 16 * d, picture)
            over?.let { canvas.drawRoundRect(area, 16 * d, 16 * d, it) }
            val r = 12 * d
            val (x, y) = knobAt()
            val cx = (x * width).coerceIn(r, width - r)
            val cy = (y * height).coerceIn(r, height - r)
            knob.color = -1
            knob.setShadowLayer(3 * d, 0f, d, 0x66000000)
            canvas.drawCircle(cx, cy, r - d, knob)
            knob.clearShadowLayer()
            knob.color = knobColor
            canvas.drawCircle(cx, cy, r - 4 * d, knob)
        }

        @Suppress("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> parent.requestDisallowInterceptTouchEvent(true)
                MotionEvent.ACTION_MOVE -> {}
                else -> return true
            }
            moveTo((event.x / width).coerceIn(0f, 1f), (event.y / height).coerceIn(0f, 1f))
            now.byHsv()
            onMoved()
            return true
        }
    }

    /** Saturation from left to right, value from bottom to top. */
    private class Board(context: Context, now: Now, onMoved: () -> Unit) : Pad(context, now, onMoved) {
        private var hue = -1f

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            hue = -1f
            over = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0, Color.BLACK, Shader.TileMode.CLAMP) }
        }

        override fun paint() {
            if (hue == now.hsv[0]) return
            hue = now.hsv[0]
            picture.shader = LinearGradient(0f, 0f, width.toFloat(), 0f, Color.WHITE, Color.HSVToColor(floatArrayOf(hue, 1f, 1f)), Shader.TileMode.CLAMP)
        }

        override fun knobAt() = now.hsv[1] to 1f - now.hsv[2]
        override val knobColor: Int get() = now.rgb or (0xFF shl 24)
        override fun moveTo(x: Float, y: Float) {
            now.hsv[1] = x
            now.hsv[2] = 1f - y
        }
    }

    private class Hues(context: Context, now: Now, onMoved: () -> Unit) : Pad(context, now, onMoved) {
        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            picture.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f)) }, null, Shader.TileMode.CLAMP)
        }

        override fun paint() {}
        override fun knobAt() = 0.5f to now.hsv[0] / 360f
        override val knobColor: Int get() = Color.HSVToColor(floatArrayOf(now.hsv[0], 1f, 1f))
        override fun moveTo(x: Float, y: Float) { now.hsv[0] = (y * 360f).coerceAtMost(359.9f) }
    }

    /** What it was beside what it will be, on squares that show how much comes through. */
    /** Before and after: above as the colors are, below as see-through as they will be. */
    private class Swatch(context: Context, private val before: Int, private val now: Now) : View(context) {
        private val d = resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val outline = Path()
        private val arrow = Path()

        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            outline.rewind()
            outline.addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), 14 * d, 14 * d, Path.Direction.CW)
        }

        override fun onDraw(canvas: Canvas) {
            canvas.save()
            canvas.clipPath(outline)
            val side = 8 * d
            for (row in 0..(height / side).toInt()) for (column in 0..(width / side).toInt()) {
                paint.color = if ((row + column) % 2 == 0) 0xFF5A5A5A.toInt() else 0xFF8C8C8C.toInt()
                canvas.drawRect(column * side, row * side, (column + 1) * side, (row + 1) * side, paint)
            }
            half(canvas, before, 0f)
            half(canvas, now.color, width / 2f)
            canvas.restore()
            // From the one to the other
            val x = width / 2f
            val y = height / 2f
            paint.color = 0xD9000000.toInt()
            canvas.drawCircle(x, y, 9 * d, paint)
            paint.color = Color.WHITE
            arrow.rewind()
            arrow.moveTo(x - 2.5f * d, y - 4.5f * d)
            arrow.lineTo(x + 4 * d, y)
            arrow.lineTo(x - 2.5f * d, y + 4.5f * d)
            arrow.close()
            canvas.drawPath(arrow, paint)
        }

        private fun half(canvas: Canvas, color: Int, left: Float) {
            paint.color = color or (0xFF shl 24)
            canvas.drawRect(left, 0f, left + width / 2f, height / 2f, paint)
            paint.color = color
            canvas.drawRect(left, height / 2f, left + width / 2f, height.toFloat(), paint)
        }
    }
}
