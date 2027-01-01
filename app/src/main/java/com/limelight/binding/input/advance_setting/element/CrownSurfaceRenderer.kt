/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.element

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.limelight.binding.input.advance_setting.DeckKeys
import kotlin.math.min

/**
 * Draws the parts of the Control Deck's buttons: their glass ([DeckGlass]) and the letters and icons on it.
 */
class CrownSurfaceRenderer {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val arcRect = RectF()
    private val iconPath = Path()
    private val fontMetrics = Paint.FontMetrics()

    private var iconShade = ICON_SHADE
    private var glass: DeckGlass? = null

    /** What is to be seen through glass drawn on a canvas, at this opacity, while a button is drawing itself. */
    internal var behind: ((Canvas, Float) -> Paint?)? = null

    private fun glass(density: Float): DeckGlass =
        glass?.takeIf { it.density == density } ?: DeckGlass(density).also { glass = it }

    /** The glass of a button in a box of [width] by [height]; [lit] is a switch that is on. */
    fun drawButtonSurface(
        canvas: Canvas,
        width: Float,
        height: Float,
        radiusPx: Float,
        density: Float,
        tint: Int,
        opacity: Float,
        pressProgress: Float,
        lit: Boolean = false
    ) {
        // Without the gap, buttons put side by side would touch
        val inset = 1.5f * density
        val w = width - inset * 2f
        val h = height - inset * 2f
        val checkpoint = canvas.save()
        canvas.translate(inset, inset)
        glass(density).draw(canvas, DeckGlass.Shape.BUTTON, w, h, radiusPx, tint, lit, pressProgress, opacity,
            behind?.invoke(canvas, opacity))
        canvas.restoreToCount(checkpoint)
    }

    /** What is written on the glass: white, also under a finger. */
    fun inkColor(pressProgress: Float, opacity: Float): Int =
        withAlpha(Color.WHITE, ((0xF2 + (0xFF - 0xF2) * pressProgress.coerceIn(0f, 1f)) * opacity.coerceIn(0f, 1f)).toInt())

    /** Its shadow, [alpha] strong at rest. */
    fun shadeColor(alpha: Int, pressProgress: Float, opacity: Float): Int =
        withAlpha(0, (alpha * (1f + DeckGlass.HELD_SHADE * pressProgress.coerceIn(0f, 1f)) * opacity.coerceIn(0f, 1f)).toInt())

    fun drawButtonContent(
        canvas: Canvas,
        width: Float,
        height: Float,
        density: Float,
        text: String?,
        valueTag: String?,
        iconId: String?,
        textSizePercent: Int,
        opacity: Float,
        pressProgress: Float,
        contentMode: Int = Element.CROWN_CONTENT_MODE_AUTO,
        keyLabel: String? = null,
    ) {
        if (opacity <= 0f) return
        val nameLabel = text.orEmpty()
        val resolvedKey = keyLabel?.takeIf { it.isNotEmpty() } ?: nameLabel
        val cx = width * 0.5f
        val cy = height * 0.5f
        val contentColor = inkColor(pressProgress, opacity)

        val resolvedIcon = iconId?.takeIf { it.isNotEmpty() } ?: inferIconFromTag(valueTag, resolvedKey)
        val mode = when (contentMode) {
            Element.CROWN_CONTENT_MODE_TEXT -> Element.CROWN_CONTENT_MODE_TEXT
            Element.CROWN_CONTENT_MODE_ICON -> Element.CROWN_CONTENT_MODE_ICON
            Element.CROWN_CONTENT_MODE_KEY -> Element.CROWN_CONTENT_MODE_KEY
            else -> when {
                valueTag != null && DeckKeys.isGamepad(valueTag) -> Element.CROWN_CONTENT_MODE_ICON
                valueTag != null && DeckKeys.isKeyboard(valueTag) -> Element.CROWN_CONTENT_MODE_KEY
                resolvedIcon != null -> Element.CROWN_CONTENT_MODE_ICON
                else -> Element.CROWN_CONTENT_MODE_KEY
            }
        }
        if (mode == Element.CROWN_CONTENT_MODE_ICON && resolvedIcon != null) {
            val iconSide = min(width, height)
            iconShade = shadeColor(0x88, pressProgress, opacity)
            val iconDrawn = drawVectorIcon(canvas, resolvedIcon, cx, cy, iconSide, density, contentColor)
            iconShade = ICON_SHADE
            if (iconDrawn) return
        }

        val label = when (mode) {
            Element.CROWN_CONTENT_MODE_TEXT -> nameLabel
            Element.CROWN_CONTENT_MODE_KEY -> resolvedKey
            else -> resolvedKey
        }
        if (label.isNotEmpty()) {
            var targetSize = (height * (textSizePercent / 100f)).coerceAtLeast(9f * density)
            val maxTextWidth = (width * 0.80f).coerceAtLeast(12f * density)
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.textSize = targetSize
            textPaint.isFakeBoldText = label.length <= 4
            val measured = textPaint.measureText(label)
            if (measured > maxTextWidth && measured > 0f) {
                targetSize = (targetSize * (maxTextWidth / measured)).coerceAtLeast(8f * density)
                textPaint.textSize = targetSize
            }
            textPaint.color = contentColor
            textPaint.setShadowLayer(2.5f * density, 0f, 1f * density, shadeColor(0x99, pressProgress, opacity))
            textPaint.getFontMetrics(fontMetrics)
            val baselineY = cy - (fontMetrics.top + fontMetrics.bottom) * 0.5f
            canvas.drawText(label, cx, baselineY, textPaint)
            textPaint.clearShadowLayer()
        }
    }

