// No reference: see ui/status/LowBattery.kt.
package com.limelight.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Canvas
import android.view.Display
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.limelight.Game
import com.limelight.ui.glass.NoticeLook
import com.limelight.ui.glass.read
import com.limelight.ui.status.Battery
import com.limelight.ui.status.BatteryPicture
import com.limelight.ui.status.LowBattery
import com.limelight.ui.status.Notice
import com.limelight.ui.glass.icon
import com.limelight.ui.tint.DockGlass
import com.limelight.ui.tint.Tint
import com.limelight.ui.tint.TintBar
import com.limelight.ui.tint.TintNotice

/** What is told over the stream: the warning that the battery is low, and under it a [Notice]. [buttons] is what else can be up there. Main thread only. */
class StreamNotices(private val activity: Activity, private vararg val buttons: View?) {
    private val root: FrameLayout = activity.findViewById(android.R.id.content)
    private val notice = TintNotice(root, glass()) { buttons.filterNotNull() + bars(root) }
    private val short = TintNotice(root, glass()) { buttons.filterNotNull() + bars(root) + listOfNotNull(notice.pill) }
    private var said: Notice.Said? = null
    private var title: TextView? = null
    private var picture: Picture? = null

    private val place = { percent: Int? -> if (percent == null) hide() else show(percent) }
    private val watch = LowBattery.Watch(activity, place) { root.read(LowBattery.words(activity, it)) }

    private val say = { now: Notice.Said? ->
        if (now == null) short.hide()
        else if (!now.same(said)) {
            short.say(now.text, now.detail, now.kind.icon, if (now.kind == Notice.Kind.DONE) Tint.OK_TEXT else Tint.WARN_TEXT)
            root.read(now.text)
        }
        said = now
    }

    private fun glass() = (activity as? Game)?.let(DockGlass::over)

    /** From when the picture is there. */
    fun start() {
        watch.start()
        // On another display they would not be where the fingers are
        if (root.display?.displayId == Display.DEFAULT_DISPLAY) Notice.streamCame(say)
    }

    /** While nothing of it can be seen. */
    fun stop() {
        watch.stop()
        LowBattery.leave(place)
        notice.drop()
        Notice.streamWent(say)
        said = null
        short.drop()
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
