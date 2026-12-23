/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.element



object CrownAutoColorApplier {
    private fun interface ColorSetter {
        fun set(color: Int)
    }

    @JvmStatic
    fun supports(element: Element): Boolean {
        return element is AnalogStick
                || element is DigitalCombineButton
                || element is DigitalCommonButton
                || element is DigitalMovableButton
                || element is DigitalPad
                || element is DigitalStick
                || element is DigitalSwitchButton
                || element is GroupButton
                || element is InvisibleAnalogStick
                || element is InvisibleDigitalStick
                || element is SimplifyPerformance
                || element is WheelPad
    }

    @JvmStatic
    fun apply(element: Element, palette: CrownAutoColorPalette): Boolean {
        if (element is AnalogStick) {
            val analogStick = element as AnalogStick
            applyShape(palette,
                    analogStick::setElementNormalColor,
                    analogStick::setElementPressedColor,
                    analogStick::setElementBackgroundColor)
        } else if (element is DigitalStick) {
            val digitalStick = element as DigitalStick
            applyShape(palette,
                    digitalStick::setElementNormalColor,
                    digitalStick::setElementPressedColor,
                    digitalStick::setElementBackgroundColor)
        } else if (element is DigitalPad) {
            val digitalPad = element as DigitalPad
            applyShape(palette,
                    digitalPad::setElementNormalColor,
                    digitalPad::setElementPressedColor,
                    digitalPad::setElementBackgroundColor)
        } else if (element is InvisibleAnalogStick) {
            val analogStick = element as InvisibleAnalogStick
            applyShape(palette,
                    analogStick::setElementNormalColor,
                    analogStick::setElementPressedColor,
                    analogStick::setElementBackgroundColor)
        } else if (element is InvisibleDigitalStick) {
            val digitalStick = element as InvisibleDigitalStick
            applyShape(palette,
                    digitalStick::setElementNormalColor,
                    digitalStick::setElementPressedColor,
                    digitalStick::setElementBackgroundColor)
        } else if (element is DigitalCommonButton) {
            val button = element as DigitalCommonButton
            applyTextButton(palette,
                    button::setElementNormalColor,
                    button::setElementPressedColor,
                    button::setElementBackgroundColor,
                    button::setElementNormalTextColor,
                    button::setElementPressedTextColor)
        } else if (element is DigitalSwitchButton) {
            val button = element as DigitalSwitchButton
            applyTextButton(palette,
                    button::setElementNormalColor,
                    button::setElementPressedColor,
                    button::setElementBackgroundColor,
                    button::setElementNormalTextColor,
                    button::setElementPressedTextColor)
        } else if (element is DigitalCombineButton) {
            val button = element as DigitalCombineButton
            applyTextButton(palette,
                    button::setElementNormalColor,
                    button::setElementPressedColor,
                    button::setElementBackgroundColor,
                    button::setElementNormalTextColor,
                    button::setElementPressedTextColor)
        } else if (element is DigitalMovableButton) {
            val button = element as DigitalMovableButton
            applyTextButton(palette,
                    button::setElementNormalColor,
                    button::setElementPressedColor,
                    button::setElementBackgroundColor,
                    button::setElementNormalTextColor,
                    button::setElementPressedTextColor)
        } else if (element is GroupButton) {
            val button = element as GroupButton
            applyTextButton(palette,
                    button::setElementNormalColor,
                    button::setElementPressedColor,
                    button::setElementBackgroundColor,
                    button::setElementNormalTextColor,
                    button::setElementPressedTextColor)
        } else if (element is SimplifyPerformance) {
            val performance = element as SimplifyPerformance
            performance.setElementTextColor(palette.normalTextColor)
            performance.setElementBackgroundColor(palette.backgroundColor)
        } else if (element is WheelPad) {
            val wheelPad = element as WheelPad
            wheelPad.setElementNormalColor(palette.normalColor)
            wheelPad.setElementPressedColor(palette.pressedColor)
            wheelPad.setElementBackgroundColor(palette.backgroundColor)
            wheelPad.setElementNormalTextColor(palette.normalTextColor)
            wheelPad.setElementPressedTextColor(palette.pressedTextColor)
            wheelPad.setElementCenterTextColor(palette.normalTextColor)
        } else {
            return false
        }

        element.invalidate()
        element.updatePage()
        element.save()
        return true
    }

    private fun applyShape(palette: CrownAutoColorPalette,
                           normalColor: ColorSetter,
                           pressedColor: ColorSetter,
                           backgroundColor: ColorSetter) {
        normalColor.set(palette.normalColor)
        pressedColor.set(palette.pressedColor)
        backgroundColor.set(palette.backgroundColor)
    }

    private fun applyTextButton(palette: CrownAutoColorPalette,
                                normalColor: ColorSetter,
                                pressedColor: ColorSetter,
                                backgroundColor: ColorSetter,
                                normalTextColor: ColorSetter,
                                pressedTextColor: ColorSetter) {
        applyShape(palette, normalColor, pressedColor, backgroundColor)
        normalTextColor.set(palette.normalTextColor)
        pressedTextColor.set(palette.pressedTextColor)
    }
}
