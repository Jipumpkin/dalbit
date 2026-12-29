// 참고: 사용자가 고른 "스며들기"(ScreenMotion.kt)를 화면 안에서 작게 쓴다. 그림으로 움직이는 방식도 그 파일과 같다.
package com.limelight.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastRoundToInt
import com.limelight.ui.glass.liquid.GlassMoves
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * When [key] changes, what this shows fades and the new content rises a little into its place; the other way round with
 * [back]. Another change on the way goes on from what is to be seen.
 *
 * What goes away is only a picture of it: it is out of the composition at once, takes no touches and is not drawn again.
 * Content that stays the same nodes has to be in a `key(key)`, or the picture changes with it.
 *
 * @param haze for a word beside others that stay: it does not rise, but comes and goes this blurred, as the text of a menu does.
 */
@Composable
internal fun Modifier.melt(key: Any?, back: Boolean = false, spring: AnimationSpec<Float> = MeltSpring, haze: Dp = 0.dp, bleed: Dp = Bleed): Modifier {
    val context = LocalGraphicsContext.current
    val scope = rememberCoroutineScope()
    val melt = remember(context, scope, spring, haze, bleed) { Melt(context, scope, spring, haze, bleed, key) }
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    // After the new content is there and before it is drawn: the last picture is still the old one
    SideEffect { melt.change(key, back, density, direction) }
    DisposableEffect(melt) { onDispose(melt::release) }
    // The content in a layer of its own, or each step of the way would draw it again
    return with(melt) { this@melt.around().graphicsLayer().content() }
}

/**
 * Fades this with the shadows of its glass. A layer as large as this would cut them off while it is not opaque.
 * It holds a picture: never put one result on two elements.
 */
@Composable
internal fun Modifier.fade(alpha: () -> Float): Modifier {
    val picture = rememberGraphicsLayer()
    return drawWithContent {
        val a = alpha()
        picture.alpha = a
        // Kept as it is while only the alpha changes
        picture.compositingStrategy = if (a < 1f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
        drawContent()
    }
        .graphicsLayer()
        .drawWithContent {
            recordInto(picture)
            drawLayer(picture)
        }
}

/**
 * [content] for [value] while there is one. It fades in, rising by [rise], and fades out with the shadows of its glass; on its way
 * out it still shows the last value. Turned round midway, it goes on from where it is.
 */
@Composable
internal fun <T : Any> Appear(value: T?, modifier: Modifier = Modifier, rise: Dp = 0.dp, content: @Composable (T) -> Unit) {
    var last by remember { mutableStateOf(value) }
    if (value != null && value != last) last = value
    val here = remember { Animatable(if (value != null) 1f else 0f) }
    val gone by remember { derivedStateOf { here.value == 0f } }
    LaunchedEffect(value != null) { here.animateTo(if (value != null) 1f else 0f, QuickSpring) }
    val shown = value ?: last
    if (shown == null || value == null && gone) return
    Box(modifier.graphicsLayer { translationY = (rise.toPx() * (1f - here.value)).fastRoundToInt().toFloat() }.fade { here.value }) {
        content(shown)
    }
}

private fun ContentDrawScope.recordInto(picture: GraphicsLayer, bleedDp: Dp = Bleed) {
    val bleed = bleedDp.roundToPx()
    picture.record(IntSize(size.width.toInt() + bleed * 2, size.height.toInt() + bleed * 2)) {
        if (bleed > 0) translate(bleed.toFloat(), bleed.toFloat()) { this@recordInto.drawContent() }
        else this@recordInto.drawContent()
    }
    picture.topLeft = IntOffset(-bleed, -bleed)
}

private val MeltSpring = calmSpring(0.3f)
/** For what changes often, or is small. */
internal val QuickSpring = calmSpring(0.22f)
private val Rise = 10.dp
/** Room around the content for the shadows of its glass: a picture that is not opaque ends at its edges. */
private val Bleed = 40.dp

@Stable
private class Melt(
    private val context: GraphicsContext, private val scope: CoroutineScope, private val spring: AnimationSpec<Float>,
    private val haze: Dp, private val bleed: Dp, private var key: Any?,
) {
    private var now by mutableStateOf(context.createGraphicsLayer())
    private var before: GraphicsLayer? by mutableStateOf(null)
    private var p by mutableFloatStateOf(1f)
    private var back = false
    private var run: Job? = null
    private var lease: (() -> Unit)? = null

    fun change(key: Any?, back: Boolean, density: Density, direction: LayoutDirection) {
        if (key == this.key) return
        this.key = key
        val last = now
        if (last.size == IntSize.Zero) return
        val gone = before
        before = if (gone == null) last else context.createGraphicsLayer().apply {
            record(density, direction, last.size) {
                translate(-last.topLeft.x.toFloat(), -last.topLeft.y.toFloat()) {
                    if (gone.alpha > 0f) drawLayer(gone)
                    drawLayer(last)
                }
            }
            topLeft = last.topLeft
            // They stay as long as this picture needs them
            context.releaseGraphicsLayer(gone)
            context.releaseGraphicsLayer(last)
        }
        now = context.createGraphicsLayer()
        this.back = back
        p = 0f
        run?.cancel()
        val held = GlassMoves.hold()
        lease?.invoke()
        lease = held
        run = scope.launch {
            try {
                steadyFrames()
                animate(0f, 1f, animationSpec = spring) { value, _ -> p = value }
                p = 1f
                before?.let(context::releaseGraphicsLayer)
                before = null
            } finally {
                held()
                if (lease === held) lease = null
            }
        }
    }

    fun release() {
        run?.cancel()
        lease?.invoke()
        lease = null
        before?.let(context::releaseGraphicsLayer)
        context.releaseGraphicsLayer(now)
    }

    fun Modifier.around(): Modifier = drawWithContent {
        val old = before
        val moving = old != null
        val rise = if (haze > 0.dp) 0f else Rise.toPx()
        fun GraphicsLayer.blurs() {
            if (haze > 0.dp) renderEffect = blurOf(haze.toPx() * (1f - alpha))
        }
        // The one that is under the other fades, the one over it rises or sinks. In whole pixels and without scaling: anything
        // else makes the masks of its paths and its letters anew on each frame
        fun GraphicsLayer.under(far: Float) {
            alpha = 1f - part(far, 0f, 0.45f)
            translationY = 0f
            blurs()
        }
        fun GraphicsLayer.over(far: Float) {
            // Later than between screens: here the two texts lie in the same place
            alpha = part(far, 0.35f, 0.9f)
            translationY = (rise * (1f - far)).fastRoundToInt().toFloat()
            blurs()
        }
        // Not Offscreen: on a tablet two pictures of this size took a frame or two to make room for (TB390FU, 2026-12-24)
        now.compositingStrategy = if (moving) CompositingStrategy.ModulateAlpha else CompositingStrategy.Auto
        if (old == null) {
            now.over(1f)
            drawContent()
        } else {
            old.compositingStrategy = CompositingStrategy.ModulateAlpha
            if (back) {
                now.under(1f - p)
                old.over(1f - p)
                drawContent()
                drawLayer(old)
            } else {
                old.under(p)
                now.over(p)
                drawLayer(old)
                drawContent()
            }
        }
    }

    fun Modifier.content(): Modifier = drawWithContent {
        recordInto(now, bleed)
        drawLayer(now)
    }
}