    /** Small subtle button name tucked inside the top-right corner of a trackpad or touch-view surface. */
    fun drawCornerLabel(
        canvas: Canvas,
        width: Float,
        height: Float,
        cornerRadius: Float,
        density: Float,
        text: String?,
        opacity: Float,
        pressProgress: Float,
    ) {
        val label = text?.trim().orEmpty()
        if (label.isEmpty() || opacity <= 0f || width <= 0f || height <= 0f) return
        val padX = maxOf(10f * density, cornerRadius * 0.45f)
        val padY = maxOf(8f * density, cornerRadius * 0.35f)
        val maxWidth = (width - padX * 2f).coerceAtLeast(8f * density)
        val baseSize = (11f * density).coerceIn(9f * density, min(14f * density, height * 0.22f).coerceAtLeast(9f * density))
        textPaint.textAlign = Paint.Align.RIGHT
        textPaint.textSize = baseSize
        textPaint.isFakeBoldText = false
        val measured = textPaint.measureText(label)
        if (measured > maxWidth && measured > 0f) {
            textPaint.textSize = (baseSize * (maxWidth / measured)).coerceAtLeast(7f * density)
        }
        val ink = inkColor(pressProgress, opacity)
        textPaint.color = withAlpha(ink, (Color.alpha(ink) * 0.78f).toInt())
        textPaint.setShadowLayer(2f * density, 0f, 1f * density, shadeColor(0x99, pressProgress, opacity))
        textPaint.getFontMetrics(fontMetrics)
        canvas.drawText(label, width - padX, padY - fontMetrics.ascent, textPaint)
        textPaint.clearShadowLayer()
        textPaint.textAlign = Paint.Align.CENTER
    }

    fun drawCombineBadge(
        canvas: Canvas,
        width: Float,
        height: Float,
        density: Float,
        color: Int
    ) {
        val r = (1.7f * density).coerceAtLeast(1.5f)
        val cy = height * 0.80f
        val cx = width * 0.5f
        strokePaint.strokeWidth = (1f * density).coerceAtLeast(1f)
        strokePaint.color = withAlpha(color, Color.alpha(color) * 0xCC / 0xFF)
        canvas.drawCircle(cx - r * 0.85f, cy, r, strokePaint)
        canvas.drawCircle(cx + r * 0.85f, cy, r, strokePaint)
    }

    /** The plate a stick moves on, or the ground of the open wheel. */
    fun drawStickBase(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        outerRadius: Float,
        density: Float,
        tint: Int,
        opacity: Float
    ) = drawRound(canvas, DeckGlass.Shape.STICK_BASE, cx, cy, outerRadius, density, tint, opacity)

    /** Only while the layout is edited, where it helps to set it. */
    fun drawStickDeadZone(canvas: Canvas, cx: Float, cy: Float, radius: Float, density: Float, opacity: Float) {
        if (radius <= 2f) return
        strokePaint.strokeWidth = maxOf(1f, 1.1f * density)
        strokePaint.color = withAlpha(Color.WHITE, (0x66 * opacity).toInt())
        canvas.drawCircle(cx, cy, radius, strokePaint)
    }

    private fun drawRound(
        canvas: Canvas, shape: DeckGlass.Shape, cx: Float, cy: Float, radius: Float, density: Float, tint: Int, opacity: Float
    ) {
        if (radius <= 2f) return
        val checkpoint = canvas.save()
        canvas.translate(cx - radius, cy - radius)
        glass(density).draw(canvas, shape, radius * 2f, radius * 2f, radius, tint, false, 0f, opacity,
            // The knob is on a plate that already has it
            if (shape == DeckGlass.Shape.KNOB) null else behind?.invoke(canvas, opacity))
        canvas.restoreToCount(checkpoint)
    }

    fun drawStickMiddleHeldRing(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        baseRadius: Float,
        density: Float,
        opacity: Float
    ) {
        if (baseRadius <= 2f) return
        val ringWidth = maxOf(1.6f * density, 2f)
        strokePaint.strokeWidth = ringWidth
        strokePaint.color = withAlpha(Color.WHITE, (205 * opacity).toInt())
        canvas.drawCircle(cx, cy, baseRadius + ringWidth * 1.4f, strokePaint)
    }

    fun drawStickMiddlePulse(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        baseRadius: Float,
        density: Float,
        opacity: Float,
        progress: Float
    ) {
        if (baseRadius <= 2f) return
        val eased = 1f - (1f - progress) * (1f - progress)
        val ringRadius = (baseRadius - (2f + 4f * eased) * density).coerceAtLeast(1f)
        strokePaint.strokeWidth = maxOf(2f * density, 2.5f)
        strokePaint.color = withAlpha(Color.WHITE, ((1f - progress) * 235f * opacity).toInt().coerceIn(0, 235))
        canvas.drawCircle(cx, cy, ringRadius, strokePaint)
    }

    fun drawStickKnobContent(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        density: Float,
        text: String?,
        iconId: String?,
        contentMode: Int,
        textSizePercent: Int,
        opacity: Float,
        keyLabel: String? = null,
    ) {
        if (radius <= 2f || (text.isNullOrEmpty() && keyLabel.isNullOrEmpty() && iconId.isNullOrEmpty())) return
        val save = canvas.save()
        canvas.translate(cx - radius, cy - radius)
        drawButtonContent(
            canvas, radius * 2f, radius * 2f, density, text, null, iconId,
            textSizePercent, opacity, 0f, contentMode, keyLabel,
        )
        canvas.restoreToCount(save)
    }

    /** [scale] is for a moment's change of size: another radius would be painted anew for every frame. */
    fun drawStickCap(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        capRadius: Float,
        density: Float,
        opacity: Float,
        scale: Float = 1f
    ) {
        val checkpoint = canvas.save()
        canvas.scale(scale, scale, cx, cy)
        drawRound(canvas, DeckGlass.Shape.KNOB, cx, cy, capRadius, density, 0, opacity)
        canvas.restoreToCount(checkpoint)
    }

    /** The direction pad. [arms] is how far each is pressed, 0..1: left, up, right, down. */
    fun drawPad(
        canvas: Canvas,
        width: Float,
        height: Float,
        density: Float,
        tint: Int,
        opacity: Float,
        arms: FloatArray
    ) {
        val pad = 2f * density
        val w = width - pad * 2f
        val h = height - pad * 2f
        if (w <= 4f || h <= 4f || opacity <= 0f) return
        val checkpoint = canvas.save()
        canvas.translate(pad, pad)
        val radius = min(w, h) * 0.08f
        glass(density).run {
            draw(canvas, DeckGlass.Shape.PAD, w, h, radius, tint, false, 0f, opacity, behind?.invoke(canvas, opacity))
            drawArms(canvas, w, h, radius, arms, opacity)
        }
        val size = min(w * 0.32f, h * 0.32f) * 0.24f
        drawArrow(canvas, w * 0.18f, h * 0.5f, size, 180f, arms[0], opacity)
        drawArrow(canvas, w * 0.5f, h * 0.18f, size, 270f, arms[1], opacity)
        drawArrow(canvas, w * 0.82f, h * 0.5f, size, 0f, arms[2], opacity)
        drawArrow(canvas, w * 0.5f, h * 0.82f, size, 90f, arms[3], opacity)
        canvas.restoreToCount(checkpoint)
    }

