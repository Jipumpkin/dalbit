// Drawn as TintDrawable draws the button and the tiles. The shape comes from ui/glass/MenuMotion.kt.
package com.limelight.ui.tint

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.ImageView
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.limelight.ui.glass.GlassLook
import kotlin.math.roundToInt

/** What a round button on the stream is on its way to becoming the dock: the ground of both, with the button's mark on it at first. */
@SuppressLint("ViewConstructor")
internal class TintDrop(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = GlassLook.line(Color(0x1FFFFFFF)).toArgb()
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = line
        style = Paint.Style.STROKE
        strokeWidth = GlassLook.lineWide(0.5f) * d
    }
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, 0f, 0f, 14 * d, 0x29FFFFFF, 0xFFFFFF, Shader.TileMode.CLAMP)
        style = Paint.Style.STROKE
        strokeWidth = d
    }
    private val top = Matrix()
    private var box = Rect.Zero
    private var r = 0f
    private var solid = 0f
    private var own = 0f
    private var from: View? = null
    private var mark: Drawable? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility = INVISIBLE
    }

    /** @param own how much of the mark of [button] there is */
    fun show(box: Rect, r: Float, solid: Float, own: Float, button: View) {
        this.box = box
        this.r = r
        this.solid = solid
        this.own = own
        if (from !== button) {
            from = button
            // The button goes on drawing its own
            mark = (button as? ImageView)?.let { b ->
                b.drawable?.constantState?.newDrawable(resources)?.mutate()?.apply { b.imageTintList?.let(::setTintList) }
            }
        }
        visibility = if (solid > 0f) VISIBLE else INVISIBLE
        invalidate()
    }

    fun hide() {
        visibility = INVISIBLE
        from = null
        mark = null
    }

    override fun onDraw(canvas: Canvas) {
        // As TintDrawable draws it
        fill.color = GlassLook.tint(Dock.FILL)
        fill.alpha = (fill.alpha * solid).toInt()
        rim.alpha = ((line ushr 24) * solid).toInt()
        sheen.alpha = (255 * solid).toInt()
        // Half a line in, as the button's own
        val i = rim.strokeWidth / 2
        canvas.drawRoundRect(box.left + i, box.top + i, box.right - i, box.bottom - i, r - i, r - i, fill)
        canvas.drawRoundRect(box.left + i, box.top + i, box.right - i, box.bottom - i, r - i, r - i, rim)
        top.setTranslate(0f, box.top)
        sheen.shader.setLocalMatrix(top)
        canvas.drawRoundRect(box.left + i, box.top + i, box.right - i, box.bottom - i, r - i, r - i, sheen)
        val m = mark ?: return
        val button = from ?: return
        if (own <= 0f) return
        // As large as on the button, and larger while that is pressed
        val w = (button.width - button.paddingLeft - button.paddingRight) * button.scaleX / 2
        val h = (button.height - button.paddingTop - button.paddingBottom) * button.scaleY / 2
        val c = box.center
        m.setBounds((c.x - w).roundToInt(), (c.y - h).roundToInt(), (c.x + w).roundToInt(), (c.y + h).roundToInt())
        m.alpha = (255 * own * solid).toInt()
        m.draw(canvas)
    }
}
