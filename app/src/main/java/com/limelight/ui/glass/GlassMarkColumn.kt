// The highlight and its motion after Kyant0/AndroidLiquidGlass (catalog LiquidBottomTabs), Apache License 2.0,
// https://github.com/Kyant0/AndroidLiquidGlass, as in CapsuleBar.kt. Changes: a column with rows of different heights,
// which scrolls, also along with a drag that reaches its edge.
package com.limelight.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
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
import kotlin.math.floor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** How much larger the highlight is while it is held or on its way, each side together: as much as in a [CapsuleBar]. */
private val Swell = 17.dp
/** A finger that slides this close to an edge scrolls the column on, by this much a second for each pixel. */
private val ScrollZone = 36.dp
private const val ScrollPerSecond = 8f
/** White over the marked row, and the part of it that stays in the lens. */
private const val MarkFill = 0.18f
private const val StripFill = 0.10f

private val CategorySpring = calmSpring(0.3f)
private val CategorySlide = 6.dp

/**
 * A scrolling column of rows with one glass highlight on the row [marked], which works as the one of a [CapsuleBar]: on a
 * change it lifts off as a clear lens, slides to the new row and settles there. Under a finger it swells and is on the row
 * nearest to that one, all the way until it is let go ([GlassMark]). Put the column in a [GlassPanel], which
 * the highlight samples, with an [inset] that has room for the swelling. [marked] -1: there is no highlight.
 * Rows whose [visible] returns false collapse and fade out smoothly with a spring while preserving the highlight's coordinates.
 */