    private fun drawArrow(canvas: Canvas, cx: Float, cy: Float, size: Float, angleDeg: Float, press: Float, opacity: Float) {
        val save = canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(angleDeg)
        iconPath.reset()
        iconPath.moveTo(size, 0f)
        iconPath.lineTo(-size * 0.75f, -size * 0.78f)
        iconPath.lineTo(-size * 0.75f, size * 0.78f)
        iconPath.close()
        // Quieter than letters at rest, as there are four of them
        val ink = inkColor(press, opacity)
        fillPaint.color = withAlpha(ink, (Color.alpha(ink) * (0.8f + 0.2f * press)).toInt())
        canvas.drawPath(iconPath, fillPaint)
        canvas.restoreToCount(save)
    }

    private fun drawVectorIcon(
        canvas: Canvas,
        icon: String,
        cx: Float,
        cy: Float,
        minSide: Float,
        density: Float,
        color: Int
    ): Boolean {
        val r = (minSide * 0.23f).coerceAtLeast(6f * density)
        iconPaint.color = color
        iconPaint.strokeWidth = (minSide * 0.042f).coerceIn(1.5f * density, 3.2f * density)
        iconPaint.setShadowLayer(2f * density, 0f, 1f * density, iconShade)
        var drawn = true
        when (icon) {
            ICON_SCROLL_UP -> {
                iconPaint.style = Paint.Style.STROKE
                iconPath.reset()
                iconPath.moveTo(cx - r * 0.65f, cy + r * 0.25f)
                iconPath.lineTo(cx, cy - r * 0.45f)
                iconPath.lineTo(cx + r * 0.65f, cy + r * 0.25f)
                canvas.drawPath(iconPath, iconPaint)
                canvas.drawLine(cx, cy - r * 0.35f, cx, cy + r * 0.65f, iconPaint)
            }
            ICON_SCROLL_DOWN -> {
                iconPaint.style = Paint.Style.STROKE
                iconPath.reset()
                iconPath.moveTo(cx - r * 0.65f, cy - r * 0.25f)
                iconPath.lineTo(cx, cy + r * 0.45f)
                iconPath.lineTo(cx + r * 0.65f, cy - r * 0.25f)
                canvas.drawPath(iconPath, iconPaint)
                canvas.drawLine(cx, cy - r * 0.65f, cx, cy + r * 0.35f, iconPaint)
            }
            ICON_MOUSE_LEFT, ICON_MOUSE_RIGHT -> {
                iconPaint.style = Paint.Style.STROKE
                arcRect.set(cx - r * 0.62f, cy - r * 0.85f, cx + r * 0.62f, cy + r * 0.85f)
                canvas.drawRoundRect(arcRect, r * 0.55f, r * 0.55f, iconPaint)
                canvas.drawLine(cx - r * 0.6f, cy - r * 0.15f, cx + r * 0.6f, cy - r * 0.15f, iconPaint)
                canvas.drawLine(cx, cy - r * 0.85f, cx, cy - r * 0.15f, iconPaint)
                iconPaint.style = Paint.Style.FILL
                val dotX = if (icon == ICON_MOUSE_LEFT) cx - r * 0.28f else cx + r * 0.28f
                canvas.drawCircle(dotX, cy - r * 0.45f, r * 0.14f, iconPaint)
            }
            ICON_CROSSHAIR -> {
                iconPaint.style = Paint.Style.STROKE
                canvas.drawCircle(cx, cy, r * 0.68f, iconPaint)
                canvas.drawLine(cx - r, cy, cx - r * 0.35f, cy, iconPaint)
                canvas.drawLine(cx + r * 0.35f, cy, cx + r, cy, iconPaint)
                canvas.drawLine(cx, cy - r, cx, cy - r * 0.35f, iconPaint)
                canvas.drawLine(cx, cy + r * 0.35f, cx, cy + r, iconPaint)
            }
            ICON_JUMP -> {
                iconPaint.style = Paint.Style.STROKE
                iconPath.reset()
                iconPath.moveTo(cx - r * 0.55f, cy - r * 0.1f)
                iconPath.lineTo(cx, cy - r * 0.72f)
                iconPath.lineTo(cx + r * 0.55f, cy - r * 0.1f)
                canvas.drawPath(iconPath, iconPaint)
                canvas.drawLine(cx - r * 0.6f, cy + r * 0.65f, cx + r * 0.6f, cy + r * 0.65f, iconPaint)
            }
            ICON_CROUCH -> {
                iconPaint.style = Paint.Style.STROKE
                iconPath.reset()
                iconPath.moveTo(cx - r * 0.55f, cy - r * 0.25f)
                iconPath.lineTo(cx, cy + r * 0.35f)
                iconPath.lineTo(cx + r * 0.55f, cy - r * 0.25f)
                canvas.drawPath(iconPath, iconPaint)
                canvas.drawLine(cx - r * 0.65f, cy + r * 0.68f, cx + r * 0.65f, cy + r * 0.68f, iconPaint)
            }
            ICON_RELOAD -> {
                iconPaint.style = Paint.Style.STROKE
                arcRect.set(cx - r * 0.72f, cy - r * 0.72f, cx + r * 0.72f, cy + r * 0.72f)
                canvas.drawArc(arcRect, -50f, 285f, false, iconPaint)
                iconPath.reset()
                iconPath.moveTo(cx + r * 0.42f, cy - r * 0.85f)
                iconPath.lineTo(cx + r * 0.68f, cy - r * 0.42f)
                iconPath.lineTo(cx + r * 0.18f, cy - r * 0.38f)
                canvas.drawPath(iconPath, iconPaint)
            }
            ICON_MENU -> {
                iconPaint.style = Paint.Style.STROKE
                for (i in -1..1) {
                    val y = cy + i * r * 0.55f
                    canvas.drawLine(cx - r * 0.68f, y, cx + r * 0.68f, y, iconPaint)
                }
            }
            ICON_EDIT -> {
                iconPaint.style = Paint.Style.STROKE
                iconPath.reset()
                iconPath.moveTo(cx - r * 0.65f, cy + r * 0.65f)
                iconPath.lineTo(cx - r * 0.55f, cy + r * 0.18f)
                iconPath.lineTo(cx + r * 0.38f, cy - r * 0.72f)
                iconPath.lineTo(cx + r * 0.72f, cy - r * 0.38f)
                iconPath.lineTo(cx - r * 0.18f, cy + r * 0.55f)
                iconPath.close()
                canvas.drawPath(iconPath, iconPaint)
            }
            ICON_ZOOM -> {
                iconPaint.style = Paint.Style.STROKE
                canvas.drawCircle(cx - r * 0.15f, cy - r * 0.15f, r * 0.55f, iconPaint)
                canvas.drawLine(cx + r * 0.25f, cy + r * 0.25f, cx + r * 0.75f, cy + r * 0.75f, iconPaint)
            }
            ICON_SHIELD -> {
                iconPaint.style = Paint.Style.STROKE
                iconPath.reset()
                iconPath.moveTo(cx, cy - r * 0.82f)
                iconPath.lineTo(cx + r * 0.7f, cy - r * 0.5f)
                iconPath.lineTo(cx + r * 0.58f, cy + r * 0.2f)
                iconPath.lineTo(cx, cy + r * 0.82f)
                iconPath.lineTo(cx - r * 0.58f, cy + r * 0.2f)
                iconPath.lineTo(cx - r * 0.7f, cy - r * 0.5f)
                iconPath.close()
                canvas.drawPath(iconPath, iconPaint)
            }
            else -> drawn = drawExtraIcon(canvas, icon, cx, cy, r)
        }
        iconPaint.clearShadowLayer()
        return drawn
    }

