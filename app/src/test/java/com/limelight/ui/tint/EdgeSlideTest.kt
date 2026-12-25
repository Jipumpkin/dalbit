package com.limelight.ui.tint

import android.app.Activity
import android.provider.Settings
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class EdgeSlideTest {
    /** The first time it is asked for it has no size yet, and with animations off nothing moves afterwards. */
    @Test
    fun isSeenTheFirstTimeWithAnimationsOff() {
        val activity = Robolectric.buildActivity(Activity::class.java).get()
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val view = View(activity).apply { visibility = View.GONE }
        val slide = EdgeSlide(view) { 0.9f }

        slide.open()
        view.layout(0, 0, 800, 300)
        assertEquals(View.VISIBLE, view.visibility)
        assertEquals(0.9f, view.alpha, 0.001f)
        assertEquals(0f, view.translationY, 0.001f)

        slide.close()
        assertEquals(View.GONE, view.visibility)
        slide.open()
        assertEquals(0.9f, view.alpha, 0.001f)
    }
}
