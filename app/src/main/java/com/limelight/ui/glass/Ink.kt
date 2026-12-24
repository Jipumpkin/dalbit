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
import kotlin.math.hypot

/**
 * A colour that soaks in when it changes: the new one spreads over the old from one point ([origin]), with a soft edge.
 * Read while drawing only, so nothing is composed or measured on the way.
 */
@Stable
internal class Ink(color: Color, private val origin: DrawScope.() -> Offset) {
    var color by mutableStateOf(color)
        private set
    private var before by mutableStateOf(color)
    private val way = Animatable(1f)

    /** What was there before the change that is under way. */
    val old: Color get() = if (way.value < 1f) before else color

    fun set(color: Color) {
        this.color = color
        before = color
    }

    suspend fun soak(color: Color) {
        if (color != this.color) {
            before = lerp(before, this.color, way.value)
            this.color = color
            way.snapTo(0f)
            // The answer that changes it comes with the first frames of a screen, which are late
            steadyFrames()
        }
        way.animateTo(1f, Soak)
    }

    fun DrawScope.brush(): Brush = spread { lerp(color, before, it) } ?: SolidColor(color)

    /** A light that goes along with the edge of the new colour. */
    fun DrawScope.drawFront() {
        val p = way.value
        if (p <= 0f || p >= 1f) return
        val most = 0.12f * part(p, 0f, 0.2f) * (1f - part(p, 0.6f, 1f))
        spread { Color.White.copy(alpha = most * 4f * it * (1f - it)) }?.let { drawRect(it, blendMode = BlendMode.Plus) }
    }

    /** [at] gets 0 where the new colour is and 1 where it has not come yet. Null when it is everywhere. */
    private fun DrawScope.spread(at: (Float) -> Color): Brush? {
        val p = way.value
        if (p >= 1f) return null
        val from = origin()
        val edge = p * (1f + Soft)
        return Brush.radialGradient(
            *Array(Steps + 1) { val r = it / Steps.toFloat(); r to at(part(r, edge - Soft, edge)) },
            center = from,
            radius = hypot(maxOf(from.x, size.width - from.x), maxOf(from.y, size.height - from.y)).coerceAtLeast(1f),
        )
    }

    private companion object {
        val Soak = tween<Float>(1100, easing = FastOutSlowInEasing)
        /** How wide the edge is, in parts of the way to the farthest corner. */
        const val Soft = 0.7f
        const val Steps = 8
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
