package com.limelight.utils

import android.view.animation.AccelerateDecelerateInterpolator

/** Match SwitchCompat's native thumb animator without replacing its input handling. */
internal object AppSwitchMotion {
    const val DurationMillis = 250
    val interpolator = AccelerateDecelerateInterpolator()
}
