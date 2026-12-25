// The look is the prototype ui-prototype/build/src/BatteryCharge.html. That a plugged-in device shows as charging is Android's own rule
// (SystemUI's BatteryMeterView).
package com.limelight.ui.status

import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.BatteryManager
import androidx.compose.runtime.Immutable
import androidx.core.graphics.withSave
import androidx.core.graphics.withScale

/** The device's own battery. */
@Immutable
internal data class Battery(val percent: Int, val charging: Boolean) {
    val low get() = percent <= DeviceStatus.LOW_BATTERY

    companion object {
        /** From [Intent.ACTION_BATTERY_CHANGED]. Null for a TV box, which has none. */
        fun of(intent: Intent): Battery? {
            if (!intent.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)) return null
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (level < 0 || scale <= 0) return null
            return Battery(
                level * 100 / scale,
                charging(intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN), intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)),
            )
        }

        /**
         * On a charger. Also when that has stopped to spare the battery ("not charging" at 80%), but not when the battery is "full"
         * without one.
         */
        fun charging(status: Int, plugged: Int): Boolean =
            status == BatteryManager.BATTERY_STATUS_CHARGING || plugged != 0 && status != BatteryManager.BATTERY_STATUS_DISCHARGING
    }
}

/**
 * The battery: an outline, the fill to the level and the nub, with a bolt cut into it while it charges. The fill's corners share the
 * outline's centre (radius = outer radius − inset), so both curve together; the level cuts it with a straight edge, as Android's own
 * does (SettingsLib ThemedBatteryDrawable).
 */
internal class BatteryPicture {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    /** Takes the bolt and a little around it out of the battery. */
    private val cut = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL_AND_STROKE
        strokeWidth = 2f
        strokeJoin = Paint.Join.ROUND
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }
    private val bolt = Path().apply {
        moveTo(17f, 0.8f)
        lineTo(9.8f, 10.6f)
        rLineTo(4.4f, 0f)
        lineTo(13f, 18.2f)
        rLineTo(7.2f, -10f)
        rLineTo(-4.4f, 0f)
        close()
    }

    /**
     * Draws it from the corner of [canvas], [WIDTH] by [HEIGHT] times [unit] large; the bolt reaches a little beyond that.
     * @param t milliseconds since the charger came: the bolt pops out and a line spreads from the outline. From [REST] on it rests
     */
    fun draw(canvas: Canvas, unit: Float, battery: Battery, t: Float = REST) {
        val colour = if (battery.low) LOW else if (battery.charging) CHARGING else WHITE
        val there = if (battery.charging) (t / POP * 3).coerceIn(0f, 1f) else 0f
        canvas.withScale(unit, unit) {
            // The prototype's numbers have the bolt's top as their zero
            translate(0f, -TOP)
            if (battery.charging) ring(this, colour, t)
            if (there == 0f) {
                body(this, battery, colour)
                return@withScale
            }
            val size = popped(t)
            val whole = saveLayer(-2f, -2f, 36f, 21f, null)
            body(this, battery, colour)
            cut.alpha = (there * 255).toInt()
            withScale(size, size, BOLT_X, MIDDLE) { drawPath(bolt, cut) }
            restoreToCount(whole)
            paint.color = WHITE
            paint.alpha = cut.alpha
            withScale(size, size, BOLT_X, MIDDLE) { drawPath(bolt, paint) }
        }
    }

    private fun body(canvas: Canvas, battery: Battery, colour: Int) {
        // A stroke is centred on its path: the path's radius is the outer radius less half the stroke
        line.color = RIM
        line.strokeWidth = 1.5f
        canvas.drawRoundRect(0.75f, 2.75f, 29.25f, 16.25f, 3.75f, 3.75f, line)
        paint.color = RIM
        canvas.drawRoundRect(31f, 6.5f, 33.5f, 12.5f, 1f, 1f, paint)
        if (battery.charging) {
            // The level can be told beside the bolt too
            paint.color = TRACK
            canvas.drawRoundRect(2.5f, 4.5f, 27.5f, 14.5f, 2f, 2f, paint)
        }
        paint.color = colour
        canvas.withSave {
            clipRect(2.5f, 0f, 2.5f + 25f * battery.percent.coerceIn(0, 100) / 100f, 19f)
            drawRoundRect(2.5f, 4.5f, 27.5f, 14.5f, 2f, 2f, paint)
        }
    }

    private fun ring(canvas: Canvas, colour: Int, t: Float) {
        if (t <= RING_FROM || t >= REST) return
        val q = (t - RING_FROM) / (REST - RING_FROM)
        val size = 1f + 0.2f * (1f - (1f - q) * (1f - q) * (1f - q))
        line.color = colour
        line.alpha = (0.9f * (1f - q) * 255).toInt()
        line.strokeWidth = 1.2f
        canvas.withScale(size, size, 16.75f, MIDDLE) { drawRoundRect(-1f, 0.5f, 34.5f, 18.5f, 6f, 6f, line) }
    }

    companion object {
        const val WIDTH = 34
        const val HEIGHT = 15
        /** The time from which nothing moves any more. */
        const val REST = 1050f
        private const val POP = 420f
        private const val RING_FROM = 150f
        private const val TOP = 2f
        private const val BOLT_X = 15f
        private const val MIDDLE = 9.5f

        private const val WHITE = -1
        private const val RIM = 0xD9FFFFFF.toInt()
        private const val TRACK = 0x38FFFFFF
        /** `GlassColors.Ok` and `Warn` */
        private const val CHARGING = 0xFF30D158.toInt()
        private const val LOW = 0xFFFF9F0A.toInt()

        /** How large the bolt is: it gets a little larger than it stays. */
        fun popped(t: Float): Float {
            val p = (t / POP).coerceIn(0f, 1f) - 1f
            return (1f + 4.4f * p * p * p + 3.4f * p * p).coerceAtLeast(0.01f)
        }
    }
}
