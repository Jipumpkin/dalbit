package com.limelight.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import androidx.annotation.RequiresApi
import androidx.preference.PreferenceManager
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * What is behind glass that lies over the stream: the game's picture, blurred.
 *
 * The picture is in a layer of its own below the window, where no view can read it. So a small copy of it is taken
 * several times a second, one for all the glass there is. The stream itself is drawn as ever.
 *
 * It goes by demand: drawing with [behind] keeps it going, and it rests when nothing did or in battery saver. While
 * there is no picture, [behind] gives null and the glass is clear. All of it belongs to the main thread.
 *
 * [redraw] is to draw again everything that uses [behind].
 */
@RequiresApi(31)
class StreamBackdrop(context: Context, private val stream: () -> SurfaceView?, private val redraw: () -> Unit) {
    private val power = context.getSystemService(PowerManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val softener = Softener(context.resources.displayMetrics.density)
    private var worker: HandlerThread? = null
    private var workerHandler: Handler? = null
    private var copy: Bitmap? = null

    private var going = false
    private var closed = false
    private var requested = 0L
    private var failures = 0
    /** How often it was all to be drawn again since something last asked for the picture. */
    private var unasked = 0
    private var stills = 0

    private var picture: BitmapShader? = null
    private var pictureSince = 0L
    private val toWindow = Matrix()
    private val placed = Matrix()
    private val local = Matrix()
    private val spot = IntArray(2)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var over = 0

    /**
     * To be drawn with where [view], which is drawing on [canvas], has glass: shows the picture that is behind it there,
     * under a veil of the colour [over], and nothing outside the stream. Good until the next call.
     */
    fun behind(view: View, canvas: Canvas, alpha: Float, over: Int = 0): Paint? {
        unasked = 0
        if (!going && allowed()) {
            going = true
            main.post(next)
        }
        val shader = picture ?: return null
        // The canvas knows how it was moved since the view began to draw, but not where the view is
        @Suppress("DEPRECATION") canvas.getMatrix(placed)
        view.getLocationInWindow(spot)
        placed.postTranslate(spot[0].toFloat(), spot[1].toFloat())
        if (!placed.invert(local)) return null
        local.preConcat(toWindow)
        shader.setLocalMatrix(local)
        paint.shader = shader
        val shown = ((SystemClock.uptimeMillis() - pictureSince) / FADE_MS).coerceIn(0f, 1f)
        paint.alpha = (255 * alpha.coerceIn(0f, 1f) * shown).roundToInt()
        if (over != this.over) {
            this.over = over
            paint.colorFilter = if (Color.alpha(over) == 0) null else PorterDuffColorFilter(over, PorterDuff.Mode.SRC_ATOP)
        }
        return paint
    }

    fun close() {
        closed = true
        main.removeCallbacks(next)
        worker?.quitSafely()
        picture = null
    }

    private fun allowed() = !closed && power?.isPowerSaveMode != true && stream()?.windowVisibility == View.VISIBLE

    private val next = Runnable {
        val view = stream()
        if (view == null || unasked >= 3 || !allowed()) rest() else request(view)
    }

    private fun rest() {
        going = false
        unasked = 0
        failures = 0
        clear()
    }

    private fun clear() {
        if (picture == null) return
        picture = null
        redraw()
    }

    private fun request(view: SurfaceView) {
        requested = SystemClock.uptimeMillis()
        val w = view.width / SHRINK
        val h = view.height / SHRINK
        if (w < 8 || h < 8 || !view.holder.surface.isValid) return arrived(null)
        val into = copy?.takeIf { it.width == w && it.height == h }
            ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { copy = it }
        val handler = workerHandler ?: HandlerThread("StreamBackdrop", Process.THREAD_PRIORITY_DEFAULT + Process.THREAD_PRIORITY_LESS_FAVORABLE)
            .also { worker = it; it.start() }.let { Handler(it.looper) }.also { workerHandler = it }
        try {
            PixelCopy.request(view, into, { result ->
                val soft = if (result == PixelCopy.SUCCESS) softener.soften(into) else null
                main.post { arrived(soft) }
            }, handler)
        } catch (_: IllegalArgumentException) {
            // The surface went away just now
            arrived(null)
        }
    }

    private fun arrived(soft: Softener.Result?) {
        if (closed) return
        var pause = INTERVAL_MS
        if (soft == null) {
            // Not yet a picture, or no longer one
            if (++failures >= 3) {
                clear()
                pause = RETRY_MS
            }
        } else {
            failures = 0
            val now = SystemClock.uptimeMillis()
            if (picture == null) pictureSince = now
            val moved = place(soft.bitmap)
            val fading = now - pictureSince < FADE_MS + 2 * INTERVAL_MS
            if (soft.changed || picture == null) {
                picture = BitmapShader(soft.bitmap, Shader.TileMode.DECAL, Shader.TileMode.DECAL)
            }
            if (soft.changed || moved || fading) stills = 0 else stills++
            // A still picture is looked at less often. Now and then it is drawn all the same, to see if anything asks for it
            if (stills == 0 || stills % 10 == 0) {
                unasked++
                redraw()
            }
            if (stills > 0) pause = STILL_MS
        }
        main.postDelayed(next, max(0L, requested + pause - SystemClock.uptimeMillis()))
    }

    /** Where the stream is in the window; true if that is new. It may be enlarged and moved. */
    private fun place(soft: Bitmap): Boolean {
        val view = stream() ?: return false
        var across = view.width.toFloat() / soft.width
        var down = view.height.toFloat() / soft.height
        var part: View? = view
        while (part != null) {
            across *= part.scaleX
            down *= part.scaleY
            part = part.parent as? View
        }
        view.getLocationInWindow(spot)
        placed.setScale(across, down)
        placed.postTranslate(spot[0].toFloat(), spot[1].toFloat())
        if (placed == toWindow) return false
        toWindow.set(placed)
        return true
    }

    /** Halves the copy twice more and blurs it. A copy as small as that would let small lights flicker. For one thread only. */
    internal class Softener(density: Float) {
        class Result(val bitmap: Bitmap, val changed: Boolean)

        /** Twice a box this far to each side is about as soft as a blur of 8 dp. */
        private val reach = ((sqrt(6 * (BLUR_DP * density / (4 * SHRINK)).let { it * it } + 1) - 1) / 2).roundToInt().coerceAtLeast(1)
        private var full = IntArray(0)
        private var half = IntArray(0)
        private var small = IntArray(0)
        private var before = IntArray(0)
        private var work = IntArray(0)
        private var w = 0
        private var h = 0
        /** Three, as the one on the screen and the one before it may still be read. */
        private var ring = emptyArray<Bitmap>()
        private var at = 0

        fun soften(copy: Bitmap): Result {
            if (copy.width / 4 != w || copy.height / 4 != h || copy.width * copy.height != full.size) {
                w = copy.width / 4
                h = copy.height / 4
                full = IntArray(copy.width * copy.height)
                half = IntArray(4 * w * h)
                small = IntArray(w * h)
                before = IntArray(w * h)
                work = IntArray(w * h)
                ring = Array(3) { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }
            }
            // As they lie in memory: getPixels would convert each one
            copy.copyPixelsToBuffer(java.nio.IntBuffer.wrap(full))
            halve(full, copy.width, half, 2 * w, 2 * h)
            halve(half, 2 * w, small, w, h, SATURATION)
            if (small.contentEquals(before)) return Result(ring[at], false)
            small.copyInto(before)
            repeat(2) {
                // Each turns the picture on its side, so the second one does the other direction
                smooth(small, work, w, h, reach)
                smooth(work, small, h, w, reach)
            }
            at = (at + 1) % ring.size
            ring[at].copyPixelsFromBuffer(java.nio.IntBuffer.wrap(small))
            return Result(ring[at], true)
        }
    }

    companion object {
        /**
         * Whether "Button glass" is offered in the settings. The blurred glass is ready, but what it costs a real stream
         * was not measured yet (2026-12-26, docs/ui/애플-2차-분석.md, H2). Until then [PREF_TRY] shows it on one device.
         */
        private const val OFFERED = false
        const val PREF_TRY = "dalbit_debug_blur"

        /** At most this many copies in a second. 30 made the buttons' own frames a sixth longer, 20 a tenth. 15 if a stream needs it. */
        private const val PER_SECOND = 20
        private const val INTERVAL_MS = 1000L / PER_SECOND
        private const val STILL_MS = 100L
        private const val RETRY_MS = 500L
        private const val FADE_MS = 200f
        /** The copy has this much fewer pixels each way than the stream has on the screen. */
        private const val SHRINK = 4
        private const val BLUR_DP = 8f
        private const val SATURATION = 346 // 135% of 256

        @JvmStatic
        fun isOffered(context: Context): Boolean = Build.VERSION.SDK_INT >= 31 &&
            (OFFERED || PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PREF_TRY, false))

        /** Averages four pixels into one, and makes the colours [strength] / 256 as strong. Red is in the lowest byte, as in a bitmap's memory. */
        internal fun halve(from: IntArray, fromWidth: Int, into: IntArray, w: Int, h: Int, strength: Int = 256) {
            for (y in 0 until h) {
                var i = 2 * y * fromWidth
                for (x in 0 until w) {
                    val a = from[i]
                    val b = from[i + 1]
                    val c = from[i + fromWidth]
                    val d = from[i + fromWidth + 1]
                    i += 2
                    val redBlue = (a and 0xFF00FF) + (b and 0xFF00FF) + (c and 0xFF00FF) + (d and 0xFF00FF)
                    val red = (redBlue and 0xFFFF) shr 2
                    val blue = redBlue ushr 18
                    val green = ((a ushr 8 and 0xFF) + (b ushr 8 and 0xFF) + (c ushr 8 and 0xFF) + (d ushr 8 and 0xFF)) shr 2
                    into[y * w + x] = if (strength == 256) 0xFF000000.toInt() or (blue shl 16) or (green shl 8) or red else {
                        val light = (54 * red + 183 * green + 19 * blue) shr 8
                        0xFF000000.toInt() or (strong(blue, light, strength) shl 16) or (strong(green, light, strength) shl 8) or strong(red, light, strength)
                    }
                }
            }
        }

        private fun strong(part: Int, light: Int, strength: Int) = min(255, max(0, light + ((part - light) * strength shr 8)))

        /** A box blur along the rows of [from], which come out as the columns of [into]. */
        internal fun smooth(from: IntArray, into: IntArray, w: Int, h: Int, reach: Int) {
            val share = 65536 / (2 * reach + 1) + 1
            for (y in 0 until h) {
                val row = y * w
                val first = from[row]
                val last = from[row + w - 1]
                // Two colours in one sum: each stays below 65536
                var redBlue = (first and 0xFF00FF) * (reach + 1)
                var green = (first ushr 8 and 0xFF) * (reach + 1)
                for (x in 1..reach) {
                    val p = from[row + min(x, w - 1)]
                    redBlue += p and 0xFF00FF
                    green += p ushr 8 and 0xFF
                }
                for (x in 0 until w) {
                    into[x * h + y] = 0xFF000000.toInt() or
                        ((redBlue ushr 16) * share ushr 16 shl 16) or (green * share ushr 16 shl 8) or ((redBlue and 0xFFFF) * share ushr 16)
                    val comes = if (x + reach + 1 < w) from[row + x + reach + 1] else last
                    val goes = if (x >= reach) from[row + x - reach] else first
                    redBlue += (comes and 0xFF00FF) - (goes and 0xFF00FF)
                    green += (comes ushr 8 and 0xFF) - (goes ushr 8 and 0xFF)
                }
            }
        }
    }
}
