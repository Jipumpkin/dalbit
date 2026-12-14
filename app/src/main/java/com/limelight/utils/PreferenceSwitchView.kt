package com.limelight.utils

import android.content.Context
import android.util.AttributeSet

/** The app's switch inside settings rows; the row takes the tap, the switch only shows the state. */
class PreferenceSwitchView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    AppSwitchView(context, attrs) {
    init {
        AppSwitchStyle.apply(this)
    }
}