    private fun drawExtraIcon(canvas: Canvas, icon: String, cx: Float, cy: Float, r: Float): Boolean {
        when (icon) {
            ICON_MOUSE_MIDDLE, ICON_MOUSE_WHEEL -> {
                iconPaint.style = Paint.Style.STROKE
                arcRect.set(cx - r * 0.62f, cy - r * 0.85f, cx + r * 0.62f, cy + r * 0.85f)
                canvas.drawRoundRect(arcRect, r * 0.55f, r * 0.55f, iconPaint)
                canvas.drawLine(cx, cy - r * 0.85f, cx, cy + r * 0.05f, iconPaint)
                iconPaint.style = Paint.Style.FILL
                canvas.drawRoundRect(cx - r * 0.09f, cy - r * 0.55f, cx + r * 0.09f, cy - r * 0.18f, r * 0.09f, r * 0.09f, iconPaint)
            }
            ICON_KEYBOARD -> {
                iconPaint.style = Paint.Style.STROKE
                arcRect.set(cx - r * 0.9f, cy - r * 0.55f, cx + r * 0.9f, cy + r * 0.55f)
                canvas.drawRoundRect(arcRect, r * 0.16f, r * 0.16f, iconPaint)
                iconPaint.style = Paint.Style.FILL
                for (row in 0..1) {
                    for (col in -2..2) {
                        canvas.drawCircle(cx + col * r * 0.3f, cy - r * 0.2f + row * r * 0.36f, r * 0.075f, iconPaint)
                    }
                }
            }
            ICON_GAMEPAD -> {
                iconPaint.style = Paint.Style.STROKE
                arcRect.set(cx - r * 0.95f, cy - r * 0.48f, cx + r * 0.95f, cy + r * 0.55f)
                canvas.drawRoundRect(arcRect, r * 0.38f, r * 0.38f, iconPaint)
                canvas.drawCircle(cx - r * 0.45f, cy + r * 0.02f, r * 0.2f, iconPaint)
                canvas.drawCircle(cx + r * 0.45f, cy + r * 0.02f, r * 0.2f, iconPaint)
            }
            ICON_BUTTON_A, ICON_BUTTON_B, ICON_BUTTON_X, ICON_BUTTON_Y -> {
                drawGlyphText(canvas, letterForButton(icon), cx, cy, r * 1.45f)
            }
            ICON_PS_TRIANGLE, ICON_PS_CIRCLE, ICON_PS_CROSS, ICON_PS_SQUARE -> {
                iconPaint.style = Paint.Style.STROKE
                when (icon) {
                    ICON_PS_TRIANGLE -> {
                        iconPath.reset()
                        iconPath.moveTo(cx, cy - r * 0.62f)
                        iconPath.lineTo(cx + r * 0.68f, cy + r * 0.5f)
                        iconPath.lineTo(cx - r * 0.68f, cy + r * 0.5f)
                        iconPath.close()
                        canvas.drawPath(iconPath, iconPaint)
                    }
                    ICON_PS_CIRCLE -> canvas.drawCircle(cx, cy, r * 0.62f, iconPaint)
                    ICON_PS_CROSS -> {
                        canvas.drawLine(cx - r * 0.5f, cy - r * 0.5f, cx + r * 0.5f, cy + r * 0.5f, iconPaint)
                        canvas.drawLine(cx + r * 0.5f, cy - r * 0.5f, cx - r * 0.5f, cy + r * 0.5f, iconPaint)
                    }
                    else -> canvas.drawRect(cx - r * 0.5f, cy - r * 0.5f, cx + r * 0.5f, cy + r * 0.5f, iconPaint)
                }
            }
            ICON_TRIGGER_L, ICON_TRIGGER_R -> {
                val dir = if (icon == ICON_TRIGGER_L) -1f else 1f
                iconPaint.style = Paint.Style.STROKE
                iconPath.reset()
                iconPath.moveTo(cx - dir * r * 0.42f, cy - r * 0.68f)
                iconPath.lineTo(cx + dir * r * 0.34f, cy - r * 0.68f)
                iconPath.cubicTo(
                    cx + dir * r * 0.62f, cy - r * 0.68f,
                    cx + dir * r * 0.72f, cy - r * 0.25f,
                    cx + dir * r * 0.66f, cy + r * 0.52f,
                )
                iconPath.cubicTo(
                    cx + dir * r * 0.64f, cy + r * 0.72f,
                    cx + dir * r * 0.42f, cy + r * 0.76f,
                    cx + dir * r * 0.14f, cy + r * 0.68f,
                )
                iconPath.lineTo(cx - dir * r * 0.44f, cy + r * 0.54f)
                iconPath.cubicTo(
                    cx - dir * r * 0.62f, cy + r * 0.48f,
                    cx - dir * r * 0.68f, cy + r * 0.26f,
                    cx - dir * r * 0.64f, cy - r * 0.42f,
                )
                iconPath.cubicTo(
                    cx - dir * r * 0.62f, cy - r * 0.60f,
                    cx - dir * r * 0.54f, cy - r * 0.68f,
                    cx - dir * r * 0.42f, cy - r * 0.68f,
                )
                iconPath.close()
                canvas.drawPath(iconPath, iconPaint)
                drawGlyphText(canvas, if (icon == ICON_TRIGGER_L) "LT" else "RT", cx, cy + r * 0.02f, r * 0.62f)
            }
            ICON_BUMPER_L, ICON_BUMPER_R -> {
                val dir = if (icon == ICON_BUMPER_L) -1f else 1f
                iconPaint.style = Paint.Style.STROKE
                iconPath.reset()
                iconPath.moveTo(cx - dir * r * 0.86f, cy + r * 0.34f)
                iconPath.lineTo(cx - dir * r * 0.86f, cy - r * 0.12f)
                iconPath.cubicTo(
                    cx - dir * r * 0.86f, cy - r * 0.36f,
                    cx - dir * r * 0.66f, cy - r * 0.44f,
                    cx - dir * r * 0.36f, cy - r * 0.44f,
                )
                iconPath.lineTo(cx + dir * r * 0.28f, cy - r * 0.44f)
                iconPath.cubicTo(
                    cx + dir * r * 0.66f, cy - r * 0.44f,
                    cx + dir * r * 0.90f, cy - r * 0.18f,
                    cx + dir * r * 0.90f, cy + r * 0.22f,
                )
                iconPath.lineTo(cx + dir * r * 0.90f, cy + r * 0.34f)
                iconPath.cubicTo(
                    cx + dir * r * 0.90f, cy + r * 0.42f,
                    cx + dir * r * 0.78f, cy + r * 0.44f,
                    cx + dir * r * 0.62f, cy + r * 0.44f,
                )
                iconPath.lineTo(cx - dir * r * 0.72f, cy + r * 0.44f)
                iconPath.cubicTo(
                    cx - dir * r * 0.82f, cy + r * 0.44f,
                    cx - dir * r * 0.86f, cy + r * 0.40f,
                    cx - dir * r * 0.86f, cy + r * 0.34f,
                )
                iconPath.close()
                canvas.drawPath(iconPath, iconPaint)
                drawGlyphText(canvas, if (icon == ICON_BUMPER_L) "LB" else "RB", cx, cy + r * 0.04f, r * 0.62f)
            }
            ICON_STICK_L3, ICON_STICK_R3 -> {
                iconPaint.style = Paint.Style.STROKE
                canvas.drawCircle(cx, cy - r * 0.14f, r * 0.54f, iconPaint)
                drawGlyphText(canvas, if (icon == ICON_STICK_L3) "L" else "R", cx, cy - r * 0.14f, r * 0.62f)
                iconPath.reset()
                iconPath.moveTo(cx - r * 0.30f, cy + r * 0.54f)
                iconPath.lineTo(cx, cy + r * 0.80f)
                iconPath.lineTo(cx + r * 0.30f, cy + r * 0.54f)
                canvas.drawPath(iconPath, iconPaint)
            }
            ICON_ARROW_UP, ICON_ARROW_DOWN, ICON_ARROW_LEFT, ICON_ARROW_RIGHT -> {
                iconPaint.style = Paint.Style.FILL_AND_STROKE
                iconPath.reset()
                when (icon) {
                    ICON_ARROW_UP -> {
                        iconPath.moveTo(cx, cy - r * 0.62f)
                        iconPath.lineTo(cx - r * 0.54f, cy + r * 0.32f)
                        iconPath.lineTo(cx + r * 0.54f, cy + r * 0.32f)
                    }
                    ICON_ARROW_DOWN -> {
                        iconPath.moveTo(cx, cy + r * 0.62f)
                        iconPath.lineTo(cx - r * 0.54f, cy - r * 0.32f)
                        iconPath.lineTo(cx + r * 0.54f, cy - r * 0.32f)
                    }
                    ICON_ARROW_LEFT -> {
                        iconPath.moveTo(cx - r * 0.62f, cy)
                        iconPath.lineTo(cx + r * 0.32f, cy - r * 0.54f)
                        iconPath.lineTo(cx + r * 0.32f, cy + r * 0.54f)
                    }
                    else -> {
                        iconPath.moveTo(cx + r * 0.62f, cy)
                        iconPath.lineTo(cx - r * 0.32f, cy - r * 0.54f)
                        iconPath.lineTo(cx - r * 0.32f, cy + r * 0.54f)
                    }
                }
                iconPath.close()
                canvas.drawPath(iconPath, iconPaint)
            }
            ICON_DPAD -> {
                iconPaint.style = Paint.Style.STROKE
                iconPath.reset()
                iconPath.moveTo(cx - r * 0.28f, cy - r * 0.85f)
                iconPath.lineTo(cx + r * 0.28f, cy - r * 0.85f)
                iconPath.lineTo(cx + r * 0.28f, cy - r * 0.28f)
                iconPath.lineTo(cx + r * 0.85f, cy - r * 0.28f)
                iconPath.lineTo(cx + r * 0.85f, cy + r * 0.28f)
                iconPath.lineTo(cx + r * 0.28f, cy + r * 0.28f)
                iconPath.lineTo(cx + r * 0.28f, cy + r * 0.85f)
                iconPath.lineTo(cx - r * 0.28f, cy + r * 0.85f)
                iconPath.lineTo(cx - r * 0.28f, cy + r * 0.28f)
                iconPath.lineTo(cx - r * 0.85f, cy + r * 0.28f)
                iconPath.lineTo(cx - r * 0.85f, cy - r * 0.28f)
                iconPath.lineTo(cx - r * 0.28f, cy - r * 0.28f)
                iconPath.close()
                canvas.drawPath(iconPath, iconPaint)
            }
            ICON_SPRINT -> {
                iconPaint.style = Paint.Style.STROKE
                for (i in 0..1) {
                    iconPath.reset()
                    iconPath.moveTo(cx - r * 0.55f + i * r * 0.5f, cy - r * 0.55f)
                    iconPath.lineTo(cx - r * 0.05f + i * r * 0.5f, cy)
                    iconPath.lineTo(cx - r * 0.55f + i * r * 0.5f, cy + r * 0.55f)
                    canvas.drawPath(iconPath, iconPaint)
                }
            }
            ICON_INTERACT -> {
                iconPaint.style = Paint.Style.STROKE
                canvas.drawCircle(cx - r * 0.12f, cy - r * 0.32f, r * 0.3f, iconPaint)
                canvas.drawLine(cx - r * 0.12f, cy - r * 0.02f, cx - r * 0.12f, cy + r * 0.62f, iconPaint)
                canvas.drawLine(cx - r * 0.45f, cy + r * 0.22f, cx + r * 0.25f, cy + r * 0.22f, iconPaint)
            }
            ICON_BACKPACK -> {
                iconPaint.style = Paint.Style.STROKE
                arcRect.set(cx - r * 0.6f, cy - r * 0.45f, cx + r * 0.6f, cy + r * 0.75f)
                canvas.drawRoundRect(arcRect, r * 0.22f, r * 0.22f, iconPaint)
                arcRect.set(cx - r * 0.28f, cy - r * 0.8f, cx + r * 0.28f, cy - r * 0.35f)
                canvas.drawArc(arcRect, 180f, 180f, false, iconPaint)
                canvas.drawLine(cx - r * 0.4f, cy + r * 0.02f, cx + r * 0.4f, cy + r * 0.02f, iconPaint)
            }
            ICON_MAP -> {
                iconPaint.style = Paint.Style.STROKE
                iconPath.reset()
                iconPath.moveTo(cx - r * 0.85f, cy - r * 0.55f)
                iconPath.lineTo(cx - r * 0.3f, cy - r * 0.75f)
                iconPath.lineTo(cx + r * 0.3f, cy - r * 0.4f)
                iconPath.lineTo(cx + r * 0.85f, cy - r * 0.6f)
                iconPath.lineTo(cx + r * 0.85f, cy + r * 0.55f)
                iconPath.lineTo(cx + r * 0.3f, cy + r * 0.75f)
                iconPath.lineTo(cx - r * 0.3f, cy + r * 0.4f)
                iconPath.lineTo(cx - r * 0.85f, cy + r * 0.6f)
                iconPath.close()
                canvas.drawPath(iconPath, iconPaint)
                canvas.drawLine(cx - r * 0.3f, cy - r * 0.75f, cx - r * 0.3f, cy + r * 0.4f, iconPaint)
                canvas.drawLine(cx + r * 0.3f, cy - r * 0.4f, cx + r * 0.3f, cy + r * 0.75f, iconPaint)
            }
            ICON_HEAL -> {
                iconPaint.style = Paint.Style.STROKE
                canvas.drawCircle(cx, cy, r * 0.75f, iconPaint)
                canvas.drawLine(cx - r * 0.4f, cy, cx + r * 0.4f, cy, iconPaint)
                canvas.drawLine(cx, cy - r * 0.4f, cx, cy + r * 0.4f, iconPaint)
            }
            ICON_GRENADE -> {
                iconPaint.style = Paint.Style.STROKE
                canvas.drawCircle(cx, cy + r * 0.12f, r * 0.55f, iconPaint)
                canvas.drawRect(cx - r * 0.16f, cy - r * 0.72f, cx + r * 0.16f, cy - r * 0.44f, iconPaint)
                canvas.drawLine(cx + r * 0.16f, cy - r * 0.6f, cx + r * 0.5f, cy - r * 0.78f, iconPaint)
            }
            ICON_MELEE -> {
                iconPaint.style = Paint.Style.STROKE
                canvas.drawLine(cx - r * 0.6f, cy + r * 0.6f, cx + r * 0.55f, cy - r * 0.55f, iconPaint)
                canvas.drawLine(cx - r * 0.12f, cy + r * 0.5f, cx + r * 0.12f, cy + r * 0.74f, iconPaint)
            }
            ICON_FIRE -> {
                iconPaint.style = Paint.Style.STROKE
                for (i in 0 until 8) {
                    val angle = Math.toRadians((i * 45).toDouble())
                    val dx = kotlin.math.cos(angle).toFloat()
                    val dy = kotlin.math.sin(angle).toFloat()
                    canvas.drawLine(cx + dx * r * 0.25f, cy + dy * r * 0.25f, cx + dx * r * 0.8f, cy + dy * r * 0.8f, iconPaint)
                }
                canvas.drawCircle(cx, cy, r * 0.18f, iconPaint)
            }
            ICON_AIM -> {
                iconPaint.style = Paint.Style.STROKE
                canvas.drawCircle(cx, cy, r * 0.55f, iconPaint)
                canvas.drawLine(cx - r * 0.9f, cy, cx - r * 0.5f, cy, iconPaint)
                canvas.drawLine(cx + r * 0.5f, cy, cx + r * 0.9f, cy, iconPaint)
                canvas.drawLine(cx, cy - r * 0.9f, cx, cy - r * 0.5f, iconPaint)
                canvas.drawLine(cx, cy + r * 0.5f, cx, cy + r * 0.9f, iconPaint)
            }
            ICON_VOICE -> {
                iconPaint.style = Paint.Style.STROKE
                arcRect.set(cx - r * 0.3f, cy - r * 0.75f, cx + r * 0.3f, cy + r * 0.15f)
                canvas.drawRoundRect(arcRect, r * 0.3f, r * 0.3f, iconPaint)
                arcRect.set(cx - r * 0.55f, cy - r * 0.35f, cx + r * 0.55f, cy + r * 0.4f)
                canvas.drawArc(arcRect, 0f, 180f, false, iconPaint)
                canvas.drawLine(cx, cy + r * 0.4f, cx, cy + r * 0.75f, iconPaint)
            }
            ICON_CHAT -> {
                iconPaint.style = Paint.Style.STROKE
                arcRect.set(cx - r * 0.8f, cy - r * 0.6f, cx + r * 0.8f, cy + r * 0.45f)
                canvas.drawRoundRect(arcRect, r * 0.28f, r * 0.28f, iconPaint)
                canvas.drawLine(cx - r * 0.3f, cy + r * 0.45f, cx - r * 0.45f, cy + r * 0.8f, iconPaint)
            }
            ICON_SCREENSHOT -> {
                iconPaint.style = Paint.Style.STROKE
                arcRect.set(cx - r * 0.8f, cy - r * 0.5f, cx + r * 0.8f, cy + r * 0.62f)
                canvas.drawRoundRect(arcRect, r * 0.18f, r * 0.18f, iconPaint)
                canvas.drawCircle(cx, cy + r * 0.05f, r * 0.28f, iconPaint)
                canvas.drawRect(cx - r * 0.25f, cy - r * 0.68f, cx + r * 0.25f, cy - r * 0.5f, iconPaint)
            }
            ICON_HOME -> {
                iconPaint.style = Paint.Style.STROKE
                iconPath.reset()
                iconPath.moveTo(cx - r * 0.8f, cy - r * 0.05f)
                iconPath.lineTo(cx, cy - r * 0.75f)
                iconPath.lineTo(cx + r * 0.8f, cy - r * 0.05f)
                canvas.drawPath(iconPath, iconPaint)
                arcRect.set(cx - r * 0.55f, cy - r * 0.15f, cx + r * 0.55f, cy + r * 0.8f)
                canvas.drawRoundRect(arcRect, r * 0.1f, r * 0.1f, iconPaint)
            }
            ICON_BACK -> {
                iconPaint.style = Paint.Style.STROKE
                iconPath.reset()
                iconPath.moveTo(cx + r * 0.7f, cy)
                iconPath.lineTo(cx - r * 0.6f, cy)
                iconPath.moveTo(cx - r * 0.2f, cy - r * 0.4f)
                iconPath.lineTo(cx - r * 0.6f, cy)
                iconPath.lineTo(cx - r * 0.2f, cy + r * 0.4f)
                canvas.drawPath(iconPath, iconPaint)
            }
            ICON_START -> {
                iconPaint.style = Paint.Style.STROKE
                for (i in -1..1) {
                    val y = cy + i * r * 0.44f
                    canvas.drawLine(cx - r * 0.62f, y, cx + r * 0.62f, y, iconPaint)
                }
            }
            ICON_SELECT -> {
                iconPaint.style = Paint.Style.STROKE
                // Back-left overlapping window frame
                iconPath.reset()
                iconPath.moveTo(cx - r * 0.20f, cy - r * 0.52f)
                iconPath.lineTo(cx - r * 0.64f, cy - r * 0.52f)
                iconPath.lineTo(cx - r * 0.64f, cy + r * 0.20f)
                iconPath.lineTo(cx - r * 0.34f, cy + r * 0.20f)
                canvas.drawPath(iconPath, iconPaint)
                // Front-right overlapping window frame
                canvas.drawRect(cx - r * 0.20f, cy - r * 0.14f, cx + r * 0.64f, cy + r * 0.56f, iconPaint)
            }
            ICON_ROLL -> {
                iconPaint.style = Paint.Style.STROKE
                arcRect.set(cx - r * 0.65f, cy - r * 0.65f, cx + r * 0.65f, cy + r * 0.65f)
                canvas.drawArc(arcRect, -60f, 300f, false, iconPaint)
                iconPath.reset()
                iconPath.moveTo(cx + r * 0.62f, cy - r * 0.62f)
                iconPath.lineTo(cx + r * 0.72f, cy - r * 0.18f)
                iconPath.lineTo(cx + r * 0.3f, cy - r * 0.42f)
                canvas.drawPath(iconPath, iconPaint)
            }
            else -> return false
        }
        return true
    }

