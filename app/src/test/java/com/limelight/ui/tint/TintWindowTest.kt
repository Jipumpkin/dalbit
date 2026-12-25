package com.limelight.ui.tint

import android.app.Activity
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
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

/** The second tap of a double one: it comes before 300 ms have gone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class TintWindowTest {
    private lateinit var activity: Activity
    private lateinit var button: View
    private lateinit var window: TintWindow
    private var tapped = 0

    @Before
    fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        activity = Robolectric.buildActivity(Activity::class.java).get().apply { setTheme(R.style.StreamTheme) }
        button = View(activity)
        activity.setContentView(FrameLayout(activity).apply { addView(button, FrameLayout.LayoutParams(50, 50)) })
        window = TintWindow(activity)
    }

    /** All of the lower half of it is one button. */
    private fun page(ground: TintGround, name: String) = TintPage(ground, name = name) { ui ->
        View(ui.context).apply {
            setOnClickListener { tapped++ }
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, root().height / 2, Gravity.BOTTOM)
        }
    }

    private fun root(): ViewGroup = window.window!!.decorView as ViewGroup

    /** In steps: a layout asks for the next frame. */
    private fun pass(ms: Long) = repeat((ms / 10).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10)) }

    private fun tap(down: Float) {
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            root().dispatchTouchEvent(MotionEvent.obtain(now, now, action, root().width / 2f, root().height * down, 0))
        }
        // A click is posted
        pass(10)
    }

    @Test
    fun aButtonTappedTwiceLeavesItsMenuOpen() {
        window.present(page(TintGround.DOCK, "quick"), button)
        pass(150)
        tap(0.1f)
        assertTrue(window.isOpen)
        tap(0.9f)
        assertEquals(0, tapped)
        pass(180)
        tap(0.9f)
        assertEquals(1, tapped)
        tap(0.1f)
        assertFalse(window.isOpen)
    }

    /** As with the swipe: who knows the place of a tile can be faster than the menu. */
    @Test
    fun withoutAButtonItListensAtOnce() {
        window.present(page(TintGround.DOCK, "quick"))
        pass(150)
        tap(0.9f)
        assertEquals(1, tapped)
    }

    @Test
    fun aTileTappedTwiceLeavesItsPageOpen() {
        window.present(page(TintGround.DOCK, "quick"))
        pass(1000)
        window.present(page(TintGround.SCRIM, "more"))
        pass(150)
        tap(0.1f)
        assertTrue(window.isOpen)
        tap(0.9f)
        assertEquals(0, tapped)
        pass(180)
        tap(0.9f)
        assertEquals(1, tapped)
    }

    /** What is changed on a page shows it again. */
    @Test
    fun theSamePageAgainListensAtOnce() {
        window.present(page(TintGround.SCRIM, "more"))
        pass(1000)
        window.present(page(TintGround.SCRIM, "more"))
        pass(20)
        tap(0.9f)
        assertEquals(1, tapped)
    }
}
