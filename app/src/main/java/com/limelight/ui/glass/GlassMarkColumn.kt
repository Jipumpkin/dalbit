// The highlight and its motion after Kyant0/AndroidLiquidGlass (catalog LiquidBottomTabs), Apache License 2.0,
// https://github.com/Kyant0/AndroidLiquidGlass, as in CapsuleBar.kt. Changes: a column with rows of different heights,
// which scrolls, also along with a drag that reaches its edge.
package com.limelight.ui.glass

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.limelight.ui.glass.liquid.DampedDragAnimation
import kotlin.math.abs
import kotlin.math.floor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** How much larger the highlight is while it is held or on its way, each side together: as much as in a [CapsuleBar]. */
private val Swell = 17.dp
/** A held highlight this close to an edge scrolls the column on, by this much a second for each pixel. */
private val ScrollZone = 36.dp
private const val ScrollPerSecond = 8f
/** White over the marked row, and the part of it that stays in the lens. */
private const val MarkFill = 0.18f
private const val StripFill = 0.10f

/**
 * A scrolling column of rows with one glass highlight on the row [marked], which works as the one of a [CapsuleBar]: on a
 * change it lifts off as a clear lens, slides to the new row and settles there. It swells under a finger and can be
 * dragged, and holding another row brings it there. A row opens when it is let go. Put the column in a [GlassPanel], which
 * the highlight samples, with an [inset] that has room for the swelling. [marked] -1: there is no highlight.
 */
@Composable
internal fun GlassMarkColumn(
    count: Int, marked: Int, shape: Shape, inset: Dp, onClick: (Int) -> Unit, modifier: Modifier = Modifier, spacing: Dp = 2.dp,
    row: @Composable (index: Int) -> Unit,
) {
    val scroll = rememberScrollState()
    // y and height of each row
    val slots = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    var focused by remember { mutableIntStateOf(-1) }
    val backdrop = LocalGlassBackdrop.current
    val glassOn = backdrop != null && GlassSupport.shader && marked >= 0
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val slop = LocalViewConfiguration.current.touchSlop
    val current by rememberUpdatedState(marked)
    val click by rememberUpdatedState(onClick)
    val held = remember(scope, count) {
        MarkDrag(scope, count, marked, slots, scroll, with(density) { inset.toPx() }, with(density) { ScrollZone.toPx() }, slop, { current }) { click(it) }
    }
    val mark = held.mark
    LaunchedEffect(mark, marked) { if (mark.targetValue != marked.toFloat()) mark.animateToValue(marked.toFloat()) }

    fun slotAt(v: Float): Pair<Float, Float>? {
        val i = floor(v).toInt().coerceAtLeast(0)
        val a = slots[i] ?: return null
        val b = slots[i + 1] ?: a
        val f = (v - i).coerceIn(0f, 1f)
        return lerp(a.first, b.first, f) to lerp(a.second, b.second, f)
    }

    val rows = rememberLayerBackdrop()
    Box(modifier.scrollEdgeFade(scroll).verticalScroll(scroll).padding(inset)) {
        // An invisible copy of the rows, recorded for the lens. It lies under them: they take the taps. Only the lens shows the
        // lighter strip they are on. It is what the capsule is to the highlight of a CapsuleBar: an edge to bend
        if (glassOn) Column(
            Modifier.matchParentSize().clearAndSetSemantics {}.alpha(0f).layerBackdrop(rows).drawBehind {
                val strip = shape.createOutline(size, layoutDirection, this)
                drawOutline(strip, Color.White, alpha = StripFill)
                drawOutline(strip, Color.White, alpha = 0.7f * mark.pressProgress, style = Stroke(1.dp.toPx()))
            },
            verticalArrangement = Arrangement.spacedBy(spacing),
        ) { repeat(count) { Box(Modifier.fillMaxWidth()) { row(it) } } }

        // Longer where a finger that rests before it scrolls must not take the highlight
        SoonHeld(if (scroll.maxValue > 0) 200L else HoldMillis) { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing)) {
            repeat(count) { i ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .onPlaced { slots[i] = it.positionInParent().y to it.size.height.toFloat() }
                        .onFocusChanged { if (it.isFocused) focused = i else if (focused == i) focused = -1 }
                        // With a highlight, that answers the finger
                        .pressable({ onClick(i) }, role = Role.Tab, shape = shape, answers = marked < 0)
                        // Inside the clickable: it takes the release of a hold, so that does not click as well
                        .then(if (marked < 0) Modifier else Modifier.pointerInput(held, i) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { held.hold(i) }, onDragEnd = held::drop, onDragCancel = held::cancel,
                            ) { _, dragAmount -> held.drag(dragAmount.y) }
                        })
                        .clip(shape),
                ) { row(i) }
            }
        } }

        if (marked < 0) return@Box
        // Placed in the layout phase, so moving it never recomposes the column
        val place = Modifier.layout { measurable, constraints ->
            val slot = slotAt(mark.value)
            val p = measurable.measure(Constraints.fixed(constraints.maxWidth, slot?.second?.fastRoundToInt() ?: 0))
            layout(p.width, 0) { p.place(0, slot?.first?.fastRoundToInt() ?: 0) }
        }
        val swell: GraphicsLayerScope.() -> Unit = {
            if (size.width > 0f && size.height > 0f) {
                scaleX = 1f + Swell.toPx() / size.width * mark.scaleX
                scaleY = 1f + Swell.toPx() / size.height * mark.scaleY
                // Longer the way it is dragged
                val velocity = mark.velocity / 10f
                scaleX *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                scaleY /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
            }
        }
        // It covers the row it is on, with the row's focus ring
        val ring = Modifier.focusRing(shape) { focused == marked }
        // Another set of rows gets its own gesture
        key(held) {
            if (glassOn) Box(
                place
                    .then(mark.modifier)
                    .drawBackdrop(
                        backdrop = rememberCombinedBackdrop(backdrop!!, rows),
                        shape = { shape },
                        effects = {
                            val progress = mark.pressProgress
                            lens(10.dp.toPx() * progress, 14.dp.toPx() * progress, chromaticAberration = true)
                        },
                        highlight = { Highlight.Default.copy(alpha = lerp(0.5f, 1f, mark.pressProgress)) },
                        shadow = { Shadow(alpha = mark.pressProgress) },
                        innerShadow = {
                            val progress = mark.pressProgress
                            InnerShadow(radius = 8.dp * progress, alpha = progress)
                        },
                        layerBlock = swell,
                        onDrawSurface = {
                            val progress = mark.pressProgress
                            drawRect(Color.White.copy(alpha = MarkFill - StripFill), alpha = 1f - progress)
                            drawRect(Color.Black.copy(alpha = 0.03f * progress))
                        },
                    )
                    .then(ring)
            ) else Box(
                place
                    .then(mark.modifier)
                    .graphicsLayer(swell)
                    .clip(shape)
                    .drawBehind { drawRect(Color.White.copy(alpha = MarkFill + 0.08f * mark.pressProgress)) }
                    .then(ring)
            )
        }
    }
}

