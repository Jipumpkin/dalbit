package com.limelight.ui

import android.app.Application
import android.provider.Settings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24], application = Application::class)
class DalbitLoaderViewTest {
    @Test
    fun playFinaleCompletesImmediatelyOnApi24WhenAnimatorScaleIsZero() {
        val context = RuntimeEnvironment.getApplication()
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val loader = DalbitLoaderView(context).apply {
            layout(0, 0, 200, 200)
        }

        var done = false
        loader.playFinale { done = true }

        assertTrue("playFinale should invoke done immediately when animator duration scale is 0 on API 24", done)
    }

    @Test
    fun playFinaleWaitsForAnimationOnApi24WhenAnimatorScaleIsOne() {
        val context = RuntimeEnvironment.getApplication()
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val loader = DalbitLoaderView(context).apply {
            layout(0, 0, 200, 200)
        }

        var done = false
        loader.playFinale { done = true }

        assertFalse("playFinale should wait for finale animation when animator duration scale is 1 on API 24", done)
    }
}
