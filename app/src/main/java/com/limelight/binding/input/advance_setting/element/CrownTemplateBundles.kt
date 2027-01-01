/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.element

import android.content.ContentValues
import android.content.Context
import android.view.KeyEvent
import androidx.annotation.StringRes
import com.limelight.R
import kotlin.math.roundToInt

/**
 * One-tap functional control bundles so players can populate standard Gamepad, FPS, MOBA,
 * or Desktop shortcut layouts proportionally scaled to their screen instead of placing buttons one by one.
 */
object CrownTemplateBundles {

    enum class BundleType(@StringRes val labelRes: Int, @StringRes val shortRes: Int) {
        GAMEPAD(R.string.crown_bundle_gamepad, R.string.deck_set_gamepad),
        FPS(R.string.crown_bundle_fps, R.string.deck_set_fps),
        MOBA(R.string.crown_bundle_moba, R.string.deck_set_moba),
        DESKTOP(R.string.crown_bundle_desktop, R.string.deck_set_desktop)
    }

    fun applyBundle(
        type: BundleType,
        context: Context,
        screenWidth: Int,
        screenHeight: Int,
        density: Float,
        insertElement: (ContentValues) -> Element
    ): List<Element> {
        if (screenWidth < 50 || screenHeight < 50) return emptyList()
        val w = screenWidth
        val h = screenHeight
        val isPortrait = CrownLayoutSlot.isPortraitCanvas(w, h)
        val portraitZone = if (isPortrait) CrownLayoutSlot.portraitControlZone(w, h, density = density) else null
        val realDensity = com.limelight.ui.UiScale.realDensity(context)
        val portraitGamepad = if (portraitZone != null) {
            CrownLayoutSlot.portraitGamepadPlacements(portraitZone, density, realDensity)
        } else {
            emptyMap()
        }
        val scale = if (isPortrait) {
            minOf(density, w / 420f, h / 640f)
        } else {
            minOf(density, w / 640f, h / 360f)
        }
        val created = ArrayList<Element>()

        fun dpPx(dp: Int): Int = (dp * scale).roundToInt().coerceAtLeast(1)

        fun mapX(cxRatio: Float): Int = if (portraitZone != null) {
            (portraitZone.left + portraitZone.width * cxRatio).roundToInt()
        } else {
            (w * cxRatio).roundToInt()
        }

        fun mapY(cyRatio: Float): Int = if (portraitZone != null) {
            (portraitZone.top + portraitZone.height * cyRatio).roundToInt()
        } else {
            (h * cyRatio).roundToInt()
        }

        fun clampX(cx: Int, elW: Int): Int {
            val padding = minOf(dpPx(8), (w - elW) / 2)
            return cx.coerceIn(elW / 2 + padding, w - (elW + 1) / 2 - padding)
        }

        fun clampY(cy: Int, elH: Int): Int {
            val padding = minOf(dpPx(8), (h - elH) / 2)
            return cy.coerceIn(elH / 2 + padding, h - (elH + 1) / 2 - padding)
        }

        fun addCombine(
            label: String,
            keys: List<String>,
            cxRatio: Float,
            cyRatio: Float,
            widthDp: Int = 74,
            heightDp: Int = 38
        ) {
            val cv = DigitalCombineButton.getInitialInfo()
            CrownMaterialTheme.FROSTED_GLASS.applyColorsToContentValues(cv)
            cv.put(Element.COLUMN_STRING_ELEMENT_TEXT, label)
            cv.put(Element.COLUMN_STRING_ELEMENT_VALUE, keys.getOrNull(0) ?: "null")
            cv.put(Element.COLUMN_STRING_ELEMENT_UP_VALUE, keys.getOrNull(1) ?: "null")
            cv.put(Element.COLUMN_STRING_ELEMENT_DOWN_VALUE, keys.getOrNull(2) ?: "null")
            cv.put(Element.COLUMN_STRING_ELEMENT_LEFT_VALUE, keys.getOrNull(3) ?: "null")
            cv.put(Element.COLUMN_STRING_ELEMENT_RIGHT_VALUE, keys.getOrNull(4) ?: "null")
            val bw = dpPx(widthDp)
            val bh = dpPx(heightDp)
            cv.put(Element.COLUMN_INT_ELEMENT_WIDTH, bw)
            cv.put(Element.COLUMN_INT_ELEMENT_HEIGHT, bh)
            cv.put(Element.COLUMN_INT_ELEMENT_RADIUS, minOf(dpPx(10), minOf(bw, bh) / 2))
            cv.put(Element.COLUMN_INT_ELEMENT_CENTRAL_X, clampX(mapX(cxRatio), bw))
            cv.put(Element.COLUMN_INT_ELEMENT_CENTRAL_Y, clampY(mapY(cyRatio), bh))
            created.add(insertElement(cv))
        }

        fun addButton(
            label: String,
            valueTag: String,
            cxRatio: Float,
            cyRatio: Float,
            sizeDp: Int,
            widthDp: Int = sizeDp,
            heightDp: Int = sizeDp,
            roundPill: Boolean = true
        ) {
            val cv = DigitalCommonButton.getInitialInfo()
            CrownMaterialTheme.FROSTED_GLASS.applyColorsToContentValues(cv)
            val preset = portraitGamepad[valueTag]
            val bw = preset?.w ?: dpPx(widthDp)
            val bh = preset?.h ?: dpPx(heightDp)
            cv.put(Element.COLUMN_STRING_ELEMENT_TEXT, label)
            cv.put(Element.COLUMN_STRING_ELEMENT_VALUE, valueTag)
            cv.put(Element.COLUMN_INT_ELEMENT_WIDTH, bw)
            cv.put(Element.COLUMN_INT_ELEMENT_HEIGHT, bh)
            val maxRadius = minOf(bw, bh) / 2
            cv.put(
                Element.COLUMN_INT_ELEMENT_RADIUS,
                preset?.radius ?: if (roundPill) maxRadius else minOf(dpPx(10), maxRadius)
            )
            cv.put(Element.COLUMN_INT_ELEMENT_CENTRAL_X, clampX(preset?.cx ?: mapX(cxRatio), bw))
            cv.put(Element.COLUMN_INT_ELEMENT_CENTRAL_Y, clampY(preset?.cy ?: mapY(cyRatio), bh))
            created.add(insertElement(cv))
        }

        when (type) {
            BundleType.GAMEPAD -> {
                val lsPreset = portraitGamepad["LS"]
                val lsSize = lsPreset?.w ?: dpPx(112)
                val ls = AnalogStick.getInitialInfo()
                CrownMaterialTheme.FROSTED_GLASS.applyColorsToContentValues(ls)
                ls.put(Element.COLUMN_STRING_ELEMENT_VALUE, "LS")
                ls.put(Element.COLUMN_STRING_ELEMENT_MIDDLE_VALUE, "g64")
                ls.put(Element.COLUMN_INT_ELEMENT_WIDTH, lsSize)
                ls.put(Element.COLUMN_INT_ELEMENT_HEIGHT, lsSize)
                ls.put(Element.COLUMN_INT_ELEMENT_RADIUS, lsSize / 2)
                ls.put(Element.COLUMN_INT_ELEMENT_CENTRAL_X, clampX(lsPreset?.cx ?: mapX(0.16f), lsSize))
                ls.put(Element.COLUMN_INT_ELEMENT_CENTRAL_Y, clampY(lsPreset?.cy ?: mapY(0.68f), lsSize))
                created.add(insertElement(ls))

                val rsPreset = portraitGamepad["RS"]
                val rsSize = rsPreset?.w ?: dpPx(112)
                val rs = AnalogStick.getInitialInfo()
                CrownMaterialTheme.FROSTED_GLASS.applyColorsToContentValues(rs)
                rs.put(Element.COLUMN_STRING_ELEMENT_VALUE, "RS")
                rs.put(Element.COLUMN_STRING_ELEMENT_MIDDLE_VALUE, "g128")
                rs.put(Element.COLUMN_INT_ELEMENT_WIDTH, rsSize)
                rs.put(Element.COLUMN_INT_ELEMENT_HEIGHT, rsSize)
                rs.put(Element.COLUMN_INT_ELEMENT_RADIUS, rsSize / 2)
                rs.put(Element.COLUMN_INT_ELEMENT_CENTRAL_X, clampX(rsPreset?.cx ?: mapX(0.84f), rsSize))
                rs.put(Element.COLUMN_INT_ELEMENT_CENTRAL_Y, clampY(rsPreset?.cy ?: mapY(0.38f), rsSize))
                created.add(insertElement(rs))

                val dpadPreset = portraitGamepad["DPAD"]
                val dpadSize = dpadPreset?.w ?: dpPx(96)
                val dpad = DigitalPad.getInitialInfo()
                CrownMaterialTheme.FROSTED_GLASS.applyColorsToContentValues(dpad)
                dpad.put(Element.COLUMN_STRING_ELEMENT_UP_VALUE, "g1")
                dpad.put(Element.COLUMN_STRING_ELEMENT_DOWN_VALUE, "g2")
                dpad.put(Element.COLUMN_STRING_ELEMENT_LEFT_VALUE, "g4")
                dpad.put(Element.COLUMN_STRING_ELEMENT_RIGHT_VALUE, "g8")
                dpad.put(Element.COLUMN_INT_ELEMENT_WIDTH, dpadSize)
                dpad.put(Element.COLUMN_INT_ELEMENT_HEIGHT, dpadSize)
                dpad.put(Element.COLUMN_INT_ELEMENT_CENTRAL_X, clampX(dpadPreset?.cx ?: mapX(0.16f), dpadSize))
                dpad.put(Element.COLUMN_INT_ELEMENT_CENTRAL_Y, clampY(dpadPreset?.cy ?: mapY(0.34f), dpadSize))
                created.add(insertElement(dpad))

                val faceOffsetX = 0.055f
                val faceOffsetY = 0.105f
                addButton("A", "g4096", 0.85f, 0.68f + faceOffsetY, 48)
                addButton("B", "g8192", 0.85f + faceOffsetX, 0.68f, 48)
                addButton("X", "g16384", 0.85f - faceOffsetX, 0.68f, 48)
                addButton("Y", "g32768", 0.85f, 0.68f - faceOffsetY, 48)

                addButton("LB", "g256", 0.12f, 0.14f, 44, widthDp = 64, heightDp = 38, roundPill = false)
                addButton("LT", "lt", 0.22f, 0.14f, 44, widthDp = 64, heightDp = 38, roundPill = false)
                addButton("RT", "rt", 0.78f, 0.14f, 44, widthDp = 64, heightDp = 38, roundPill = false)
                addButton("RB", "g512", 0.88f, 0.14f, 44, widthDp = 64, heightDp = 38, roundPill = false)

                addButton("BACK", "g32", 0.43f, 0.11f, 36, widthDp = 58, heightDp = 32)
                addButton("START", "g16", 0.57f, 0.11f, 36, widthDp = 58, heightDp = 32)
            }

            BundleType.FPS -> {
                val stickSize = dpPx(112)
                val wasd = AnalogStick.getInitialInfo(digital = true)
                CrownMaterialTheme.FROSTED_GLASS.applyColorsToContentValues(wasd)
                wasd.put(Element.COLUMN_STRING_ELEMENT_UP_VALUE, "k${KeyEvent.KEYCODE_W}")
                wasd.put(Element.COLUMN_STRING_ELEMENT_DOWN_VALUE, "k${KeyEvent.KEYCODE_S}")
                wasd.put(Element.COLUMN_STRING_ELEMENT_LEFT_VALUE, "k${KeyEvent.KEYCODE_A}")
                wasd.put(Element.COLUMN_STRING_ELEMENT_RIGHT_VALUE, "k${KeyEvent.KEYCODE_D}")
                wasd.put(Element.COLUMN_STRING_ELEMENT_MIDDLE_VALUE, "k${KeyEvent.KEYCODE_SHIFT_LEFT}")
                wasd.put(Element.COLUMN_INT_ELEMENT_WIDTH, stickSize)
                wasd.put(Element.COLUMN_INT_ELEMENT_HEIGHT, stickSize)
                wasd.put(Element.COLUMN_INT_ELEMENT_RADIUS, stickSize / 2)
                wasd.put(Element.COLUMN_INT_ELEMENT_CENTRAL_X, clampX(mapX(0.15f), stickSize))
                wasd.put(Element.COLUMN_INT_ELEMENT_CENTRAL_Y, clampY(mapY(0.68f), stickSize))
                created.add(insertElement(wasd))

                val fire = DigitalMovableButton.getInitialInfo()
                CrownMaterialTheme.FROSTED_GLASS.applyColorsToContentValues(fire)
                val fireSize = dpPx(60)
                fire.put(Element.COLUMN_STRING_ELEMENT_TEXT, "FIRE")
                fire.put(Element.COLUMN_STRING_ELEMENT_VALUE, "m1")
                fire.put(Element.COLUMN_INT_ELEMENT_MODE, 1)
                fire.put(Element.COLUMN_INT_ELEMENT_WIDTH, fireSize)
                fire.put(Element.COLUMN_INT_ELEMENT_HEIGHT, fireSize)
                fire.put(Element.COLUMN_INT_ELEMENT_RADIUS, fireSize / 2)
                fire.put(Element.COLUMN_INT_ELEMENT_CENTRAL_X, clampX(mapX(0.85f), fireSize))
                fire.put(Element.COLUMN_INT_ELEMENT_CENTRAL_Y, clampY(mapY(0.64f), fireSize))
                created.add(insertElement(fire))

                addButton("AIM", "m3", 0.75f, 0.48f, 50)
                addButton("JUMP", "k${KeyEvent.KEYCODE_SPACE}", 0.88f, 0.42f, 48)
                addButton("R", "k${KeyEvent.KEYCODE_R}", 0.74f, 0.74f, 46)
                addButton("C", "k${KeyEvent.KEYCODE_C}", 0.85f, 0.83f, 46)
                addButton("F", "k${KeyEvent.KEYCODE_F}", 0.65f, 0.62f, 44)
                addButton("SHIFT", "k${KeyEvent.KEYCODE_SHIFT_LEFT}", 0.15f, 0.34f, 48, widthDp = 62, heightDp = 42, roundPill = false)
                addButton("TAB", "k${KeyEvent.KEYCODE_TAB}", 0.43f, 0.10f, 36, widthDp = 56, heightDp = 32)
                addButton("ESC", "k${KeyEvent.KEYCODE_ESCAPE}", 0.57f, 0.10f, 36, widthDp = 56, heightDp = 32)
            }

            BundleType.MOBA -> {
                val lsSize = dpPx(110)
                val ls = AnalogStick.getInitialInfo()
                CrownMaterialTheme.FROSTED_GLASS.applyColorsToContentValues(ls)
                ls.put(Element.COLUMN_INT_ELEMENT_WIDTH, lsSize)
                ls.put(Element.COLUMN_INT_ELEMENT_HEIGHT, lsSize)
                ls.put(Element.COLUMN_INT_ELEMENT_RADIUS, lsSize / 2)
                ls.put(Element.COLUMN_INT_ELEMENT_MODE, 1)
                ls.put(Element.COLUMN_INT_ELEMENT_CENTRAL_X, clampX(mapX(0.15f), lsSize))
                ls.put(Element.COLUMN_INT_ELEMENT_CENTRAL_Y, clampY(mapY(0.70f), lsSize))
                created.add(insertElement(ls))

                addButton("SUM", "k${KeyEvent.KEYCODE_D}", 0.68f, 0.60f, 46)
                addButton("FLS", "k${KeyEvent.KEYCODE_F}", 0.60f, 0.40f, 46)
                addButton("ATK", "m3", 0.87f, 0.75f, 62)
                addButton("Q", "k${KeyEvent.KEYCODE_Q}", 0.75f, 0.76f, 48)
                addButton("W", "k${KeyEvent.KEYCODE_W}", 0.77f, 0.56f, 48)
                addButton("E", "k${KeyEvent.KEYCODE_E}", 0.85f, 0.43f, 48)
                addButton("R", "k${KeyEvent.KEYCODE_R}", 0.90f, 0.27f, 50)
                addButton("B", "k${KeyEvent.KEYCODE_B}", 0.66f, 0.82f, 42)
                addButton("TAB", "k${KeyEvent.KEYCODE_TAB}", 0.12f, 0.14f, 36, widthDp = 56, heightDp = 34)
            }

            BundleType.DESKTOP -> {
                addButton("LMB", "m1", 0.82f, 0.74f, 52, widthDp = 64, heightDp = 48, roundPill = false)
                addButton("RMB", "m3", 0.91f, 0.74f, 52, widthDp = 64, heightDp = 48, roundPill = false)
                addButton("↑", "SU", 0.91f, 0.56f, 44)
                addButton("↓", "SD", 0.91f, 0.88f, 44)
                addButton("ESC", "k${KeyEvent.KEYCODE_ESCAPE}", 0.10f, 0.14f, 40, widthDp = 58, heightDp = 36, roundPill = false)
                addButton("TAB", "k${KeyEvent.KEYCODE_TAB}", 0.19f, 0.14f, 40, widthDp = 58, heightDp = 36, roundPill = false)
                addButton("ENTER", "k${KeyEvent.KEYCODE_ENTER}", 0.86f, 0.40f, 44, widthDp = 74, heightDp = 42, roundPill = false)
                addButton("DEL", "k${KeyEvent.KEYCODE_DEL}", 0.75f, 0.40f, 44, widthDp = 62, heightDp = 42, roundPill = false)
                addButton("KEY", "PKS", 0.10f, 0.28f, 40, widthDp = 58, heightDp = 36, roundPill = false)
                addCombine(
                    "Ctrl+C",
                    listOf("k${KeyEvent.KEYCODE_CTRL_LEFT}", "k${KeyEvent.KEYCODE_C}"),
                    0.38f, 0.30f
                )
                addCombine(
                    "Ctrl+V",
                    listOf("k${KeyEvent.KEYCODE_CTRL_LEFT}", "k${KeyEvent.KEYCODE_V}"),
                    0.38f, 0.44f
                )
                addCombine(
                    "Alt+Tab",
                    listOf("k${KeyEvent.KEYCODE_ALT_LEFT}", "k${KeyEvent.KEYCODE_TAB}"),
                    0.38f, 0.58f
                )

                val perf = SimplifyPerformance.getInitialInfo(context)
                val pw = dpPx(140)
                val ph = dpPx(28)
                perf.put(Element.COLUMN_INT_ELEMENT_WIDTH, pw)
                perf.put(Element.COLUMN_INT_ELEMENT_HEIGHT, ph)
                perf.put(Element.COLUMN_INT_ELEMENT_CENTRAL_X, clampX((w * 0.50f).roundToInt(), pw))
                val perfY = if (isPortrait) (ph / 2 + dpPx(8)) else (h * 0.10f).roundToInt()
                perf.put(Element.COLUMN_INT_ELEMENT_CENTRAL_Y, clampY(perfY, ph))
                created.add(insertElement(perf))
            }
        }
        return created
    }
}
