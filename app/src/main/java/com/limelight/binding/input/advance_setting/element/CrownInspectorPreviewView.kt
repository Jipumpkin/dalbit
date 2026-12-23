/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.element

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.View

/**
 * A small live snapshot of the element being edited. It reuses the element's
 * own renderer so the Inspector preview stays in sync with the stream canvas.
 * The host card draws the dark canvas; this view only places the element.
 */
class CrownInspectorPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private var element: Element? = null

    fun bind(value: Element?) {
        element = value
        invalidate()
    }

    // Whenever the element is drawn anew, so is this
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        element?.mirror = this
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        if (element?.mirror === this) element?.mirror = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val inset = 6f * density

        val value = element ?: return
        // Its size once it was laid out, by which it draws itself
        val sourceWidth = value.width.coerceAtLeast(1)
        val sourceHeight = value.height.coerceAtLeast(1)
        val targetWidth = (width - inset * 2f).coerceAtLeast(1f)
        val targetHeight = (height - inset * 2f).coerceAtLeast(1f)
        val scale = minOf(targetWidth / sourceWidth, targetHeight / sourceHeight)
        val left = (width - sourceWidth * scale) / 2f
        val top = (height - sourceHeight * scale) / 2f

        canvas.save()
        canvas.clipRect(inset, inset, width - inset, height - inset)
        canvas.translate(left, top)
        canvas.scale(scale, scale)
        value.onElementDraw(canvas)
        canvas.restore()
    }
}
