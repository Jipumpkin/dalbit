package com.limelight.ui.tint

import android.app.Activity
import android.graphics.drawable.LayerDrawable
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import com.limelight.R
import org.junit.Assert.assertEquals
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
class HoldTileTest {
    private lateinit var tile: HoldTile
    private lateinit var words: View
    private var switched = 0
    private var opened = 0

    @Before
    fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val activity = Robolectric.buildActivity(Activity::class.java).get().apply { setTheme(R.style.StreamTheme) }
        words = View(activity)
        tile = HoldTile(activity, 24f, DockTile("Control Deck", 0) { switched++ }.apply { holdOn = false; onHold = { opened++ } }, true, words, false)
        tile.addView(words)
        // Only in a window does it get frames
        activity.windowManager.addView(FrameLayout(activity).apply { addView(tile, 140, 100) }, WindowManager.LayoutParams(140, 100))
        pass(50)
    }

    private fun pass(ms: Long) = repeat((ms / 10).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10)) }

    private fun touch(action: Int) {
        val now = SystemClock.uptimeMillis()
        tile.dispatchTouchEvent(MotionEvent.obtain(now, now, action, 70f, 50f, 0))
    }

    @Test
    fun aTapShowsNoBar() {
        touch(MotionEvent.ACTION_DOWN)
        repeat(13) {
            pass(10)
            assertEquals(0f, tile.seen, 0f)
        }
        touch(MotionEvent.ACTION_UP)
        pass(600)
        assertEquals(1, switched)
        assertEquals(0, opened)
        assertEquals(0f, tile.seen, 0f)
    }

    @Test
    fun onlyTheWordsGrow() {
        touch(MotionEvent.ACTION_DOWN)
        pass(300)
        assertTrue(words.scaleX > 1.04f)
        assertEquals(1f, tile.scaleX, 0f)
        val press = (tile.background as LayerDrawable).getDrawable(1) as TintPressDrawable
        assertEquals(0f, press.level, 0f)
        touch(MotionEvent.ACTION_CANCEL)
        pass(1000)
        assertEquals(1f, words.scaleX, 0f)
    }

    @Test
    fun letGoHalfwayTheBarRunsOut() {
        touch(MotionEvent.ACTION_DOWN)
        pass(360)
        assertEquals(0.5f, tile.level, 0.06f)
        assertEquals(1f, tile.seen, 0f)
        assertTrue(words.translationY < 0f)
        touch(MotionEvent.ACTION_UP)
        pass(400)
        assertEquals(0f, tile.level, 0f)
        assertEquals(0f, tile.seen, 0f)
        assertEquals(0f, words.translationY, 0f)
        assertEquals(0, switched + opened)
    }

    @Test
    fun heldToTheEndItOpens() {
        touch(MotionEvent.ACTION_DOWN)
        pass(560)
        assertEquals(0, opened)
        assertTrue(tile.level > 0.9f)
        pass(30)
        assertEquals(1, opened)
        touch(MotionEvent.ACTION_UP)
        pass(400)
        assertEquals(1, opened)
        assertEquals(0, switched)
    }

    @Test
    fun barFitsInsideAccent() {
        tile.layout(0, 0, 140, 100)
        assertTrue("tablet bar (${tile.barTopPx}..${tile.barBottomPx}) should fit inside accent (${tile.accentTopPx}..${tile.accentBottomPx})",
            tile.barTopPx > tile.accentTopPx && tile.barBottomPx < tile.accentBottomPx)
        assertEquals(7f, tile.accentBottomPx - tile.barBottomPx, 0.01f)
        val activity = Robolectric.buildActivity(Activity::class.java).get().apply { setTheme(R.style.StreamTheme) }
        val compact = HoldTile(activity, 24f, DockTile("Control Deck", 0) {}.apply { holdOn = true }, true, View(activity), true)
        compact.layout(0, 0, 84, 84)
        assertTrue("compact bar (${compact.barTopPx}..${compact.barBottomPx}) should fit inside accent (${compact.accentTopPx}..${compact.accentBottomPx})",
            compact.barTopPx > compact.accentTopPx && compact.barBottomPx < compact.accentBottomPx)
        assertEquals(5f, compact.accentBottomPx - compact.barBottomPx, 0.01f)
    }
}
