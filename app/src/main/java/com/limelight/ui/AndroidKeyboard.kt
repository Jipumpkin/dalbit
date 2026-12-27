package com.limelight.ui

import android.app.Activity
import android.content.Context
import android.os.Build
import android.view.inputmethod.InputMethodManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** The Android keyboard over an activity's own window. One keyboard at a time: it and the app's full keyboard take each other's place. */
object AndroidKeyboard {
    /** Null where that can't be told: before Android 11 only a yes is sure. */
    @JvmStatic
    fun isUp(activity: Activity): Boolean? {
        val up = ViewCompat.getRootWindowInsets(activity.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) ?: return null
        return up.takeIf { it || Build.VERSION.SDK_INT >= 30 }
    }

    /** Only for a window that has the focus. */
    @JvmStatic
    fun hide(activity: Activity) {
        (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(activity.window.decorView.windowToken, 0)
    }
}
