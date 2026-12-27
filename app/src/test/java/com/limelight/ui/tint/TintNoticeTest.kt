package com.limelight.ui.tint

import android.app.Activity
import android.graphics.Rect
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.limelight.R
import com.limelight.ui.StreamBackdrop
import com.limelight.ui.glass.NoticeLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
class TintNoticeTest {
    /** 400 by 64 in the middle of 1280 by 800. */
    private fun top(vararg others: Rect) = TintNotice.below(others.toList(), 440, 400, 64, 24, 8, 266)

    @Test
    fun standsAtTheTop() {
        assertEquals(24, top())
        // The menu button in the corner
        assertEquals(24, top(Rect(1204, 24, 1256, 76)))
    }

    @Test
    fun standsBelowWhatIsInTheMiddle() {
        val zoom = Rect(614, 24, 666, 76)
        assertEquals(84, top(zoom))
        assertEquals(156, top(Rect(500, 90, 780, 148), zoom))
        // There is room before the second one
        assertEquals(84, top(zoom, Rect(500, 160, 780, 200)))
    }

    @Test
    fun staysWhereItIsWhenThereIsNoRoom() = assertEquals(24, top(Rect(0, 0, 1280, 400)))

    @Test
    fun standsBetweenTheButtonsOfTheTopBar() {
        assertEquals(400, NoticeLook.width(1423))
        assertEquals(345, NoticeLook.width(891))
        assertEquals(305, NoticeLook.width(601))
        assertEquals(328, NoticeLook.width(360))
    }

    @Test
    fun ofGlassItLeavesNothingBehind() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val activity = Robolectric.buildActivity(Activity::class.java).get().apply { setTheme(R.style.StreamTheme) }
        val root = FrameLayout(activity)
        val backdrop = StreamBackdrop(activity) { null }
        fun pass() {
            root.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 1280, 800)
            repeat(60) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
        }
        pass()
        val notice = TintNotice(root, DockGlass(activity, backdrop)) { emptyList() }
        notice.say("One", null, null, 0)
        // The next one takes its place
        notice.say("Another", null, null, 0)
        pass()
        assertEquals(2, root.childCount)
        val pane = root.getChildAt(0) as DockPane
        val pill = notice.pill!!
        assertEquals(null, pill.background)
        assertEquals(1f, pane.level)
        assertTrue(pane.left < pill.left && pane.bottom > pill.bottom)
        assertTrue(backdrop.softness > StreamBackdrop.BUTTON_BLUR)
        assertFalse(backdrop.held)
        notice.hide()
        pass()
        assertEquals(0, root.childCount)
        assertEquals(StreamBackdrop.BUTTON_BLUR, backdrop.softness)
    }

    /** The game is a view under it. */
    @Test
    fun onlyItsButtonTakesAFinger() {
        // Otherwise its way in never ends
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val activity = Robolectric.buildActivity(Activity::class.java).get().apply { setTheme(R.style.StreamTheme) }
        val root = FrameLayout(activity)
        val played = ArrayList<Int>()
        var closed = 0
        root.addView(View(activity).apply { setOnTouchListener { _, e -> played += e.actionMasked; true } }, ViewGroup.LayoutParams(-1, -1))
        fun lay() {
            root.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 1280, 800)
        }
        fun touch(action: Int, x: Float) = root.dispatchTouchEvent(MotionEvent.obtain(0, 0, action, x, 56f, 0))
        lay()
        TintNotice(root) { emptyList() }.show(View(activity).apply { layoutParams = LinearLayout.LayoutParams(40, 18) }, "20%", "Charger") { closed++ }
        lay()
        val pill = root.getChildAt(1) as ViewGroup
        assertEquals(400, pill.width)
        touch(MotionEvent.ACTION_DOWN, 640f)
        touch(MotionEvent.ACTION_UP, 640f)
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP), played)
        val close = pill.getChildAt(pill.childCount - 1)
        assertFalse(close.isFocusable)
        assertFalse(pill.hasFocusable())
        assertTrue(close.width >= 48)
        touch(MotionEvent.ACTION_DOWN, pill.left + close.left + 24f)
        assertTrue(close.isPressed)
        assertEquals(2, played.size)
        close.performClick()
        assertEquals(1, closed)
    }
}
