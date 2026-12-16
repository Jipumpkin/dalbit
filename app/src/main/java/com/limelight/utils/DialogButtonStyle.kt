package com.limelight.utils

import android.graphics.Typeface
import android.view.Gravity
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.limelight.R

/**
 * The one look for pop-up footer buttons: filled accent for the action, text only (no fill)
 * for Cancel / Close / Back, red for a destructive action. 44dp tall, 12dp corners, 13sp bold.
 */
object DialogButtonStyle {
    @JvmStatic
    fun primary(button: TextView) = apply(button, R.drawable.deck_menu_button_bg, R.color.crown_on_accent)

    @JvmStatic
    fun secondary(button: TextView) = apply(button, R.drawable.deck_secondary_button_bg, R.color.crown_text_primary)

    @JvmStatic
    fun danger(button: TextView) = apply(button, R.drawable.deck_danger_button_bg, R.color.crown_on_accent)

    /**
     * Restyles a shown AlertDialog's buttons in code, so they look the same whatever button class
     * the theme inflated. They keep the 8dp bottom inset of the dialog styles; the label is centred
     * in the visible 44dp shape. With [keepPositive], the caller styles the positive button itself.
     */
    @JvmStatic
    @JvmOverloads
    fun restyle(dialog: android.app.Dialog, danger: Boolean = false, keepPositive: Boolean = false) {
        fun find(id: Int): TextView? = when (dialog) {
            is android.app.AlertDialog -> dialog.getButton(id)
            is androidx.appcompat.app.AlertDialog -> dialog.getButton(id)
            else -> null
        }
        val positive = find(android.content.DialogInterface.BUTTON_POSITIVE)
        if (positive != null && !keepPositive) {
            applyInset(positive, if (danger) R.drawable.deck_dialog_danger_button_bg
                else R.drawable.deck_dialog_primary_button_bg, R.color.crown_on_accent)
        }
        for (id in intArrayOf(android.content.DialogInterface.BUTTON_NEGATIVE, android.content.DialogInterface.BUTTON_NEUTRAL)) {
            find(id)?.let { applyInset(it, R.drawable.deck_dialog_text_button_bg, R.color.crown_text_primary) }
        }
    }

    private fun applyInset(button: TextView, background: Int, text: Int) {
        apply(button, background, text)
        val density = button.resources.displayMetrics.density
        button.minHeight = (52 * density).toInt()
        button.minimumHeight = (52 * density).toInt()
        val side = (20 * density).toInt()
        button.setPaddingRelative(side, 0, side, (8 * density).toInt())
        (button.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.marginStart = (8 * density).toInt()
            lp.topMargin = 0
            lp.bottomMargin = 0
            button.layoutParams = lp
        }
    }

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
