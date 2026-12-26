package com.limelight.ui.tint

import android.app.Activity
import android.view.View
import android.view.View.MeasureSpec
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class NameLineTest {
    /** With very large text the bitrate was cut off (H4). */
    @Test
    fun whatDoesNotFitGoesBelow() {
        val activity = Robolectric.buildActivity(Activity::class.java).get()
        fun part(wide: Int) = TextView(activity).apply { minimumWidth = wide; minWidth = wide }
        val dot = part(10)
        val line = NameLine(part(100), dot, part(200))
        fun measure(room: Int) = line.measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        measure(310)
        assertEquals(LinearLayout.HORIZONTAL, line.orientation)
        assertEquals(310, line.measuredWidth)
        measure(309)
        assertEquals(LinearLayout.VERTICAL, line.orientation)
        assertEquals(View.GONE, dot.visibility)
        assertEquals(200, line.measuredWidth)
        measure(400)
        assertEquals(LinearLayout.HORIZONTAL, line.orientation)
        assertEquals(View.VISIBLE, dot.visibility)
    }
}
