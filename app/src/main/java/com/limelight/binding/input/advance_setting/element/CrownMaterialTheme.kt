/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.element

import android.content.ContentValues
import kotlin.math.roundToInt

/**
 * The colours the buttons had in the themes there were before the glass. New buttons are still saved with those of
 * [FROSTED_GLASS], as the columns are there and older versions read them, and by them a button from back then shows
 * how visible it was ([shownBefore]).
 */
enum class CrownMaterialTheme(
    val id: String,
    val defaultNormalColor: Int,
    val defaultPressedColor: Int,
    val defaultBackgroundColor: Int,
    val defaultNormalTextColor: Int,
    val defaultPressedTextColor: Int
) {
    FROSTED_GLASS("frosted_glass", 0xCC9AA6B8.toInt(), 0xFF64B5F6.toInt(), 0x3C111622, 0xF2FFFFFF.toInt(), 0xFFFFFFFF.toInt()),
    STEALTH_OUTLINE("stealth_outline", 0x70DCE3EC.toInt(), 0xEEFFFFFF.toInt(), 0x100B0F17, 0xC8F0F4FA.toInt(), 0xFFFFFFFF.toInt()),
    CYBER_GLOW("cyber_glow", 0xD94CE8FF.toInt(), 0xFFFF6B9D.toInt(), 0x52090D16, 0xF5EBF8FF.toInt(), 0xFFFFFFFF.toInt()),
    TACTILE_CAP("tactile_cap", 0xE6CFD6E2.toInt(), 0xFFFFB74D.toInt(), 0x8A1B202C.toInt(), 0xFFF7F8FA.toInt(), 0xFFFFFFFF.toInt()),
    DARK("dark", 0x4DFFFFFF, 0xE6FFFFFF.toInt(), 0x99000000.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt()),
    VIOLET("violet", 0xFF9D86FF.toInt(), 0xFFD2C6FF.toInt(), 0x807C5CFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt());

    fun applyColorsToContentValues(values: ContentValues) {
        values.put(Element.COLUMN_INT_ELEMENT_NORMAL_COLOR, defaultNormalColor)
        values.put(Element.COLUMN_INT_ELEMENT_PRESSED_COLOR, defaultPressedColor)
        values.put(Element.COLUMN_INT_ELEMENT_BACKGROUND_COLOR, defaultBackgroundColor)
        values.put(Element.COLUMN_INT_ELEMENT_NORMAL_TEXT_COLOR, defaultNormalTextColor)
        values.put(Element.COLUMN_INT_ELEMENT_PRESSED_TEXT_COLOR, defaultPressedTextColor)
    }

    companion object {
        /** What buttons had that were never given a theme. */
        private const val PLAIN = 0xF0888888.toInt()
        private const val PLAIN_GROUND = 0x48000000
        internal const val INFO_TEXT = 0xB3FFFFFF.toInt()
        internal const val INFO_GROUND = 0xB8111622.toInt()

        @JvmStatic
        fun fromId(id: String?): CrownMaterialTheme = values().firstOrNull { it.id == id } ?: FROSTED_GLASS

        /** How visible a button from before the glass was at rest, 0..100: its colours against those it began with. */
        internal fun shownBefore(saved: Map<String, Any?>, preset: String?, icon: String?): Int {
            fun color(column: String): Int? = (saved[column] as? Number)?.toInt()
            val type = (saved[Element.COLUMN_INT_ELEMENT_TYPE] as? Number)?.toInt()
            val border = color(Element.COLUMN_INT_ELEMENT_NORMAL_COLOR) ?: return 100
            val ground = color(Element.COLUMN_INT_ELEMENT_BACKGROUND_COLOR) ?: 0
            if (type == Element.ELEMENT_TYPE_SIMPLIFY_PERFORMANCE) {
                return percent(intArrayOf(border, ground), intArrayOf(INFO_TEXT, INFO_GROUND))
            }
            val theme = preset?.let(::fromId)
            val now = arrayListOf(border, ground)
            val full = arrayListOf(theme?.defaultNormalColor ?: PLAIN, theme?.defaultBackgroundColor ?: PLAIN_GROUND)
            // The other kinds write in a color of their own, or not at all
            val writes = type != null && type <= Element.ELEMENT_TYPE_GROUP_BUTTON
            val label = (saved[Element.COLUMN_STRING_ELEMENT_TEXT] as? String).orEmpty()
            val value = saved[Element.COLUMN_STRING_ELEMENT_VALUE] as? String
            if (writes && (label.isNotEmpty() || icon != null || CrownSurfaceRenderer.inferIconFromTag(value, label) != null)) {
                now += color(Element.COLUMN_INT_ELEMENT_NORMAL_TEXT_COLOR) ?: border
                full += theme?.defaultNormalTextColor ?: PLAIN
            }
            return percent(now.toIntArray(), full.toIntArray())
        }

        private fun percent(saved: IntArray, full: IntArray) = (DeckGlass.opacityFrom(saved, full) * 100).roundToInt()
    }
}
