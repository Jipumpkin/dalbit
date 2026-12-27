package com.limelight.ui.tint

import android.app.Activity
import android.view.View
import android.view.View.MeasureSpec
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class YieldLineTest {
    private lateinit var activity: Activity

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(Activity::class.java).get()
    }

    /** Wants to be [wide], but can be narrower. */
    private fun part(wide: Int) = object : TextView(activity) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(resolveSize(wide, widthMeasureSpec), 20)
    }

    private fun YieldLine.at(room: Int) = measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))

    /** As the dock has them: a name and numbers in each of two pills. */
    @Test
    fun theFirstNameYieldsBeforeTheSecond() {
        val name = part(100)
        val numbers = part(200)
        val preset = YieldLine(activity).apply { addView(name); addView(numbers); gives(name) { 40 }; gives(numbers) { 0 } }
        val pc = part(80)
        val answer = part(30)
        val host = YieldLine(activity).apply { addView(pc); addView(answer); gives(pc) { 40 } }
        val line = YieldLine(activity).apply { for (one in listOf(preset, host)) { addView(one); gives(one) { one.narrowest } } }
        fun check(room: Int, vararg wide: Int) {
            line.at(room)
            assertEquals(wide.toList(), listOf(name, numbers, pc, answer).map(View::getMeasuredWidth))
        }
        check(500, 100, 200, 80, 30)
        check(410, 100, 200, 80, 30)
        check(409, 99, 200, 80, 30)
        check(350, 40, 200, 80, 30)
        // Then what else is in the first, and the name in the second last
        check(300, 40, 150, 80, 30)
        check(130, 40, 0, 60, 30)
        check(500, 100, 200, 80, 30)
        host.visibility = View.GONE
        line.at(280)
        assertEquals(80, name.measuredWidth)
        assertEquals(280, line.measuredWidth)
    }
}