/** The highlight of a [GlassMarkColumn] under a finger. Its value is the place among the rows, with fractions between two. */
private class MarkDrag(
    private val scope: CoroutineScope, private val count: Int, marked: Int,
    /** y and height of each row. */
    private val slots: Map<Int, Pair<Float, Float>>,
    private val scroll: ScrollState, private val inset: Float, private val zone: Float, private val slop: Float,
    private val current: () -> Int, private val onClick: (Int) -> Unit,
) {
    private var travelled = 0f
    private var scrolling: Job? = null
    /** A gesture on a row can be cancelled before it became a hold. */
    private var holding = false

    /** The scales run from 0 to 1 here: how much of [Swell] there is. */
    val mark = DampedDragAnimation(
        scope, marked.toFloat(), 0f..(count - 1).coerceAtLeast(1).toFloat(), visibilityThreshold = 0.001f,
        initialScale = 0f, pressedScale = 1f,
        onDragStarted = { travelled = 0f },
        // It lies over the marked row, so a tap on that row ends here too
        onDragStopped = { settle(tapped = travelled < slop) },
        onDrag = { _, dragAmount -> drag(dragAmount.y) },
        consumes = true,
    )

    fun hold(row: Int) {
        holding = true
        travelled = 0f
        mark.press()
        mark.updateValue(row.toFloat())
    }

    fun drag(by: Float) {
        travelled += abs(by)
        follow(by)
        if (travelled >= slop && scrolling == null) scrolling = scope.launch {
            var last = withFrameNanos { it }
            while (true) withFrameNanos { now ->
                val outside = outside()
                if (outside != 0f) follow(scroll.dispatchRawDelta(outside * ScrollPerSecond * (now - last) / 1e9f))
                last = now
            }
        }
    }

    /** Settles where it is let go, and only now opens that row. */
    fun drop() {
        holding = false
        settle(tapped = false)
    }

    /** Goes back to the marked row. */
    fun cancel() {
        if (!holding) return
        holding = false
        stopScrolling()
        mark.animateToValue(current().toFloat())
    }

    private fun settle(tapped: Boolean) {
        stopScrolling()
        val target = mark.targetValue.fastRoundToInt().fastCoerceIn(0, count - 1)
        mark.animateToValue(target.toFloat())
        if (target != current() || tapped) onClick(target)
    }

    private fun stopScrolling() {
        scrolling?.cancel()
        scrolling = null
    }

    private fun follow(by: Float) {
        val i = mark.targetValue.toInt().fastCoerceIn(0, (count - 2).coerceAtLeast(0))
        val step = (slots[i + 1]?.first ?: return) - (slots[i]?.first ?: return)
        if (step > 0f) mark.updateValue(mark.targetValue + by / step)
    }

    /** How far it is into the zone at an edge the column can still scroll to. */
    private fun outside(): Float {
        val (y, height) = slots[mark.targetValue.fastRoundToInt()] ?: return 0f
        val top = inset + y - scroll.value
        val above = top - zone
        val below = top + height + zone - scroll.viewportSize
        return if (above < 0f && scroll.canScrollBackward) above else if (below > 0f && scroll.canScrollForward) below else 0f
    }
}