@Composable
internal fun GlassMarkColumn(
    count: Int, marked: Int, shape: Shape, inset: Dp, onClick: (Int) -> Unit, modifier: Modifier = Modifier, spacing: Dp = 2.dp,
    visible: (Int) -> Boolean = { true }, enabled: () -> Boolean = { true }, onActive: (Boolean) -> Unit = {},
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
    val current by rememberUpdatedState(marked)
    val click by rememberUpdatedState(onClick)
    val isRowVisible by rememberUpdatedState(visible)
    val canDrag by rememberUpdatedState(enabled)
    val activeChanged by rememberUpdatedState(onActive)
    val shown = remember(count) { List(count) { Animatable(if (visible(it)) 1f else 0f) } }
    val fullHeights = remember(count) { FloatArray(count) }
    for (i in 0 until count) {
        val show = visible(i)
        LaunchedEffect(show) { shown[i].animateTo(if (show) 1f else 0f, CategorySpring) }
    }
    // The scales run from 0 to 1 here: how much of [Swell] there is
    val held = remember(scope, count) {
        GlassMark(
            scope, count, marked.coerceAtLeast(0), slots, initialScale = 0f, pressedScale = 1f,
            current = { current }, selectable = { isRowVisible(it) }, onOpen = { click(it) },
        )
    }
    val mark = held.motion
    LaunchedEffect(held, marked) { held.follow(marked) }
    val finger = remember(held) {
        val insetPx = with(density) { inset.toPx() }
        val place = { at: Offset -> at.y + scroll.value - insetPx }
        val edges = EdgeScroll(scope, scroll, with(density) { ScrollZone.toPx() }) { held.slide(place(it)) }
        Modifier.marks(
            held, place,
            // The marked row is there to be moved. What is only a row too long scrolls well enough at the edges
            scrolls = { at ->
                nearestSlot(place(at), slots.filterKeys { isRowVisible(it) }).let {
                    it != current && scroll.maxValue > (slots[it]?.second ?: 0f)
                }
            },
            enabled = { canDrag() },
            onActive = { activeChanged(it) },
            onSlide = edges::at,
        )
    }

    fun slotAt(v: Float): Pair<Float, Float>? {
        val i = floor(v).toInt().coerceAtLeast(0)
        val a = slots[i] ?: return null
        val b = slots[i + 1] ?: a
        val f = (v - i).coerceIn(0f, 1f)
        return lerp(a.first, b.first, f) to lerp(a.second, b.second, f)
    }

    val gapPx = with(density) { spacing.roundToPx() }
    val slidePx = with(density) { CategorySlide.toPx() }
    fun Modifier.animatedRow(i: Int, show: Boolean, recordSlot: Boolean): Modifier {
        val anim = shown[i]
        val gap = if (i > 0) gapPx else 0
        return this
            .fillMaxWidth()
            .then(
                if (recordSlot) Modifier.onPlaced { coords ->
                    if (show) {
                        val p = anim.value
                        val y = coords.positionInParent().y + (gap * p).fastRoundToInt()
                        val h = fullHeights[i].takeIf { it > 0f } ?: (coords.size.height - gap).coerceAtLeast(0).toFloat()
                        slots[i] = y to h
                    }
                } else Modifier
            )
            .layout { measurable, constraints ->
                val p = anim.value
                val placeable = measurable.measure(constraints)
                if (recordSlot) fullHeights[i] = placeable.height.toFloat()
                val fullH = placeable.height + gap
                val h = (fullH * p).fastRoundToInt().coerceAtLeast(0)
                layout(placeable.width, h) {
                    if (h > 0) {
                        val slide = ((1f - p) * -slidePx).fastRoundToInt()
                        placeable.place(0, (gap * p).fastRoundToInt() + slide)
                    }
                }
            }
            .graphicsLayer {
                val p = anim.value
                clip = p < 1f
                alpha = p
                if (p < 1f) {
                    val s = lerp(0.96f, 1f, p)
                    scaleX = s
                    scaleY = s
                }
            }
            .then(if (!show) Modifier.clearAndSetSemantics {} else Modifier)
    }

    val rows = rememberLayerBackdrop()
    Box(modifier.scrollEdgeFade(scroll).then(if (marked < 0) Modifier else finger).verticalScroll(scroll).padding(inset)) {
        // An invisible copy of the rows, recorded for the lens. It lies under them: they take the taps. Only the lens shows the
        // lighter strip they are on. It is what the capsule is to the highlight of a CapsuleBar: an edge to bend
        if (glassOn) Column(
            Modifier.matchParentSize().clearAndSetSemantics {}.alpha(0f).layerBackdrop(rows).drawBehind {
                val strip = shape.createOutline(size, layoutDirection, this)
                drawOutline(strip, Color.White, alpha = StripFill)
                drawOutline(strip, Color.White, alpha = 0.7f * mark.pressProgress, style = Stroke(1.dp.toPx()))
            },
        ) {
            repeat(count) { i ->
                val show = visible(i)
                val present by remember(i, show) { derivedStateOf { show || shown[i].value > 0f } }
                if (present) {
                    Box(Modifier.animatedRow(i, show, recordSlot = false)) { row(i) }
                }
            }
        }

        Column(Modifier.fillMaxWidth()) {
            repeat(count) { i ->
                val show = visible(i)
                val present by remember(i, show) { derivedStateOf { show || shown[i].value > 0f } }
                if (present) {
                    Box(Modifier.animatedRow(i, show, recordSlot = true)) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .onFocusChanged { if (it.isFocused) focused = i else if (focused == i) focused = -1 }
                                // With a highlight, that answers the finger
                                .pressable({ if (marked < 0) onClick(i) else held.open(i) }, enabled = show, role = Role.Tab, shape = shape, answers = marked < 0)
                                .then(if (marked < 0 || i == marked || !show) Modifier else Modifier.hoverVeil(shape))
                                .clip(shape),
                        ) { row(i) }
                    }
                }
            }
        }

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
        if (glassOn) Box(
            place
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
                .graphicsLayer(swell)
                .clip(shape)
                .drawBehind { drawRect(Color.White.copy(alpha = MarkFill + 0.08f * mark.pressProgress)) }
                .then(ring)
        )
    }
}

/** Scrolls while a finger slides near an edge the column can still scroll to. */
private class EdgeScroll(
    private val scope: CoroutineScope, private val scroll: ScrollState, private val zone: Float, private val onScrolled: (Offset) -> Unit,
) {
    private var finger = Offset.Zero
    private var run: Job? = null

    fun at(finger: Offset?) {
        if (finger == null) {
            run?.cancel()
            run = null
            return
        }
        this.finger = finger
        if (run == null && scroll.maxValue > 0) run = scope.launch {
            var last = withFrameNanos { it }
            while (true) withFrameNanos { now ->
                if (scroll.dispatchRawDelta(outside() * ScrollPerSecond * (now - last) / 1e9f) != 0f) onScrolled(this@EdgeScroll.finger)
                last = now
            }
        }
    }

    private fun outside(): Float {
        val above = finger.y - zone
        val below = finger.y + zone - scroll.viewportSize
        return if (above < 0f && scroll.canScrollBackward) above else if (below > 0f && scroll.canScrollForward) below else 0f
    }
}
