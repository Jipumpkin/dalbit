package com.limelight.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Content fades out towards an edge where it is cut off by scrolling, through one offscreen
 * layer and an eased gradient. No reference had this (Kyant has only a progressive blur, see
 * its catalog ProgressiveBlurContent); the owner picked the fade over a blur on 2026-12-20.
 * Place it before verticalScroll.
 */
@Composable
fun Modifier.scrollEdgeFade(state: ScrollState, edge: Dp = 72.dp): Modifier {
    val (topState, bottomState) = edgeStrengths(state)
    val top by topState
    val bottom by bottomState
    return this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            if (top == 0f && bottom == 0f) return@drawWithContent
            val h = size.height
            val e = edge.toPx().coerceAtMost(h / 3f)
            val n = 8
            val list = ArrayList<Pair<Float, Color>>(2 * n + 2)
            for (i in 0..n) {
                val t = i / n.toFloat()
                list += (t * e / h) to Color.Black.copy(alpha = 1f - top * (1f - smooth(0f, 1f, t)))
            }
            for (i in n downTo 0) {
                val t = i / n.toFloat()
                list += (1f - t * e / h) to Color.Black.copy(alpha = 1f - bottom * (1f - smooth(0f, 1f, t)))
            }
            drawRect(Brush.verticalGradient(*list.toTypedArray()), blendMode = BlendMode.DstIn)
        }
}

/**
 * How strongly each edge shows (0..1), eased in and out as scrolling reaches or leaves an end. When it comes on the screen it is as
 * it will be at once: easing it in then made all glass anew on each frame of a screen that fades in.
 * Read only while drawing: scrolling never recomposes the screen.
 */
@Composable
private fun edgeStrengths(state: ScrollState): Pair<State<Float>, State<Float>> {
    val top = remember { Animatable(0f) }
    val bottom = remember { Animatable(0f) }
    LaunchedEffect(state) {
        // Before it is laid out it does not know its end
        snapshotFlow { state.maxValue }.first { it != Int.MAX_VALUE }
        top.snapTo(if (state.canScrollBackward) 1f else 0f)
        bottom.snapTo(if (state.canScrollForward) 1f else 0f)
        coroutineScope {
            launch {
                snapshotFlow { state.canScrollBackward }.collect { top.animateTo(if (it) 1f else 0f, tween(220)) }
            }
            launch {
                snapshotFlow { state.canScrollForward }.collect { bottom.animateTo(if (it) 1f else 0f, tween(220)) }
            }
        }
    }
    return top.asState() to bottom.asState()
}

/** How much of a list is hidden at some distance from the edge of its room: [stops] of dp and share, the edge first. */
class EdgeLook(internal vararg val stops: Pair<Dp, Float>) {
    internal val height = stops.last().first

    /** This for a list that goes on for [more] past the edge of what this was made for. */
    fun after(more: Dp) = if (more == 0.dp) this else EdgeLook(0.dp to stops.first().second, *Array(stops.size) { stops[it].first + more to stops[it].second })

    /** The same for a window with little height: it lets go of the list in half the way. */
    internal fun short(): EdgeLook {
        val held = stops.last { it.second == stops.first().second }.first
        return EdgeLook(*Array(stops.size) { i -> stops[i].let { (at, share) -> (if (at > held) held + (at - held) / 2 else at) to share } })
    }

    companion object {
        /** Under the top bar: nearly all of it beside the title, and out again below it (prototype `edge`, 2026-12-25). */
        val Bar = EdgeLook(0.dp to 0.96f, 80.dp to 0.96f, 100.dp to 0.72f, 110.dp to 0.50f, 126.dp to 0.24f, 140.dp to 0.09f, 152.dp to 0f)
        /** Under a round button at the bottom. */
        val Button = EdgeLook(0.dp to 0.85f, 58.dp to 0.85f, 88.dp to 0.50f, 98.dp to 0.35f, 114.dp to 0.17f, 128.dp to 0.08f, 140.dp to 0f)
        /** Towards the edge of a panel: what [scrollEdgeFade] does. */
        val Panel = EdgeLook(*Array(9) { i -> 72.dp * (i / 8f) to 1f - smooth(0f, 1f, i / 8f) })

        /** Over text that has no glass under it: nothing of the list up to [none], all of it from [all] on. */
        fun text(none: Dp, all: Dp) = EdgeLook(0.dp to 1f, *Array(9) { i -> none + (all - none) * (i / 8f) to 1f - smooth(0f, 1f, i / 8f) })
    }
}

/** How far a list has to be from its end for the whole of an [EdgeLook]. */
private val EdgeRange = 48.dp

/** A window lower than this, as a phone on its side: [EdgeLook.short]. */
private const val LowWindow = 480

/**
 * [scrollEdgeFade] for a list of glass, on both ends of [list]: put it over the list, in the same box. It fades nothing: it lays
 * what is behind the list over it, so the list itself is not drawn into a layer of its own size on each frame. The two pieces are
 * drawn once, and scrolling changes only how much is to be seen of them.
 */
