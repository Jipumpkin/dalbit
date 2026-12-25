// No reference: see ui/status/LowBattery.kt.
package com.limelight.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.limelight.ui.glass.NoticeLook
import com.limelight.ui.glass.read
import com.limelight.ui.status.Battery
import com.limelight.ui.status.BatteryPicture
import com.limelight.ui.status.LowBattery
import com.limelight.ui.tint.TintBar
import com.limelight.ui.tint.TintNotice

/** The warning that the battery is low, over the stream. [buttons] is what else can be up there. Main thread only. */
class StreamBattery(private val activity: Activity, private vararg val buttons: View?) {
    private val root: FrameLayout = activity.findViewById(android.R.id.content)
    private val notice = TintNotice(root) { buttons.filterNotNull() + bars(root) }
    private var title: TextView? = null
    private var picture: Picture? = null

    private val place = { percent: Int? -> if (percent == null) hide() else show(percent) }
    private val watch = LowBattery.Watch(activity, place) { root.read(LowBattery.words(activity, it)) }

    /** From when the picture is there. */
    fun start() = watch.start()

    /** While nothing of it can be seen. */
    fun stop() {
        watch.stop()
        LowBattery.leave(place)
        notice.drop()
    }

    private fun show(percent: Int) {
        val (name, text) = LowBattery.words(activity, percent)
        val now = title
        if (now != null) {
            now.text = name
            picture?.percent = percent
            return
        }
        val lead = Picture(activity).also { it.percent = percent }
        picture = lead
        title = notice.show(lead, name, text, LowBattery::close)
    }

    private fun hide() {
        title = null
        picture = null
        notice.hide()
    }

    /** The bars of the layout editor, where they are up. */
    private fun bars(from: ViewGroup): List<View> = (0 until from.childCount).map(from::getChildAt).flatMap {
        when {
            it.visibility != View.VISIBLE -> emptyList()
            it is TintBar -> listOf(it)
            it is ViewGroup -> bars(it)
            else -> emptyList()
        }
    }

    @SuppressLint("ViewConstructor")
    private class Picture(activity: Activity) : View(activity) {
        private val unit = NoticeLook.Battery * resources.displayMetrics.density
        private val picture = BatteryPicture()
        var percent = 0
            set(value) { field = value; invalidate() }

        init {
            layoutParams = LinearLayout.LayoutParams((BatteryPicture.WIDTH * unit).toInt(), (BatteryPicture.HEIGHT * unit).toInt())
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        override fun onDraw(canvas: Canvas) = picture.draw(canvas, unit, Battery(percent, false))
    }
}