    private fun drawGlyphText(canvas: Canvas, text: String, cx: Float, cy: Float, textSize: Float) {
        textPaint.color = iconPaint.color
        textPaint.textSize = textSize
        textPaint.isFakeBoldText = true
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.setShadowLayer(2f, 0f, 1f, 0x88000000.toInt())
        textPaint.getFontMetrics(fontMetrics)
        val baseline = cy - (fontMetrics.ascent + fontMetrics.descent) * 0.5f
        canvas.drawText(text, cx, baseline, textPaint)
        textPaint.clearShadowLayer()
    }

    private fun letterForButton(icon: String): String = when (icon) {
        ICON_BUTTON_A -> "A"
        ICON_BUTTON_B -> "B"
        ICON_BUTTON_X -> "X"
        else -> "Y"
    }

    fun drawIcon(canvas: Canvas, icon: String, cx: Float, cy: Float, minSide: Float, density: Float, color: Int): Boolean {
        iconPaint.color = color
        iconPaint.strokeWidth = (minSide * 0.042f).coerceIn(1.5f * density, 3.2f * density)
        iconPaint.isFakeBoldText = true
        return drawVectorIcon(canvas, icon, cx, cy, minSide, density, color)
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
    }

    companion object {
        /** The icon a button has by the key it sends, if it was given none. */
        internal fun inferIconFromTag(valueTag: String?, label: String): String? {
            if (valueTag == null) return null
            return when (valueTag) {
                "SU" -> ICON_SCROLL_UP
                "SD" -> ICON_SCROLL_DOWN
                "m1" -> ICON_MOUSE_LEFT
                "m2" -> ICON_MOUSE_MIDDLE
                "m3" -> ICON_MOUSE_RIGHT
                "g4096" -> ICON_BUTTON_A
                "g8192" -> ICON_BUTTON_B
                "g16384" -> ICON_BUTTON_X
                "g32768" -> ICON_BUTTON_Y
                "g256" -> ICON_BUMPER_L
                "g512" -> ICON_BUMPER_R
                "lt" -> ICON_TRIGGER_L
                "rt" -> ICON_TRIGGER_R
                "g64" -> ICON_STICK_L3
                "g128" -> ICON_STICK_R3
                "g16" -> ICON_START
                "g32" -> ICON_SELECT
                "g1024" -> ICON_HOME
                "g1" -> ICON_ARROW_UP
                "g2" -> ICON_ARROW_DOWN
                "g4" -> ICON_ARROW_LEFT
                "g8" -> ICON_ARROW_RIGHT
                "LS", "RS" -> ICON_GAMEPAD
                "OGM" -> ICON_MENU
                "EMS" -> ICON_EDIT
                "PZM" -> ICON_ZOOM
                "PKS", "AKS" -> ICON_KEYBOARD
                "MMS", "CMS", "TPM", "MTM", "MES", "MMO" -> ICON_MOUSE_LEFT
                "k62" -> ICON_JUMP
                "k59", "k60" -> ICON_SPRINT
                "k61" -> ICON_BACKPACK
                "k111" -> ICON_MENU
                else -> when {
                    valueTag.startsWith("k") && label.isNotEmpty() -> when (label.lowercase()) {
                        "space" -> ICON_JUMP
                        "shift" -> ICON_SPRINT
                        "tab" -> ICON_BACKPACK
                        "esc" -> ICON_MENU
                        else -> null
                    }
                    else -> null
                }
            }
        }

        private const val ICON_SHADE = 0x88 shl 24
        const val ICON_SCROLL_UP = "scroll_up"
        const val ICON_SCROLL_DOWN = "scroll_down"
        const val ICON_MOUSE_LEFT = "mouse_left"
        const val ICON_MOUSE_RIGHT = "mouse_right"
        const val ICON_CROSSHAIR = "crosshair"
        const val ICON_JUMP = "jump"
        const val ICON_CROUCH = "crouch"
        const val ICON_RELOAD = "reload"
        const val ICON_MENU = "menu"
        const val ICON_EDIT = "edit"
        const val ICON_ZOOM = "zoom"
        const val ICON_SHIELD = "shield"
        const val ICON_MOUSE_MIDDLE = "mouse_middle"
        const val ICON_MOUSE_WHEEL = "mouse_wheel"
        const val ICON_KEYBOARD = "keyboard"
        const val ICON_GAMEPAD = "gamepad"
        const val ICON_BUTTON_A = "button_a"
        const val ICON_BUTTON_B = "button_b"
        const val ICON_BUTTON_X = "button_x"
        const val ICON_BUTTON_Y = "button_y"
        const val ICON_PS_TRIANGLE = "ps_triangle"
        const val ICON_PS_CIRCLE = "ps_circle"
        const val ICON_PS_CROSS = "ps_cross"
        const val ICON_PS_SQUARE = "ps_square"
        const val ICON_TRIGGER_L = "trigger_l"
        const val ICON_TRIGGER_R = "trigger_r"
        const val ICON_BUMPER_L = "bumper_l"
        const val ICON_BUMPER_R = "bumper_r"
        const val ICON_STICK_L3 = "stick_l3"
        const val ICON_STICK_R3 = "stick_r3"
        const val ICON_ARROW_UP = "arrow_up"
        const val ICON_ARROW_DOWN = "arrow_down"
        const val ICON_ARROW_LEFT = "arrow_left"
        const val ICON_ARROW_RIGHT = "arrow_right"
        const val ICON_DPAD = "dpad"
        const val ICON_SPRINT = "sprint"
        const val ICON_INTERACT = "interact"
        const val ICON_BACKPACK = "backpack"
        const val ICON_MAP = "map"
        const val ICON_HEAL = "heal"
        const val ICON_GRENADE = "grenade"
        const val ICON_MELEE = "melee"
        const val ICON_FIRE = "fire"
        const val ICON_AIM = "aim"
        const val ICON_VOICE = "voice"
        const val ICON_CHAT = "chat"
        const val ICON_SCREENSHOT = "screenshot"
        const val ICON_HOME = "home"
        const val ICON_BACK = "back"
        const val ICON_START = "start"
        const val ICON_SELECT = "select"
        const val ICON_ROLL = "roll"

        val ALL_ICONS = listOf(
            ICON_CROSSHAIR, ICON_FIRE, ICON_AIM, ICON_JUMP, ICON_CROUCH, ICON_RELOAD,
            ICON_ROLL, ICON_SPRINT, ICON_INTERACT, ICON_BACKPACK, ICON_MAP, ICON_HEAL,
            ICON_GRENADE, ICON_MELEE, ICON_SHIELD, ICON_VOICE, ICON_CHAT, ICON_SCREENSHOT,
            ICON_MOUSE_LEFT, ICON_MOUSE_RIGHT, ICON_MOUSE_MIDDLE, ICON_MOUSE_WHEEL,
            ICON_SCROLL_UP, ICON_SCROLL_DOWN, ICON_KEYBOARD, ICON_GAMEPAD,
            ICON_BUTTON_A, ICON_BUTTON_B, ICON_BUTTON_X, ICON_BUTTON_Y,
            ICON_PS_TRIANGLE, ICON_PS_CIRCLE, ICON_PS_CROSS, ICON_PS_SQUARE,
            ICON_BUMPER_L, ICON_BUMPER_R, ICON_TRIGGER_L, ICON_TRIGGER_R, ICON_STICK_L3, ICON_STICK_R3,
            ICON_DPAD, ICON_ARROW_UP, ICON_ARROW_DOWN, ICON_ARROW_LEFT, ICON_ARROW_RIGHT,
            ICON_MENU, ICON_EDIT, ICON_ZOOM, ICON_HOME, ICON_BACK, ICON_START, ICON_SELECT
        )
    }
}