@Composable
internal fun BoxScope.ListEdges(
    list: LazyListState, top: EdgeLook, bottom: EdgeLook,
    /** Without blur the panel around the list has nothing to give: it is this colour. */
    panel: Color = GlassKind.Panel.flat,
) = ListEdges(
    list, top, bottom, panel,
    before = { if (list.firstVisibleItemIndex > 0) Float.MAX_VALUE else list.firstVisibleItemScrollOffset.toFloat() },
    after = {
        val at = list.layoutInfo
        val last = at.visibleItemsInfo.lastOrNull()
        when {
            last == null -> 0f
            last.index < at.totalItemsCount - 1 -> Float.MAX_VALUE
            else -> (last.offset + last.size + at.afterContentPadding - at.viewportEndOffset).toFloat()
        }
    },
)

/** The same for a [grid] that scrolls up and down. */
@Composable
internal fun BoxScope.ListEdges(grid: LazyGridState, top: EdgeLook, bottom: EdgeLook) = ListEdges(
    grid, top, bottom, GlassKind.Panel.flat,
    before = { if (grid.firstVisibleItemIndex > 0) Float.MAX_VALUE else grid.firstVisibleItemScrollOffset.toFloat() },
    after = {
        val at = grid.layoutInfo
        val last = at.visibleItemsInfo.lastOrNull()
        when {
            last == null -> 0f
            last.index < at.totalItemsCount - 1 -> Float.MAX_VALUE
            else -> (last.offset.y + last.size.height + at.afterContentPadding - at.viewportEndOffset).toFloat()
        }
    },
)

/** The same for a plain column that scrolls up and down. */
@Composable
internal fun BoxScope.ListEdges(
    scroll: ScrollState, top: EdgeLook, bottom: EdgeLook,
    panel: Color = GlassKind.Panel.flat,
) = ListEdges(
    scroll, top, bottom, panel,
    before = { scroll.value.toFloat() },
    after = { if (scroll.maxValue == Int.MAX_VALUE) 0f else (scroll.maxValue - scroll.value).toFloat() },
)

/** [before] and [after]: how much of the list is hidden there, in pixels. */
@Composable
private fun BoxScope.ListEdges(list: ScrollableState, top: EdgeLook, bottom: EdgeLook, panel: Color, before: () -> Float, after: () -> Float) {
    val range = with(LocalDensity.current) { EdgeRange.toPx() }
    val low = com.limelight.ui.UiScale.uiDp(androidx.compose.ui.platform.LocalContext.current, LocalConfiguration.current.screenHeightDp) < LowWindow
    ListEdge(list, if (low) top.short() else top, panel, Modifier.align(Alignment.TopCenter), up = true) { smooth(0f, range, before()) }
    ListEdge(list, if (low) bottom.short() else bottom, panel, Modifier.align(Alignment.BottomCenter), up = false) { smooth(0f, range, after()) }
}

@Composable
private fun ListEdge(list: ScrollableState, look: EdgeLook, panel: Color, modifier: Modifier, up: Boolean, strength: () -> Float) {
    val behind = LocalGlassBackdrop.current?.takeIf { GlassSupport.blur || !LocalOnGlass.current }
    var at by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val lastPos = remember { arrayOf<Offset?>(null) }
    val shown = remember { Animatable(0f) }
    LaunchedEffect(list) {
        // With the list while it scrolls. When a row comes or goes its end is somewhere else at once, and this follows
        var seen = false
        snapshotFlow(strength).collectLatest {
            // The first time there is something, it is there at once, as in [edgeStrengths]
            if (!seen) {
                seen = it > 0f
                shown.snapTo(it)
            } else if (list.isScrollInProgress && abs(it - shown.value) < 0.25f) shown.snapTo(it) else shown.animateTo(it, QuickSpring)
        }
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(look.height)
            .graphicsLayer {
                val a = shown.value
                compositingStrategy = if (a > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                alpha = a
            }
            .onGloballyPositioned {
                if (!it.isAttached) return@onGloballyPositioned
                val pos = it.positionInRoot()
                if (lastPos[0] != pos || at == null) {
                    lastPos[0] = pos
                    at = it
                }
            }
            .drawBehind {
                if (shown.value <= 0f) return@drawBehind
                val here = at?.takeIf { it.isAttached }
                if (behind == null) drawRect(panel.copy(alpha = 1f))
                else if (here != null) with(behind) { drawBackdrop(this@drawBehind, here) }
                val h = look.height.toPx()
                val mask = look.stops.map { (y, share) -> y.toPx() / h to Color.Black.copy(alpha = share) }
                drawRect(
                    Brush.verticalGradient(*(if (up) mask else mask.map { (y, c) -> 1f - y to c }.reversed()).toTypedArray()),
                    blendMode = BlendMode.DstIn,
                )
            },
    )
}

private fun smooth(e0: Float, e1: Float, x: Float): Float {
    val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
