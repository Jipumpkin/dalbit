/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.element

import android.content.ContentValues
import android.content.Context
import androidx.annotation.StringRes
import com.google.gson.Gson
import com.limelight.R

/**
 * One-tap functional control bundles so players can populate the standard Gamepad layout
 * adapted to each device form factor and kept strictly inside safe display insets.
 */
object CrownTemplateBundles {

    enum class BundleType(@StringRes val labelRes: Int, @StringRes val shortRes: Int) {
        GAMEPAD(R.string.crown_bundle_gamepad, R.string.deck_set_gamepad)
    }

    fun applyBundle(
        type: BundleType,
        context: Context,
        screenWidth: Int,
        screenHeight: Int,
        density: Float,
        safeInsets: CrownBundleLayout.SafeInsets = CrownBundleLayout.SafeInsets(),
        insertElement: (ContentValues) -> Element
    ): List<Element> {
        if (screenWidth < 50 || screenHeight < 50) return emptyList()
        val w = screenWidth
        val h = screenHeight
        val realDensity = com.limelight.ui.UiScale.realDensity(context)
        val profile = CrownBundleLayout.classifyPlatform(w, h, realDensity)
        val placements = CrownBundleLayout.gamepadPlacements(w, h, realDensity, safeInsets)
        if (placements.isEmpty()) return emptyList()

        // Pre-populate the portrait slot when applying a tablet/foldable bundle in landscape
        // so rotating to portrait keeps all 13 elements cleanly arranged with no overlap.
        val portraitPlacements = if (
            profile == CrownBundleLayout.PlatformProfile.LARGE_TABLET_LANDSCAPE ||
            profile == CrownBundleLayout.PlatformProfile.COMPACT_TABLET_LANDSCAPE
        ) {
            val sideInset = maxOf(safeInsets.left, safeInsets.right, safeInsets.bottom)
            CrownBundleLayout.gamepadPlacements(
                canvasW = h,
                canvasH = w,
                realDensity = realDensity,
                safeInsets = CrownBundleLayout.SafeInsets(
                    left = sideInset,
                    top = safeInsets.top,
                    right = sideInset,
                    bottom = safeInsets.bottom,
                )
            )
        } else {
            emptyMap()
        }

        val created = ArrayList<Element>()
        val gson = Gson()

        fun attachPortraitSlot(extras: LinkedHashMap<String, Any>, key: String) {
            val p = portraitPlacements[key] ?: return
            extras[CrownLayoutSlot.EXTRA_PORTRAIT_LAYOUT] = CrownLayoutSlot.writeSlot(
                refW = h,
                refH = w,
                cx = p.cx,
                cy = p.cy,
                w = p.w,
                h = p.h,
                radius = p.radius,
            )
        }

        fun addGamepadButton(
            valueTag: String,
            aspectLock: Boolean = false
        ) {
            val placement = placements.getValue(valueTag)
            val cv = DigitalCommonButton.getInitialInfo()
            CrownMaterialTheme.FROSTED_GLASS.applyColorsToContentValues(cv)
            val maxRadius = minOf(placement.w, placement.h) / 2
            val r = (placement.radius ?: maxRadius).coerceIn(1, maxRadius)
            val extras = LinkedHashMap<String, Any>()
            extras[Element.CROWN_EXTRA_GLASS_OPACITY] = 100
            extras[Element.CROWN_EXTRA_CONTENT_MODE] = Element.CROWN_CONTENT_MODE_ICON
            if (aspectLock) extras[Element.CROWN_EXTRA_ASPECT_LOCK] = true
            attachPortraitSlot(extras, valueTag)
            cv.put(Element.COLUMN_STRING_ELEMENT_TEXT, "")
            cv.put(Element.COLUMN_STRING_ELEMENT_VALUE, valueTag)
            cv.put(Element.COLUMN_INT_ELEMENT_WIDTH, placement.w)
            cv.put(Element.COLUMN_INT_ELEMENT_HEIGHT, placement.h)
            cv.put(Element.COLUMN_INT_ELEMENT_RADIUS, r)
            cv.put(Element.COLUMN_INT_ELEMENT_CENTRAL_X, placement.cx)
            cv.put(Element.COLUMN_INT_ELEMENT_CENTRAL_Y, placement.cy)
            cv.put(Element.COLUMN_STRING_EXTRA_ATTRIBUTES, gson.toJson(extras))
            created.add(insertElement(cv))
        }

        when (type) {
            BundleType.GAMEPAD -> {
                // D-pad
                val dpadP = placements.getValue(CrownBundleLayout.KEY_DPAD)
                val dpad = DigitalPad.getInitialInfo()
                CrownMaterialTheme.FROSTED_GLASS.applyColorsToContentValues(dpad)
                dpad.put(Element.COLUMN_STRING_ELEMENT_UP_VALUE, "g1")
                dpad.put(Element.COLUMN_STRING_ELEMENT_DOWN_VALUE, "g2")
                dpad.put(Element.COLUMN_STRING_ELEMENT_LEFT_VALUE, "g4")
                dpad.put(Element.COLUMN_STRING_ELEMENT_RIGHT_VALUE, "g8")
                dpad.put(Element.COLUMN_INT_ELEMENT_WIDTH, dpadP.w)
                dpad.put(Element.COLUMN_INT_ELEMENT_HEIGHT, dpadP.h)
                dpad.put(Element.COLUMN_INT_ELEMENT_CENTRAL_X, dpadP.cx)
                dpad.put(Element.COLUMN_INT_ELEMENT_CENTRAL_Y, dpadP.cy)
                val dpadExtras = LinkedHashMap<String, Any>()
                dpadExtras[Element.CROWN_EXTRA_GLASS_OPACITY] = 100
                attachPortraitSlot(dpadExtras, CrownBundleLayout.KEY_DPAD)
                dpad.put(Element.COLUMN_STRING_EXTRA_ATTRIBUTES, gson.toJson(dpadExtras))
                created.add(insertElement(dpad))

                // Face buttons (A, B, X, Y)
                addGamepadButton(CrownBundleLayout.KEY_A, aspectLock = true)
                addGamepadButton(CrownBundleLayout.KEY_B, aspectLock = true)
                addGamepadButton(CrownBundleLayout.KEY_X, aspectLock = true)
                addGamepadButton(CrownBundleLayout.KEY_Y, aspectLock = true)

                // Bumpers & triggers (LB, LT, RT, RB)
                addGamepadButton(CrownBundleLayout.KEY_LB)
                addGamepadButton(CrownBundleLayout.KEY_LT)
                addGamepadButton(CrownBundleLayout.KEY_RT)
                addGamepadButton(CrownBundleLayout.KEY_RB)

                // Back & Start
                addGamepadButton(CrownBundleLayout.KEY_BACK)
                addGamepadButton(CrownBundleLayout.KEY_START)

                // Left hidden analog stick (follow finger, ground visible 100%, L3 click)
                val lsP = placements.getValue(CrownBundleLayout.KEY_LS)
                val lsMaxR = minOf(lsP.w, lsP.h) / 2
                val lsR = (lsP.radius ?: 150).coerceIn(10, lsMaxR)
                val ls = InvisibleAnalogStick.getInitialInfo()
                CrownMaterialTheme.FROSTED_GLASS.applyColorsToContentValues(ls)
                ls.put(Element.COLUMN_STRING_ELEMENT_VALUE, "LS")
                ls.put(Element.COLUMN_STRING_ELEMENT_MIDDLE_VALUE, "g64")
                ls.put(Element.COLUMN_INT_ELEMENT_SENSE, 30)
                ls.put(Element.COLUMN_INT_ELEMENT_LAYER, 45)
                ls.put(Element.COLUMN_INT_ELEMENT_WIDTH, lsP.w)
                ls.put(Element.COLUMN_INT_ELEMENT_HEIGHT, lsP.h)
                ls.put(Element.COLUMN_INT_ELEMENT_RADIUS, lsR)
                ls.put(Element.COLUMN_INT_ELEMENT_CENTRAL_X, lsP.cx)
                ls.put(Element.COLUMN_INT_ELEMENT_CENTRAL_Y, lsP.cy)
                ls.put(Element.COLUMN_INT_ELEMENT_BACKGROUND_COLOR, CrownMaterialTheme.FROSTED_GLASS.defaultBackgroundColor)
                val lsExtras = LinkedHashMap<String, Any>()
                lsExtras[Element.CROWN_EXTRA_GLASS_OPACITY] = 100
                lsExtras[Element.CROWN_EXTRA_STICK_INPUT_MODE] = DynamicStickLogic.INPUT_MODE_ANALOG
                lsExtras[Element.CROWN_EXTRA_ASPECT_LOCK] = false
                lsExtras[Element.CROWN_EXTRA_STICK_FOLLOW] = true
                lsExtras[Element.CROWN_EXTRA_GROUND_OPACITY] = 100
                lsExtras[Element.CROWN_EXTRA_STICK_FOLLOW_GAIN] = DynamicStickLogic.DEFAULT_FOLLOW_GAIN_PERCENT
                lsExtras[Element.CROWN_EXTRA_STICK_FOLLOW_AT] = DynamicStickLogic.DEFAULT_FOLLOW_AT_PERCENT
                attachPortraitSlot(lsExtras, CrownBundleLayout.KEY_LS)
                ls.put(Element.COLUMN_STRING_EXTRA_ATTRIBUTES, gson.toJson(lsExtras))
                created.add(insertElement(ls))

                // Right-stick virtual trackpad (R3 tap click)
                val rsP = placements.getValue(CrownBundleLayout.KEY_RS)
                val rsMaxR = minOf(rsP.w, rsP.h) / 2
                val rsR = (rsP.radius ?: 34).coerceIn(1, rsMaxR)
                val rs = DigitalMovableButton.getInitialInfo(
                    DigitalMovableButton.MODE_TRACKPAD,
                    DigitalMovableButton.OUTPUT_RIGHT_STICK
                )
                CrownMaterialTheme.FROSTED_GLASS.applyColorsToContentValues(rs)
                rs.put(Element.COLUMN_STRING_ELEMENT_TEXT, "")
                rs.put(Element.COLUMN_STRING_ELEMENT_VALUE, "g128")
                rs.put(Element.COLUMN_INT_ELEMENT_SENSE, 100)
                rs.put(Element.COLUMN_INT_ELEMENT_LAYER, 50)
                rs.put(Element.COLUMN_INT_ELEMENT_WIDTH, rsP.w)
                rs.put(Element.COLUMN_INT_ELEMENT_HEIGHT, rsP.h)
                rs.put(Element.COLUMN_INT_ELEMENT_RADIUS, rsR)
                rs.put(Element.COLUMN_INT_ELEMENT_CENTRAL_X, rsP.cx)
                rs.put(Element.COLUMN_INT_ELEMENT_CENTRAL_Y, rsP.cy)
                val rsExtras = LinkedHashMap<String, Any>()
                rsExtras[Element.CROWN_EXTRA_GLASS_OPACITY] = 100
                rsExtras["isTrackpadMode"] = true
                rsExtras["trackpadOutput"] = DigitalMovableButton.OUTPUT_RIGHT_STICK
                rsExtras["stickMinPercent"] = 0
                attachPortraitSlot(rsExtras, CrownBundleLayout.KEY_RS)
                rs.put(Element.COLUMN_STRING_EXTRA_ATTRIBUTES, gson.toJson(rsExtras))
                created.add(insertElement(rs))
            }
        }
        return created
    }
}
