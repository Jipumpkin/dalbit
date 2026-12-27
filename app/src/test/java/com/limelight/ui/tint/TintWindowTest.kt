package com.limelight.ui.tint

import android.app.Activity
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.limelight.R
import com.limelight.ui.StreamBackdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    /** A dock of glass: a pane under one tile, and something over it. */
    private lateinit var pane: View
    private lateinit var pill: View
    private fun glass(): TintWindow {
        val backdrop = StreamBackdrop(activity) { null }
        window = TintWindow(activity, DockGlass(activity, backdrop))
        return window
    }

    private fun glassDock() = TintPage(TintGround.DOCK, name = "quick") { ui ->
        assertNotNull(ui.glass)
        pane = View(ui.context)
        pill = View(ui.context)
        ui.pane = pane
        ui.apart += pill
        LinearLayout(ui.context).apply {
            orientation = LinearLayout.VERTICAL
            addView(pill, LinearLayout.LayoutParams(100, 40))
            addView(pane, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 90))
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        }
    }

    private fun drop(): TintDrop {
        fun find(v: View): TintDrop? = v as? TintDrop ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(root())!!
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

    /** The button turns into the pane, which stays; the pills over it come late. */
    @Test
    fun aDockOfGlassStaysWhatTheButtonBecame() {
        glass().present(glassDock(), button)
        pass(60)
        assertEquals(View.VISIBLE, drop().visibility)
        assertTrue(pill.alpha < 0.1f)
        assertTrue(drop().width < root().width)
        pass(1000)
        assertEquals(View.VISIBLE, drop().visibility)
        assertEquals(1f, pill.alpha)
        // Around the pane, with room for its shadow
        val at = IntArray(2).also(pane::getLocationInWindow)
        assertTrue(drop().top <= at[1] && drop().bottom >= at[1] + pane.height)
        assertTrue(drop().height < pane.height + 60 * activity.resources.displayMetrics.density)
        assertEquals(0f, button.alpha)
    }

    @Test
    fun aDockOfGlassThatWasPulledUpLeavesNothingBehindItsPage() {
        glass().present(glassDock())
        pass(1000)
        assertEquals(View.VISIBLE, drop().visibility)
        window.present(page(TintGround.SCRIM, "more"))
        pass(1000)
        assertEquals(View.INVISIBLE, drop().visibility)
        window.present(glassDock())
        pass(1000)
        assertEquals(View.VISIBLE, drop().visibility)
    }

    /** A panel after it: the glass is under the words, comes and goes with them, and reaches as far as its shadow. */
    @Test
    fun aPanelOfGlassFollowsTheDock() {
        glass().present(glassDock())
        pass(1000)
        window.present(panel("more", 200))
        pass(40)
        assertTrue(plate is DockPane)
        assertTrue(plate.level in 0.01f..0.99f)
        assertEquals(plate.level, words.alpha, 0.001f)
        pass(1000)
        assertEquals(View.INVISIBLE, drop().visibility)
        assertEquals(1f, plate.level)
        assertEquals(1f, words.alpha)
        assertTrue(plate.left < words.left && plate.right > words.right && plate.top < words.top && plate.bottom > words.bottom)
        window.close()
        pass(100)
        assertTrue(plate.level < 1f)
    }

    private lateinit var words: LinearLayout
    private lateinit var plate: PanelGround
    private fun panel(name: String, high: Int, ground: TintGround = TintGround.SCRIM) = TintPage(ground, name = name) { ui ->
        words = ui.column().apply { addView(View(ui.context), LinearLayout.LayoutParams(100, high)) }
        ui.panel(560, words).also { plate = ui.plate!! }
    }

    /** All of what is in the middle: the words and what is under them. */
    private fun around() = words.parent as View

    /** As the windows of the other screens: 86% at first, there in 0.09 s, a little too large for a moment, and gone in 0.13 s. */
    @Test
    fun aWindowPopsUp() {
        window.present(panel("more", 200))
        pass(30)
        assertTrue(around().scaleX in 0.86f..0.95f)
        pass(100)
        assertEquals(1f, plate.level)
        assertEquals(1f, words.alpha)
        assertTrue(around().scaleX < 1f)
        var most = 0f
        repeat(60) { pass(10); most = maxOf(most, around().scaleX) }
        assertTrue(most > 1f)
        assertEquals(1f, around().scaleX)
        assertEquals(View.LAYER_TYPE_NONE, words.layerType)
        window.close()
        pass(60)
        assertTrue(plate.level in 0.1f..0.9f)
        assertTrue(around().scaleX in 0.93f..0.99f)
    }

    @Test
    fun aWindowTurnsRoundWhereItIs() {
        window.present(panel("more", 200))
        pass(1000)
        window.close()
        pass(60)
        val size = around().scaleX
        window.present(panel("more", 200))
        assertEquals(size, around().scaleX, 0.001f)
        var least = 1f
        repeat(60) { pass(10); least = minOf(least, around().scaleX) }
        assertTrue("$least", least > size - 0.02f)
        assertTrue(window.isOpen)
        assertEquals(1f, plate.level)
    }

    /** The ground stays: it is there all the time, only once, and goes from one size to the other. */
    @Test
    fun aWindowThatFollowsAnotherTakesItsGround() {
        window.present(panel("one", 100))
        pass(1000)
        val before = words
        val ground = plate
        window.present(panel("two", 300))
        pass(20)
        assertEquals(View.INVISIBLE, ground.visibility)
        assertEquals(1f, plate.level)
        assertEquals(1f, around().scaleX)
        // What is seen of the new words ends where the ground does, which is about as high as it was
        assertTrue(words.clipBounds.height() < (before.height + words.height) / 2)
        assertTrue(before.alpha > 0.3f && words.alpha == 0f)
        pass(1000)
        assertNull(words.clipBounds)
        assertEquals(0f, words.translationY)
        assertEquals(1f, words.alpha)
        assertNull((before.parent as View).parent)
        // One after the other, and the last one stays
        window.present(panel("one", 100))
        pass(40)
        window.present(panel("three", 200))
        window.present(panel("two", 300))
        pass(1000)
        assertEquals(1f, words.alpha)
        assertEquals(1f, plate.level)
        assertNull(words.clipBounds)
    }

    /** What a window came over is under it, and gets no finger. */
    @Test
    fun aWindowComesOverTheDock() {
        window.present(page(TintGround.DOCK, "quick"))
        pass(1000)
        window.present(panel("more", 200))
        pass(320)
        tap(0.95f)
        assertEquals(0, tapped)
        assertFalse(window.isOpen)
    }

    @Test
    fun windowsAreThereWithoutAnimations() {
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        window.present(panel("one", 100))
        pass(50)
        assertEquals(1f, plate.level)
        assertEquals(1f, around().scaleX)
        window.present(panel("two", 300))
        pass(50)
        assertEquals(1f, words.alpha)
        assertNull(words.clipBounds)
        window.close()
        pass(50)
        assertFalse(window.isShowing)
    }

    /** With the system's animations off there is no later frame that could put it right. */
    @Test
    fun aDockOfGlassIsThereWithoutAnimations() {
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        glass().present(glassDock(), button)
        pass(100)
        assertEquals(View.VISIBLE, drop().visibility)
        assertEquals(1f, pill.alpha)
    }
}
