package com.limelight.utils

import android.graphics.Typeface
import android.view.Gravity
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.limelight.R

/**
 * The one look for pop-up footer buttons: filled violet for the action, filled tonal grey
 * for Cancel / Close / Back, red for a destructive action. 44dp tall, 12dp corners, 13sp bold.
 */
object DialogButtonStyle {
    @JvmStatic
    fun primary(button: TextView) = apply(button, R.drawable.deck_menu_button_bg, R.color.crown_on_accent)

    @JvmStatic
    fun secondary(button: TextView) = apply(button, R.drawable.deck_secondary_button_bg, R.color.crown_text_primary)

    @JvmStatic
    fun danger(button: TextView) = apply(button, R.drawable.deck_danger_button_bg, R.color.crown_on_accent)

    private fun apply(button: TextView, background: Int, text: Int) {
        val context = button.context
        val density = context.resources.displayMetrics.density
        button.setBackgroundResource(background)
        // A MaterialButton's tint would cover the fill
        button.backgroundTintList = null
        button.setTextColor(ContextCompat.getColor(context, text))
        button.textSize = 13f
        button.typeface = Typeface.DEFAULT_BOLD
        button.isAllCaps = false
        button.gravity = Gravity.CENTER
        button.minHeight = (44 * density).toInt()
        button.minimumHeight = (44 * density).toInt()
        button.minWidth = (80 * density).toInt()
        button.minimumWidth = (80 * density).toInt()
        button.stateListAnimator = null
        button.elevation = 0f
        val side = (20 * density).toInt()
        button.setPaddingRelative(side, 0, side, 0)
    }
}
