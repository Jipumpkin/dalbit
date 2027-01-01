// No reference: nothing in Kyant's catalog or DELOS-STREAM changes its colour while it is seen.
package com.limelight.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.limelight.ui.glass.liquid.GlassMoves
import kotlin.math.hypot

/**
 * A colour that soaks in when it changes: the new one spreads over the old from one point ([origin]), with a soft edge. When it
 * changes back on the way, the edge goes back to where it came from. Read while drawing only, so nothing is composed or measured
 * on the way.
 */
@Stable
internal class Ink(color: Color, private val origin: DrawScope.() -> Offset) {
    /** The one that spreads, and what it spreads over. */
    var over by mutableStateOf(color)
        private set
    var under by mutableStateOf(color)
        private set
    private val way = Animatable(1f)

    /** True while the new colour is still soaking in. */
    val busy: Boolean get() = way.value < 1f

    /** How far the edge has got, in parts of the way to the farthest corner: the new colour is there where it is [Soft] behind. */
    val edge: Float get() = way.value * (1f + Soft)

    /** How bright the light is that goes along with the edge. */
    val front: Float get() = 0.12f * part(way.value, 0f, 0.2f) * (1f - part(way.value, 0.6f, 1f))

    suspend fun soak(color: Color) {
        if (color == over && way.value >= 1f) return
        val release = GlassMoves.hold()
        try {
            if (color != over) {
                if (way.value < 1f && color == under) {
                    way.animateTo(0f, tween((Time * way.value).toInt(), easing = FastOutSlowInEasing))
                    over = color
                    way.snapTo(1f)
                    return
                }
                under = lerp(under, over, way.value)
                over = color
                way.snapTo(0f)
                // The answer that changes it comes with the first frames of a screen, which are late
                steadyFrames()
            }
            way.animateTo(1f, tween(Time, easing = FastOutSlowInEasing))
        } finally {
            release()
        }
    }

    /** The colour at [r] parts of the way to the farthest corner. */
    fun at(r: Float): Color = lerp(over, under, part(r, edge - Soft, edge))

    fun DrawScope.brush(): Brush {
        val from = origin()
        return brush(from, hypot(maxOf(from.x, size.width - from.x), maxOf(from.y, size.height - from.y)))
    }

    /** For a surface whose farthest corner is [far] from where the colour comes from. */
    fun brush(from: Offset, far: Float): Brush = spread(from, far) { lerp(over, under, it) } ?: SolidColor(over)

    /** The light along the edge of the new colour, to be added. */
    fun light(from: Offset, far: Float): Brush? {
        val most = front
        return if (most <= 0f) null else spread(from, far) { Color.White.copy(alpha = most * 4f * it * (1f - it)) }
    }

    /** [at] gets 0 where the new colour is and 1 where it has not come yet. Null when it is everywhere. */
    private fun spread(from: Offset, far: Float, at: (Float) -> Color): Brush? {
        if (way.value >= 1f) return null
        val edge = edge
        return Brush.radialGradient(
            *Array(Steps + 1) { val r = it / Steps.toFloat(); r to at(part(r, edge - Soft, edge)) },
            center = from,
            radius = far.coerceAtLeast(1f),
        )
    }

    companion object {
        private const val Time = 1100
        /** How wide the edge is, in parts of the way to the farthest corner. */
        const val Soft = 0.7f
        private const val Steps = 8
    }
}

/** What is white in this has [color] instead, and a change of it soaks in. [bleed]: how far what is drawn reaches beyond the bounds. */
@Composable
internal fun Modifier.inked(color: Color, bleed: Dp = 0.dp, origin: DrawScope.() -> Offset): Modifier {
    val ink = remember { Ink(color, origin) }
    LaunchedEffect(color) { ink.soak(color) }
    val paint = remember { Paint() }
    return drawWithContent {
        val area = Rect(Offset.Zero, size).inflate(bleed.toPx())
        drawContext.canvas.saveLayer(area, paint)
        drawContent()
        drawRect(with(ink) { brush() }, area.topLeft, area.size, blendMode = BlendMode.SrcIn)
        drawContext.canvas.restore()
    }
}
