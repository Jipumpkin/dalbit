// 참고: 사용자가 고른 "스며들기"(ScreenMotion.kt)를 목록의 작은 것에 쓴다. 녹는 그림(Melt.kt)은 줄마다 두기에 무거워 따로 두었다.
package com.limelight.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastMap
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.limelight.ui.glass.liquid.SharedPill

/*
 * Small things in the rows of a list that change in front of the eyes. A list has many of them and nearly none ever
 * changes, so there is nothing to run and no layer before the first time.
 */

/** A [GlassBadge] that goes from one text to the next: width and colour with it. */
@Composable
internal fun ChangingBadge(text: String, tone: BadgeTone, ink: (BadgeTone) -> Color = BadgeTone::text) {
    ChangingPill(text to tone, { it.second.fill }) { (says, look) ->
        Box(Modifier.heightIn(min = 22.dp).padding(horizontal = 9.dp, vertical = 1.dp), contentAlignment = Alignment.Center) {
            GlassText(says, GlassType.Cap.copy(fontWeight = FontWeight.Medium), color = ink(look), maxLines = 1)
        }
    }
}

/** A number in a blue pill; none for 0. */
@Composable
internal fun CountBadge(count: Int) = Pop(count.takeIf { it > 0 }) { number ->
    ChangingPill(number, { GlassColors.Accent }) {
        Box(Modifier.defaultMinSize(minWidth = 22.dp, minHeight = 22.dp).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
            GlassText(it.toString(), GlassType.Cap.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 1)
        }
    }
}

/**
 * [content] for [value] while there is one, and [empty] otherwise. It comes from a little smaller, and goes the way it came with
 * the last value; its room is there at once and until it is gone.
 */
@Composable
internal fun <T : Any> Pop(value: T?, empty: @Composable () -> Unit = {}, content: @Composable (T) -> Unit) {
    val before = remember { booleanArrayOf(value != null) }
    var last by remember { mutableStateOf(value) }
    var run by remember { mutableStateOf<Animatable<Float, AnimationVector1D>?>(null) }
    if (value != null && value != last) last = value
    if (before[0] != (value != null)) {
        if (run == null) run = Animatable(if (before[0]) 1f else 0f)
        before[0] = value != null
    }
    val here = run
    if (here != null) LaunchedEffect(value != null) { here.animateTo(if (value != null) 1f else 0f, QuickSpring) }
    val gone by remember(here) { derivedStateOf { here == null || here.value == 0f } }
    val shown = value ?: last.takeIf { !gone }
    if (shown == null) return empty()
    Box(
        if (here == null) Modifier
        else Modifier
            .graphicsLayer {
                scaleX = lerp(0.7f, 1f, here.value)
                scaleY = scaleX
            }
            // A button is still larger than its room when it goes, and its light reaches beyond that
            .fade { part(here.value, 0f, 0.7f) }
            .then(if (value == null) NoTouch else Modifier),
    ) { content(shown) }
}

/** A second tap on what is going away does nothing, and does not go to what is under it. */
private val NoTouch = Modifier.pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.fastForEach { it.consume() } }
}

@Composable
private fun <T> ChangingPill(value: T, fill: (T) -> Color, face: @Composable (T) -> Unit) {
    val first = remember { value }
    var changed by remember { mutableStateOf(false) }
    if (value != first) changed = true
    if (!changed) return Box(Modifier.background(fill(value), SharedPill)) { face(value) }

    val turn = remember { Turn(first) }
    LaunchedEffect(value) { turn.go(value) }
    val moving by remember { derivedStateOf { turn.p < 1f } }
    Layout(
        {
            key(turn.to) { Box(Modifier.graphicsLayer { alpha = part(turn.p, 0.35f, 0.9f) }) { face(turn.to) } }
            if (moving) key(turn.from) { Box(Modifier.graphicsLayer { alpha = 1f - part(turn.p, 0f, 0.45f) }) { face(turn.from) } }
        },
        Modifier
            .drawBehind { drawOutline(GlassShapes.Pill.createOutline(size, layoutDirection, this), lerp(fill(turn.from), fill(turn.to), turn.p)) }
            .then(if (moving) Modifier.clipToBounds() else Modifier),
    ) { faces, room ->
        val all = faces.fastMap { it.measure(room.copy(minWidth = 0, minHeight = 0)) }
        val width = if (all.size < 2) all[0].width else lerp(all[1].width.toFloat(), all[0].width.toFloat(), turn.p).fastRoundToInt()
        val height = all.maxOf { it.height }
        layout(width, height) { all.fastForEach { it.place((width - it.width) / 2, (height - it.height) / 2) } }
    }
}

/** The way from one value to the next. */
@Stable
private class Turn<T>(first: T) {
    var from by mutableStateOf(first)
        private set
    var to by mutableStateOf(first)
        private set
    private val way = Animatable(1f)
    val p: Float get() = way.value

    suspend fun go(next: T) {
        val done = p
        if (next == from && next != to) {
            // Back again before it was there
            from = to
            to = next
            way.snapTo(1f - done)
        } else if (next != to) {
            if (done >= 0.5f) from = to
            to = next
            way.snapTo(0f)
        }
        way.animateTo(1f, QuickSpring)
    }
}
