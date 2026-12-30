package com.limelight.binding.input.advance_setting

import android.app.Activity
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import com.limelight.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class ControllerManagerFadeTest {
    private lateinit var activity: Activity
    private lateinit var overlay: DeckOverlayLayout
    private lateinit var layer: FrameLayout
    private lateinit var manager: ControllerManager
    private var childTouches = 0

    @Before
    fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        activity = Robolectric.buildActivity(Activity::class.java).get().apply { setTheme(R.style.StreamTheme) }
        val root = FrameLayout(activity)
        overlay = DeckOverlayLayout(activity).apply {
            id = R.id.advance_setting_view
            visibility = View.GONE
        }
        layer = FrameLayout(activity).apply {
            id = R.id.layer_2_element
            setOnTouchListener { _, ev ->
                if (ev.actionMasked == MotionEvent.ACTION_DOWN) childTouches++
                true
            }
        }
        overlay.addView(layer, FrameLayout.LayoutParams(100, 100))
        overlay.addView(FrameLayout(activity).apply { id = R.id.super_pages_box }, FrameLayout.LayoutParams(100, 100))
        root.addView(overlay, FrameLayout.LayoutParams(200, 200))
        activity.windowManager.addView(root, WindowManager.LayoutParams(200, 200))
        manager = ControllerManager(root, activity)
    }

    private fun advance(ms: Long) {
        val steps = (ms / 16).toInt().coerceAtLeast(1)
        repeat(steps) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
    }

    private fun tapDown() {
        val now = SystemClock.uptimeMillis()
        val ev = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 50f, 50f, 0)
        overlay.dispatchTouchEvent(ev)
        ev.recycle()
    }

    @Test
    fun fadeInAndOutBlocksTouchesWhileHiding() {
        assertFalse(manager.isVisible())
        manager.show()
        assertTrue(manager.isVisible())
        assertEquals(View.VISIBLE, overlay.visibility)
        assertFalse(overlay.touchesBlocked)
        advance(64)
        assertTrue("mid fade-in alpha=${overlay.alpha}", overlay.alpha in 0.1f..0.98f)
        advance(250)
        assertEquals(1f, overlay.alpha, 0.01f)

        tapDown()
        assertEquals(1, childTouches)

        manager.hide()
        assertFalse(manager.isVisible())
        assertTrue("touches must be blocked during fade-out", overlay.touchesBlocked)
        tapDown()
        assertEquals("no new touch while fading out", 1, childTouches)

        advance(64)
        assertEquals(View.VISIBLE, overlay.visibility)
        assertTrue("mid fade-out alpha=${overlay.alpha}", overlay.alpha in 0.02f..0.95f)
        advance(250)
        assertEquals(View.GONE, overlay.visibility)
        assertEquals(0f, overlay.alpha, 0.01f)
    }

    @Test
    fun rapidReversalEndsInConsistentState() {
        manager.show()
        advance(80)
        manager.hide()
        assertTrue(overlay.touchesBlocked)
        advance(48)
        manager.show()
        assertTrue(manager.isVisible())
        assertFalse(overlay.touchesBlocked)
        advance(300)
        assertEquals(View.VISIBLE, overlay.visibility)
        assertEquals(1f, overlay.alpha, 0.01f)

        manager.hide()
        advance(32)
        manager.show()
        advance(32)
        manager.hide()
        advance(300)
        assertEquals(View.GONE, overlay.visibility)
        assertEquals(0f, overlay.alpha, 0.01f)
        assertTrue(overlay.touchesBlocked)
    }

    @Test
    fun instantWhenAnimateFalse() {
        manager.show(animate = false)
        assertEquals(View.VISIBLE, overlay.visibility)
        assertEquals(1f, overlay.alpha, 0f)
        assertFalse(overlay.touchesBlocked)

        manager.hide(animate = false)
        assertEquals(View.GONE, overlay.visibility)
        assertEquals(0f, overlay.alpha, 0f)
        assertTrue(overlay.touchesBlocked)
    }

    @Test
    fun instantWhenSystemAnimationsDisabled() {
        val resolver = activity.contentResolver
        val setScale = android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType)
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        setScale.invoke(null, 0f)
        try {
            manager.show()
            assertEquals(View.VISIBLE, overlay.visibility)
            assertEquals(1f, overlay.alpha, 0f)
            manager.hide()
            assertEquals(View.GONE, overlay.visibility)
            assertEquals(0f, overlay.alpha, 0f)
        } finally {
            Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            setScale.invoke(null, 1f)
        }
    }
}
