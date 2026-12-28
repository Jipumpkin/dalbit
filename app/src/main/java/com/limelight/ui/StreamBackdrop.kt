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
import android.graphics.RectF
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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * What is behind glass that lies over the stream: the game's picture, blurred.
 *
 * The picture is in a layer of its own below the window, where no view can read it. So a small copy of it is taken
 * several times a second, one for all the glass there is, in whatever window that lies. The stream itself is drawn as ever.
 *
 * It goes by demand: drawing with [behind] keeps it going, and it rests when nothing did or in battery saver. While
 * there is no picture, [behind] gives null. All of it belongs to the main thread.
 */
@RequiresApi(31)
class StreamBackdrop(context: Context, private val stream: () -> SurfaceView?) {
    private val power = context.getSystemService(PowerManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val softener = Softener(context.resources.displayMetrics.density)
    private val users = LinkedHashMap<Any, User>()
    private var worker: HandlerThread? = null
    private var workerHandler: Handler? = null
    private var copy: Bitmap? = null

    private var going = false
    /** Counts how often it began: what an earlier time asked for means nothing any more. */
    private var round = 0
    private var closed = false
    private var requested = 0L
    private var failures = 0
    /** How often it was all to be drawn again since something last asked for the picture. */
    private var unasked = 0
    private var stills = 0

    private var picture: BitmapShader? = null
    private var pictureSince = 0L
    private val toScreen = Matrix()
    private val placed = Matrix()
    private val drawn = Matrix()
    private val local = Matrix()
    private val finePlace = Matrix()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var over = 0

    private class User(val softness: Float?, val fine: Boolean, val redraw: () -> Unit) {
        var moves = false
    }

    /** How soft the picture is, in dp. The same for all the glass with words on it, as that needs more than the buttons do. */
    @Volatile var softness = BUTTON_BLUR
        private set
    /** Whether the buttons need one of their own next to it: with the other one they would jump when a notice comes. */
    @Volatile var alsoButtons = false
        private set
    private var buttonPicture: BitmapShader? = null
    /** What the picture there is was made for. */
    private var made: Wanted? = null
    private data class Wanted(val softness: Float, val buttons: Boolean, val fine: Boolean)
    private fun wanted() = Wanted(softness, alsoButtons, alsoFine)

    /** Some of the glass moves: see [hold]. */
    var held = false
        private set
    private var waits = false

    /** Whether [fine] is wanted, too. */
    @Volatile var alsoFine = false
        private set
    private var finePicture: BitmapShader? = null
    /** The same picture twice as sharp and not blurred, nor with its colours made stronger. Null until there is one. Placed by [behind], as [film] is. */
    val fine: BitmapShader? get() = if (alsoFine) finePicture else null
    /** Where the stream is on the canvas. Far away on the sides where there is nothing beside it. */
    val film = RectF()
    private var filmWide = 0f
    private var filmHigh = 0f
    private var more = 0
    private var filmBars = 0

    /** How much there is of the picture: it comes over a moment, so that nothing jumps. */
    val shown: Float get() = if (picture == null) 0f else ((SystemClock.uptimeMillis() - pictureSince) / FADE_MS).coerceIn(0f, 1f)

    /** [redraw] is to draw again all of [user] that uses [behind]. [softness]: null for that of the buttons. [fine]: it uses that, too. */
    fun add(user: Any, softness: Float? = null, fine: Boolean = false, redraw: () -> Unit) {
        val before = users[user]
        users[user] = User(softness, fine, redraw).apply { moves = before?.moves == true }
        settle()
    }

    /** Without anything else that uses it, it is at rest at once. */
    fun remove(user: Any) {
        if (users.remove(user) == null) return
        settle()
        if (users.isNotEmpty() || !going) return
        main.removeCallbacks(next)
        rest()
    }

    /**
     * While glass of [user] [moves] the picture it has will do: a copy is taken by the thread that draws the window, which would be
     * late with the movement. The first one is taken all the same, and one that was only made for other glass will not do.
     */
    fun hold(user: Any, moves: Boolean) {
        val one = users[user] ?: return
        if (one.moves == moves) return
        one.moves = moves
        settle()
    }

    /** One picture for all of them. */
    private fun settle() {
        softness = users.values.mapNotNull { it.softness }.maxOrNull() ?: BUTTON_BLUR
        alsoButtons = softness != BUTTON_BLUR && users.values.any { it.softness == null }
        alsoFine = users.values.any { it.fine }
        held = users.values.any { it.moves }
        if (!waits || held && made == wanted()) return
        waits = false
        if (going) main.post(next)
    }

    private fun redraw() {
        for (one in users.values.toList()) one.redraw()
    }

    /**
     * To be drawn with where [view], which is drawing on [canvas], has glass: shows the picture that is behind it there,
     * under a veil of the colour [over], and nothing outside the stream. [button]: as soft as for the buttons. Good until the next call.
     */
    fun behind(view: View, canvas: Canvas, alpha: Float, over: Int = 0, button: Boolean = false): Paint? {
        unasked = 0
        if (!going && allowed()) {
            going = true
            round++
            main.post(next)
        }
        val shader = (if (button) buttonPicture else null) ?: picture ?: return null
        // The canvas knows how it was moved since the view began to draw, but not where the view is
        @Suppress("DEPRECATION") canvas.getMatrix(drawn)
        placed.reset()
        view.transformMatrixToGlobal(placed)
        placed.preConcat(drawn)
        if (!placed.invert(local)) return null
        local.preConcat(toScreen)
        shader.setLocalMatrix(local)
        finePicture?.let {
            finePlace.set(local)
            finePlace.preTranslate(more.toFloat(), more.toFloat())
            finePlace.preScale(0.5f, 0.5f)
            it.setLocalMatrix(finePlace)
        }
        film.set(more.toFloat(), more.toFloat(), filmWide + more, filmHigh + more)
        local.mapRect(film)
        if (filmBars and 1 == 0) { film.left = -FAR; film.right = FAR }
        if (filmBars and 2 == 0) { film.top = -FAR; film.bottom = FAR }
        paint.shader = shader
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
        buttonPicture = null
        finePicture = null
    }

    private fun allowed() = !closed && power?.isPowerSaveMode != true && stream()?.windowVisibility == View.VISIBLE

    private val next = Runnable {
        val view = stream()
        if (view == null || unasked >= 3 || !allowed()) rest()
        else if (held && picture != null && made == wanted()) waits = true
        else request(view)
    }

    private fun rest() {
        going = false
        waits = false
        unasked = 0
        failures = 0
        // The system may still be writing into it when the next one is asked for
        copy = null
        clear()
    }

    private fun clear() {
        if (picture == null) return
        picture = null
        buttonPicture = null
        finePicture = null
        redraw()
    }

    private fun request(view: SurfaceView) {
        requested = SystemClock.uptimeMillis()
        val round = round
        // So that it can be halved twice with nothing left over: the picture would end up a little too low and too far right
        val w = view.width / SHRINK / 4 * 4
        val h = view.height / SHRINK / 4 * 4
        if (w < 8 || h < 8 || !view.holder.surface.isValid) return arrived(null, round)
        val into = copy?.takeIf { it.width == w && it.height == h }
            ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { copy = it }
        val handler = workerHandler ?: HandlerThread("StreamBackdrop", Process.THREAD_PRIORITY_DEFAULT + Process.THREAD_PRIORITY_LESS_FAVORABLE)
            .also { worker = it; it.start() }.let { Handler(it.looper) }.also { workerHandler = it }
        val bars = bars(view)
        val wanted = wanted()
        try {
            PixelCopy.request(view, into, { result ->
                val soft = if (result == PixelCopy.SUCCESS) softener.soften(into, wanted.softness, bars, wanted.fine, wanted.buttons) else null
                main.post { arrived(soft, round, wanted) }
            }, handler)
        } catch (_: IllegalArgumentException) {
            // The surface went away just now
            arrived(null, round)
        }
    }

    private fun arrived(soft: Softener.Result?, round: Int, wanted: Wanted? = null) {
        if (closed || !going || round != this.round) return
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
            val moved = place(soft)
            val fading = now - pictureSince < FADE_MS + 2 * INTERVAL_MS
            if (soft.changed || picture == null) {
                picture = shader(soft.bitmap)
                buttonPicture = soft.buttons?.let(::shader)
                // Not dark at the edge of the stream: what reads it there mixes it away itself
                finePicture = soft.fine?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }?.apply {
                    if (Build.VERSION.SDK_INT >= 33) filterMode = BitmapShader.FILTER_MODE_LINEAR
                }
            }
            made = wanted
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

    private fun shader(bitmap: Bitmap) = BitmapShader(bitmap, Shader.TileMode.DECAL, Shader.TileMode.DECAL).apply {
        // Inside of another shader the paint does not say so
        if (Build.VERSION.SDK_INT >= 33) filterMode = BitmapShader.FILTER_MODE_LINEAR
    }

    /** Where the stream is on the screen; true if that is new. It may be enlarged and moved. */
    private fun place(soft: Softener.Result): Boolean {
        val view = stream() ?: return false
        more = soft.more
        filmWide = soft.bitmap.width - 2f * more
        filmHigh = soft.bitmap.height - 2f * more
        filmBars = soft.bars
        placed.reset()
        view.transformMatrixToGlobal(placed)
        placed.preScale(view.width.toFloat() / (soft.bitmap.width - 2 * soft.more), view.height.toFloat() / (soft.bitmap.height - 2 * soft.more))
        placed.preTranslate(-soft.more.toFloat(), -soft.more.toFloat())
        if (placed == toScreen) return false
        toScreen.set(placed)
        return true
    }

    /** Whether there is black beside the stream (1), over or under it (2), or both (3). */
    private fun bars(view: View): Int {
        placed.reset()
        view.transformMatrixToGlobal(placed)
        val at = RectF(0f, 0f, view.width.toFloat(), view.height.toFloat())
        placed.mapRect(at)
        val root = view.rootView
        placed.reset()
        root.transformMatrixToGlobal(placed)
        val all = RectF(0f, 0f, root.width.toFloat(), root.height.toFloat())
        placed.mapRect(all)
        return (if (at.left > all.left + 2 || at.right < all.right - 2) 1 else 0) or (if (at.top > all.top + 2 || at.bottom < all.bottom - 2) 2 else 0)
    }

    /** Halves the copy twice more and blurs it. A copy as small as that would let small lights flicker. For one thread only. */
    internal class Softener(private val density: Float) {
        /** [more]: how many pixels there are around the stream's own, for the black at the sides [bars]. [fine]: twice as sharp and without those. [buttons]: as [bitmap], but as soft as for the buttons. */
        class Result(val bitmap: Bitmap, val changed: Boolean, val more: Int, val bars: Int, val fine: Bitmap?, val buttons: Bitmap?)

        /** Twice a box this far to each side is about as soft as a blur of [blur] dp. */
        private fun reach(blur: Float) = ((sqrt(6 * (blur * density / (4 * SHRINK)).let { it * it } + 1) - 1) / 2).roundToInt().coerceAtLeast(1)

        private var reach = 0
        private var bars = 0
        private var full = IntArray(0)
        private var half = IntArray(0)
        private var small = IntArray(0)
        private var before = IntArray(0)
        private var work = IntArray(0)
        private var w = 0
        private var h = 0
        private var wide = 0
        private var high = 0
        private var around = IntArray(0)
        /** Three, as the one on the screen and the one before it may still be read. */
        private var ring = emptyArray<Bitmap>()
        /** As [ring], but only there when it is asked for. */
        private var fineRing = emptyArray<Bitmap>()
        private var buttonRing = emptyArray<Bitmap>()
        private var at = 0
        /** Whether the picture before has a fine one. */
        private var hadFine = false
        private var hadButtons = false

        /**
         * @param bars see [StreamBackdrop.bars]. The black goes into the blur, which else ends in a sharp line there
         * @param fine whether [Result.fine] is wanted
         * @param buttons whether [Result.buttons] is wanted
         */
        fun soften(copy: Bitmap, blur: Float = BUTTON_BLUR, bars: Int = 0, fine: Boolean = false, buttons: Boolean = false): Result {
            val reach = reach(blur)
            val less = reach(BUTTON_BLUR)
            // Both lie in the same place, so they have the same room around them
            val more = if (bars == 0) 0 else 2 * (if (buttons) max(reach, less) else reach) + 1
            if (copy.width / 4 != w || copy.height / 4 != h || copy.width * copy.height != full.size) {
                w = copy.width / 4
                h = copy.height / 4
                full = IntArray(copy.width * copy.height)
                half = IntArray(4 * w * h)
                small = IntArray(w * h)
                before = IntArray(w * h)
                fineRing = emptyArray()
                wide = 0
            }
            if (wide != w + 2 * more || high != h + 2 * more) {
                wide = w + 2 * more
                high = h + 2 * more
                around = IntArray(wide * high)
                work = IntArray(wide * high)
                ring = Array(3) { Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888) }
                buttonRing = emptyArray()
                this.reach = 0
            }
            // As they lie in memory: getPixels would convert each one
            copy.copyPixelsToBuffer(java.nio.IntBuffer.wrap(full))
            halve(full, copy.width, half, 2 * w, 2 * h)
            halve(half, 2 * w, small, w, h, SATURATION)
            if (reach == this.reach && bars == this.bars && (hadFine || !fine) && (hadButtons || !buttons) && small.contentEquals(before)) {
                return Result(ring[at], false, more, bars, if (fine) fineRing[at] else null, if (buttons) buttonRing[at] else null)
            }
            this.reach = reach
            this.bars = bars
            small.copyInto(before)
            at = (at + 1) % ring.size
            smear(ring[at], more, reach)
            hadButtons = buttons
            if (buttons) {
                if (buttonRing.isEmpty()) buttonRing = Array(ring.size) { Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888) }
                smear(buttonRing[at], more, less)
            }
            hadFine = fine
            if (fine) {
                if (fineRing.isEmpty()) fineRing = Array(ring.size) { Bitmap.createBitmap(2 * w, 2 * h, Bitmap.Config.ARGB_8888) }
                fineRing[at].copyPixelsFromBuffer(java.nio.IntBuffer.wrap(half))
            }
            return Result(ring[at], true, more, bars, if (fine) fineRing[at] else null, if (buttons) buttonRing[at] else null)
        }

