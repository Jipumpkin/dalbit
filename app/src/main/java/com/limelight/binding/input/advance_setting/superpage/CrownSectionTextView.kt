/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.superpage

import android.content.Context
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import com.limelight.R

/** Section label with a consistently sized, text-colored decorative icon. */
class CrownSectionTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.textViewStyle
) : AppCompatTextView(context, attrs, defStyleAttr) {
    init {
        val attributes = context.obtainStyledAttributes(attrs, R.styleable.CrownSectionTextView, defStyleAttr, 0)
        val iconRes = attributes.getResourceId(R.styleable.CrownSectionTextView_crownSectionIcon, 0)
        attributes.recycle()
        setIcon(iconRes)
    }

    fun setIcon(iconRes: Int) {
        if (iconRes != 0) {
            ContextCompat.getDrawable(context, iconRes)?.mutate()?.let { icon ->
                val drawable = DrawableCompat.wrap(icon)
                val size = (14f * resources.displayMetrics.density + 0.5f).toInt()
                drawable.setBounds(0, 0, size, size)
                DrawableCompat.setTintList(drawable, textColors)
                setCompoundDrawablesRelative(drawable, null, null, null)
                compoundDrawablePadding = (6f * resources.displayMetrics.density + 0.5f).toInt()
            }
        }
    }
}
