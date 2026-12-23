/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
//串流信息
package com.limelight.binding.input.advance_setting.element

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Color
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent

import com.limelight.Game
import com.limelight.R

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.regex.Matcher
import java.util.regex.Pattern

class SimplifyPerformance(attributesMap: Map<String, Any>,
                          controller: ElementController,
                          context: Context) : Element(attributesMap, controller, context) {
    companion object {
        private const val SIMPLIFY_PERFORMANCE_TEXT_DEFAULT = "FPS: ##FPS##   RTT: ##Network RTT##   Decode: ##Decode Time##   Loss: ##Frame Loss##"
        private const val COLUMN_INT_SIMPLIFY_PERFORMANCE_TEXT_SIZE = Element.COLUMN_INT_ELEMENT_THICK
        private const val COLUMN_INT_SIMPLIFY_PERFORMANCE_TEXT_COLOR = Element.COLUMN_INT_ELEMENT_NORMAL_COLOR
        private const val COLUMN_INT_SIMPLIFY_PERFORMANCE_PRE_PARSE_TEXT = Element.COLUMN_STRING_ELEMENT_TEXT
        /** What there is to show ([MediaCodecDecoderRenderer][com.limelight.binding.video.MediaCodecDecoderRenderer]). */
        private const val TOKENS = "FPS, Bandwidth, Host Latency, Network RTT, Decode Time, Render Latency, Frame Loss, Resolution, Decoder, Rx FPS, Render FPS"
        private const val HEARTBEAT_INTERVAL_MS = 1000L // 1秒心跳间隔

        @JvmStatic
        fun getInitialInfo(context: Context): ContentValues {
            val values = getInitialInfo()
            values.put(COLUMN_INT_SIMPLIFY_PERFORMANCE_PRE_PARSE_TEXT, context.getString(R.string.crown_performance_default))
            return values
        }

        @JvmStatic
        fun getInitialInfo(): ContentValues {
            val contentValues = ContentValues()
            contentValues.put(COLUMN_INT_ELEMENT_TYPE, ELEMENT_TYPE_SIMPLIFY_PERFORMANCE)
            contentValues.put(COLUMN_INT_SIMPLIFY_PERFORMANCE_PRE_PARSE_TEXT, SIMPLIFY_PERFORMANCE_TEXT_DEFAULT)
            contentValues.put(COLUMN_INT_ELEMENT_WIDTH, 100)
            contentValues.put(COLUMN_INT_ELEMENT_HEIGHT, 20)
            contentValues.put(COLUMN_INT_ELEMENT_LAYER, 50)
            contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_X, 100)
            contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_Y, 100)
            contentValues.put(COLUMN_INT_ELEMENT_RADIUS, 19)
            contentValues.put(COLUMN_INT_SIMPLIFY_PERFORMANCE_TEXT_SIZE, 30)
            contentValues.put(COLUMN_INT_SIMPLIFY_PERFORMANCE_TEXT_COLOR, 0xB3FFFFFF.toInt())
            contentValues.put(COLUMN_INT_ELEMENT_BACKGROUND_COLOR, 0xB8111622.toInt())
            return contentValues
        }
    }

    private val simplifyPerformance: SimplifyPerformance
    private val pattern = Pattern.compile("##(.*?)##")

    private var afterParseText = ""
    private var latestPerformanceAttrs: Map<String, String> = emptyMap()

    private var preParseText: String
    private var radius: Int
    private var verticalPadding = 10 // 给一个默认的垂直内边距，使文本看起来更舒适
    private var horizontalPadding = 10 // 增加一个水平内边距
    private var textColor: Int
    private var textSize: Int
    private var backgroundColor: Int

    // 添加时钟相关字段
    private var showClock = false
    private val hourFormat = SimpleDateFormat("HH", Locale.getDefault())
    private val minuteFormat = SimpleDateFormat("mm", Locale.getDefault())
    private val secondFormat = SimpleDateFormat("ss", Locale.getDefault())


    private val paintBackground = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintText = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintEdit = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val rect = RectF()

    // --- 自驱动心跳机制 ---
    private val heartbeatHandler = Handler(Looper.getMainLooper())
    private val heartbeat = object : Runnable {
        override fun run() {
            renderPerformanceText()
            heartbeatHandler.postDelayed(this, HEARTBEAT_INTERVAL_MS)
        }
    }
    private val performanceInfoDisplayListener = object : Game.PerformanceInfoDisplay {
        override fun display(performanceAttrs: Map<String, String>) {
            latestPerformanceAttrs = performanceAttrs
            renderPerformanceText()
        }
    }

    init {
        simplifyPerformance = this
        val displayMetrics = controlDisplayMetrics()
        centralXMax = displayMetrics.widthPixels
        centralXMin = 0
        centralYMax = displayMetrics.heightPixels
        centralYMin = 0
        widthMax = 100000
        widthMin = 0
        heightMax = 100000
        heightMin = 0

        paintEdit.style = Paint.Style.STROKE
        paintEdit.strokeWidth = EDIT_OUTLINE_WIDTH_DP * resources.displayMetrics.density
        paintEdit.pathEffect = DashPathEffect(FloatArray(2) { EDIT_OUTLINE_DASH_DP * resources.displayMetrics.density }, 0f)
        paintText.textAlign = Paint.Align.LEFT
        paintBackground.style = Paint.Style.FILL

        preParseText = attributesMap[COLUMN_INT_SIMPLIFY_PERFORMANCE_PRE_PARSE_TEXT] as? String ?: context.getString(R.string.crown_performance_default)
        radius = (attributesMap.get(COLUMN_INT_ELEMENT_RADIUS) as Long).toInt()
        textSize = (attributesMap.get(COLUMN_INT_SIMPLIFY_PERFORMANCE_TEXT_SIZE) as Long).toInt()
        textColor = (attributesMap.get(COLUMN_INT_SIMPLIFY_PERFORMANCE_TEXT_COLOR) as Long).toInt()
        backgroundColor = (attributesMap.get(COLUMN_INT_ELEMENT_BACKGROUND_COLOR) as Long).toInt()

        // 检查是否包含时钟占位符
        checkForClockPlaceholder()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        (context as? Game)?.addPerformanceInfoDisplay(performanceInfoDisplayListener)
        renderPerformanceText()
        if (showClock) heartbeatHandler.postDelayed(heartbeat, HEARTBEAT_INTERVAL_MS)
    }

    override fun onDetachedFromWindow() {
        heartbeatHandler.removeCallbacks(heartbeat)
        (context as? Game)?.removePerformanceInfoDisplay(performanceInfoDisplayListener)
        super.onDetachedFromWindow()
    }

    private fun renderPerformanceText() {
        val matcher = pattern.matcher(preParseText)
        val text = StringBuffer()
        while (matcher.find()) {
            val key = com.limelight.utils.PerformanceTemplateTokens.canonicalize(matcher.group(1))
            matcher.appendReplacement(text, Matcher.quoteReplacement(latestPerformanceAttrs[key] ?: "N/A"))
        }
        matcher.appendTail(text)
        afterParseText = text.toString()
        if (showClock) {
            val now = Calendar.getInstance().time
            afterParseText = afterParseText.replace("HH", hourFormat.format(now))
                .replace("MM", minuteFormat.format(now))
                .replace("SS", secondFormat.format(now))
        }
        changeSize()
    }

    // --- 尺寸和绘制 ---

    private fun changeSize() {
        paintText.textSize = textSize.toFloat()

        // 按换行符分割文本
        val lines = afterParseText.split("\n")
        if (lines.size == 0) { // 处理空文本的情况
            setElementWidth(horizontalPadding * 2)
            setElementHeight(verticalPadding * 2)
            return
        }

        // 计算最长一行的宽度
        var maxWidth = 0f
        for (line in lines) {
            val lineWidth = paintText.measureText(line)
            if (lineWidth > maxWidth) {
                maxWidth = lineWidth
            }
        }

        // 计算总高度
        val fontMetrics = paintText.fontMetrics
        val singleLineHeight = fontMetrics.bottom - fontMetrics.top
        val totalTextHeight = (singleLineHeight * lines.size).toInt()

        val width = maxWidth.toInt() + horizontalPadding * 2
        val height = totalTextHeight + verticalPadding * 2
        setElementWidth(width)
        setElementHeight(height)

        invalidate()
    }

    override fun onElementDraw(canvas: Canvas) {
        val density = resources.displayMetrics.density
        val w = getElementWidth().toFloat()
        val h = getElementHeight().toFloat()
        val r = radius.toFloat().coerceAtMost(minOf(w, h) * 0.5f)

        val theme = currentMaterialTheme
        if (theme != null || Color.alpha(backgroundColor) != 0) {
            surfaceRenderer.drawButtonSurface(
                canvas, w, h, r, 0.9f * density, density,
                0x28FFFFFF, 0x28FFFFFF, backgroundColor, 0f, theme
            )
        }

        paintText.color = textColor
        paintText.setShadowLayer(2f * density, 0f, 1f * density, 0x99000000.toInt())
        val lines = afterParseText.split("\n")
        val fontMetrics = paintText.fontMetrics
        val lineHeight = fontMetrics.bottom - fontMetrics.top
        val startY = verticalPadding - fontMetrics.top
        for (i in lines.indices) {
            val currentY = startY + (i * lineHeight)
            canvas.drawText(lines[i], horizontalPadding.toFloat(), currentY, paintText)
        }
        paintText.clearShadowLayer()

        val mode = elementController.getMode()
        if (mode === ElementController.Mode.Select ||
            (mode === ElementController.Mode.Edit &&
                !elementController.isSelectedElement(this) &&
                !elementController.isInMultiSelection(this))) {
            val inset = 1.5f * density
            rect.set(inset, inset, w - inset, h - inset)
            paintEdit.color = if (mode === ElementController.Mode.Edit) EDIT_OUTLINE else editColor
            canvas.drawRoundRect(rect, r.coerceAtLeast(4f * density), r.coerceAtLeast(4f * density), paintEdit)
        }
    }

    // --- UI 和页面逻辑 ---

    override fun kind() = Inspector.Kind(R.string.deck_add_info, R.drawable.gl_ic_chart)

    override fun Inspector.describe() {
        card(R.string.deck_in_shown) {
            words(R.string.deck_in_shown_text, { preParseText.replace("\\n", "\n") }, lines = 6) { setElementPreParseText(it) }
            note { context.getString(R.string.deck_in_shown_hint, TOKENS) }
            action(R.string.deck_in_shown_reset, R.drawable.gl_ic_reset) {
                once { setElementPreParseText(context.getString(R.string.crown_performance_default)) }
            }
        }
        card(R.string.deck_size_title, beside = true) {
            number(R.string.deck_in_text, 10..50, { textSize }) { setElementTextSize(it) }
            corners({ radius }) { setElementRadius(it) }
            opacity()
        }
        advanced {
            position()
            layer()
            colors(
                Inspector.Tone(R.string.deck_in_color_text, { textColor }) { setElementTextColor(it) },
                Inspector.Tone(R.string.deck_in_color_ground, { backgroundColor }) { setElementBackgroundColor(it) },
            )
            styles()
        }
    }

    // --- 数据持久化和状态更新 ---

    private fun getSaveContentValues(): ContentValues {
        val contentValues = ContentValues()
        contentValues.put(COLUMN_INT_ELEMENT_TYPE, ELEMENT_TYPE_SIMPLIFY_PERFORMANCE)
        contentValues.put(COLUMN_INT_SIMPLIFY_PERFORMANCE_PRE_PARSE_TEXT, preParseText)
        contentValues.put(COLUMN_INT_ELEMENT_WIDTH, getElementWidth())
        contentValues.put(COLUMN_INT_ELEMENT_HEIGHT, getElementHeight())
        contentValues.put(COLUMN_INT_ELEMENT_LAYER, layer)
        contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_X, getElementCentralX())
        contentValues.put(COLUMN_INT_ELEMENT_CENTRAL_Y, getElementCentralY())
        contentValues.put(COLUMN_INT_ELEMENT_RADIUS, radius)
        contentValues.put(COLUMN_INT_SIMPLIFY_PERFORMANCE_TEXT_SIZE, textSize)
        contentValues.put(COLUMN_INT_SIMPLIFY_PERFORMANCE_TEXT_COLOR, textColor)
        contentValues.put(COLUMN_INT_ELEMENT_BACKGROUND_COLOR, backgroundColor)
        return contentValues
    }

    override fun save() {
        elementController.updateElement(elementId!!, getSaveContentValues())
    }

    // --- Setters ---

    fun setElementPreParseText(preParseText: String) {
        this.preParseText = if (preParseText.isEmpty()) " " else preParseText
        checkForClockPlaceholder()
        if (isAttachedToWindow) {
            renderPerformanceText()
            heartbeatHandler.removeCallbacks(heartbeat)
            if (showClock) heartbeatHandler.postDelayed(heartbeat, HEARTBEAT_INTERVAL_MS)
        }
    }

    fun setElementRadius(radius: Int) {
        this.radius = radius
        invalidate()
    }

    fun setElementTextColor(textColor: Int) {
        this.textColor = textColor
        invalidate()
    }

    fun setElementTextSize(textSize: Int) {
        this.textSize = textSize
        changeSize()
    }

    fun setElementBackgroundColor(backgroundColor: Int) {
        this.backgroundColor = backgroundColor
        invalidate()
    }

    override fun getCrownStyle(): CrownElementStyle {
        return CrownElementStyle(
            normalColor = textColor,
            pressedColor = textColor,
            backgroundColor = backgroundColor,
            normalTextColor = textColor,
            pressedTextColor = textColor,
            radius = radius,
            thick = null,
            textSizePercent = null
        )
    }

    override fun applyCrownStyle(style: CrownElementStyle) {
        style.normalTextColor?.let { textColor = it }
        backgroundColor = style.backgroundColor
        style.radius?.let { radius = it.coerceAtMost(minOf(getElementWidth(), getElementHeight()) / 2) }
        invalidate()
        updatePage()
    }

    override fun getOverallOpacityPercent(): Int {
        return ((Color.alpha(textColor) * 100 + 127) / 255).coerceIn(10, 100)
    }

    override fun setOverallOpacityPercent(percent: Int) {
        val p = percent.coerceIn(10, 100)
        val textAlpha = p * 255 / 100
        val bgAlpha = if (Color.alpha(backgroundColor) == 0) 0 else (0xB8 * p / 100f).toInt().coerceIn(12, 220)
        textColor = (textColor and 0x00FFFFFF) or (textAlpha shl 24)
        backgroundColor = (backgroundColor and 0x00FFFFFF) or (bgAlpha shl 24)
        invalidate()
        updatePage()
    }

    // --- 其他 ---

    override fun onElementTouchEvent(event: MotionEvent): Boolean {
        return false
    }

    // 添加检查时钟占位符的方法
    private fun checkForClockPlaceholder() {
        showClock = preParseText.contains("HH") || preParseText.contains("MM") || preParseText.contains("SS")
    }
}
