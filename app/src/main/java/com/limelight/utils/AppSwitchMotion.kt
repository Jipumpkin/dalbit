/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.utils

import android.view.animation.AccelerateDecelerateInterpolator

/** Match SwitchCompat's native thumb animator without replacing its input handling. */
internal object AppSwitchMotion {
    const val DurationMillis = 250
    val interpolator = AccelerateDecelerateInterpolator()
}