        private fun smear(into: Bitmap, more: Int, reach: Int) {
            if (more == 0) small.copyInto(around) else surround(small, w, h, around, more, bars)
            repeat(2) {
                // Each turns the picture on its side, so the second one does the other direction
                smooth(around, work, wide, high, reach)
                smooth(work, around, high, wide, reach)
            }
            into.copyPixelsFromBuffer(java.nio.IntBuffer.wrap(around))
        }
    }

    companion object {
        /** At most this many copies in a second. 30 made the buttons' own frames a sixth longer, 20 a tenth. 15 if a stream needs it. */
        private const val PER_SECOND = 20
        private const val INTERVAL_MS = 1000L / PER_SECOND
        private const val STILL_MS = 100L
        private const val RETRY_MS = 500L
        private const val FADE_MS = 200f
        /** The copy has this much fewer pixels each way than the stream has on the screen. */
        private const val SHRINK = 4
        private const val FAR = 1e6f
        /** For the buttons of the Control Deck. What has words on it takes more. */
        const val BUTTON_BLUR = 8f
        private const val SATURATION = 346 // 135% of 256

        /**
         * Whether "Button glass" is offered in the settings. Blurred glass makes a moved stick's frames a third longer and takes
         * four times the processor (tablet, 2026-12-26), which is why clear glass is what one has without choosing.
         */
        @JvmStatic
        fun isOffered(): Boolean = Build.VERSION.SDK_INT >= 31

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

        /** [from] with [more] pixels around it: black where there are [bars], else as at the edge. */
        internal fun surround(from: IntArray, w: Int, h: Int, into: IntArray, more: Int, bars: Int) {
            val black = 0xFF000000.toInt()
            val wide = w + 2 * more
            for (y in 0 until h + 2 * more) {
                val row = y * wide
                val down = (y - more).coerceIn(0, h - 1)
                if (bars and 2 != 0 && down != y - more) {
                    into.fill(black, row, row + wide)
                    continue
                }
                from.copyInto(into, row + more, down * w, down * w + w)
                into.fill(if (bars and 1 != 0) black else from[down * w], row, row + more)
                into.fill(if (bars and 1 != 0) black else from[down * w + w - 1], row + more + w, row + wide)
            }
        }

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
