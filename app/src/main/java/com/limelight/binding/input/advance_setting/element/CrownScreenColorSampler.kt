/*
 * Ported from Moonlight V+ (https://github.com/qiin2333/moonlight-vplus), GPL-3.0,
 * at upstream commit 01639b1. Modified for Dalbit in 2026-12 (see NOTICE).
 * This file is distributed under the GNU General Public License v3.0.
 */
package com.limelight.binding.input.advance_setting.element

import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import com.limelight.Game

/** A small copy of what the PC shows now. */
object CrownScreenColorSampler {
    private const val SAMPLE_SIZE = 72

    /** [onPicture] gets it, or null if there is none to be had; it is no longer there afterwards. */
    fun sample(game: Game, onPicture: (Bitmap?) -> Unit) {
        val streamView: android.view.SurfaceView? = game.streamView
        if (Build.VERSION.SDK_INT < 26 || streamView?.holder?.surface?.isValid != true) return onPicture(null)
        val bitmap = Bitmap.createBitmap(SAMPLE_SIZE, SAMPLE_SIZE, Bitmap.Config.ARGB_8888)
        PixelCopy.request(streamView, bitmap, { result ->
            onPicture(bitmap.takeIf { result == PixelCopy.SUCCESS })
            bitmap.recycle()
        }, Handler(Looper.getMainLooper()))
    }
}
