// The look is ui-prototype/2차/dock ("한 판 유리"), its rim and shadow are those of the buttons on the stream (DeckGlass).
package com.limelight.ui.tint

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import com.limelight.binding.input.advance_setting.element.DeckGlass
import com.limelight.ui.StreamBackdrop
import com.limelight.ui.glass.GlassLook
import com.limelight.ui.glass.mixed
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What a piece of the dock's glass is painted with. White words on it can be read over any picture: [dim] is how dark it makes that,
 * [clearDim] the same at the clearest ([GlassLook.dim]). [flat] is the tint that stands in for it while there is no picture.
 */
internal enum class DockLook(private val fill: Color, private val dim: Float, private val clearDim: Float, private val thinner: Float, private val flat: Int) {
    PLAIN(Color(20, 20, 23, 138), 0.30f, 0.45f, 0.5f, Dock.FILL),
    DANGER(Color(214, 52, 44, 158), 0.60f, 0.60f, 0.2f, 0xCC781C18.toInt()),
    WARN(Color(190, 112, 8, 158), 0.60f, 0.60f, 0.2f, 0xCC6E4208.toInt());

    /** Over the picture, of which there is [shown]. */
    fun paint(shown: Float): Color {
        // The plain one is what the button is on the stream; the others do not get clearer, as white words are on them
        val tint = if (this == PLAIN) Color(GlassLook.tint(flat)) else GlassLook.paint(Color(flat), Color(flat).copy(alpha = 1f), 0f)
        if (shown <= 0f) return tint
        val glass = GlassLook.paint(fill, Color(flat).copy(alpha = 1f), thinner).compositeOver(Color.Black.copy(alpha = GlassLook.dim(dim, clearDim)))
        return mixed(tint, glass, shown.coerceAtMost(1f))
    }
}

/**
 * The glass of the quick menu over a stream: one pane under all the tiles, and the pills over them. The game shows through it
 * blurred. It is not drawn into bitmaps, as the pane changes its size on every frame while it grows out of a button.
 */
@RequiresApi(31)
internal class DockGlass(context: Context, private val backdrop: StreamBackdrop) {
    private val density = context.resources.displayMetrics.density
    private val deck = DeckGlass(density)
    private val edges = HashMap<Int, Bitmap>()
    private var bold = 0f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    // Its pieces meet: with soft edges there would be lines between them
    private val copy = Paint(Paint.FILTER_BITMAP_FLAG)
    private val from = Rect()
    private val to = RectF()

    /** [redraw] is to draw again all of the glass. */
    fun open(redraw: () -> Unit) {
        if (bold != GlassLook.bold) edges.clear()
        bold = GlassLook.bold
        backdrop.softness = GlassLook.haze(BLUR).coerceAtLeast(1f)
        backdrop.add(this, redraw)
    }

    /** It [moves] over the stream or changes its size. */
    fun moves(moves: Boolean) {
        backdrop.held = moves
    }

    fun close() {
        backdrop.held = false
        backdrop.softness = StreamBackdrop.BUTTON_BLUR
        backdrop.remove(this)
    }

    /**
     * Draws a piece with the corners [corner] on [view], which [canvas] is of. [radius]: the corners it has at rest, which its edge
     * is made for. [far]: how far it is from being the tint of a button.
     */
    fun draw(canvas: Canvas, view: View, l: Float, t: Float, r: Float, b: Float, corner: Float, radius: Float, look: DockLook,
             alpha: Float = 1f, far: Float = 1f) {
        val round = min(corner, min(r - l, b - t) / 2)
        if (round <= 0f || alpha <= 0f) return
        // Painted over there is nothing to be seen through it
        val shown = if (GlassLook.haze(BLUR) <= 0f) far else {
            val picture = if (far > 0f) backdrop.behind(view, canvas, alpha * far) else null
            if (picture != null) canvas.drawRoundRect(l, t, r, b, round, round, picture)
            if (picture == null) 0f else backdrop.shown * far
        }
        val paint = look.paint(shown)
        fill.color = paint.copy(alpha = paint.alpha * alpha).toArgb()
        canvas.drawRoundRect(l, t, r, b, round, round, fill)
        if (far > 0f) edge(canvas, l, t, r, b, round, radius, alpha * far)
    }

    /** The rim and the shadow: the corners as they are, and what is between them stretched. */
    private fun edge(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, round: Float, radius: Float, alpha: Float) {
        val bitmap = edges.getOrPut(radius.roundToInt()) { deck.edge(radius.roundToInt().toFloat()) }
        copy.alpha = (255 * alpha.coerceIn(0f, 1f)).roundToInt()
        // One corner with the shadow around it, and as large as it is to be
        val part = (bitmap.width - DeckGlass.EDGE_MIDDLE) / 2
        val size = part * round / radius.roundToInt()
        val out = size - round
        val x = floatArrayOf(l - out, l - out + size, r + out - size, r + out)
        val y = floatArrayOf(t - out, t - out + size, b + out - size, b + out)
        val at = intArrayOf(0, part, part + DeckGlass.EDGE_MIDDLE, bitmap.width)
        for (i in 0..2) for (j in 0..2) {
            if (i == 1 && j == 1 || x[i + 1] <= x[i] || y[j + 1] <= y[j]) continue
            from.set(at[i], at[j], at[i + 1], at[j + 1])
            to.set(x[i], y[j], x[i + 1], y[j + 1])
            canvas.drawBitmap(bitmap, from, to, copy)
        }
    }

    /** The ground of a pill, which draws itself on [view]. One of several lines has the corners of the pane: words reach into rounder ones. */
    fun pill(view: View, look: DockLook): Drawable = object : Drawable() {
        override fun draw(canvas: Canvas) {
            val b = bounds
            val r = min(min(b.width(), b.height()) / 2f, CORNER * density)
            draw(canvas, view, b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), r, r, look)
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    companion object {
        /** In dp. More than the buttons have, as there are words on it. */
        const val BLUR = 14f
        /** The corners of the pane, in dp, and how far it reaches beyond the tiles. */
        const val CORNER = 32
        const val ROOM = 6
    }
}
