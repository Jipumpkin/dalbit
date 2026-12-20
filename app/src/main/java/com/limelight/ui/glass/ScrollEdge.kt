package com.limelight.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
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
 * How strongly each edge shows (0..1), eased in and out as scrolling reaches or leaves an end.
 * Read only while drawing: scrolling never recomposes the screen.
 */
@Composable
private fun edgeStrengths(state: ScrollState): Pair<State<Float>, State<Float>> {
    val top = remember { Animatable(0f) }
    val bottom = remember { Animatable(0f) }
    LaunchedEffect(state) {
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

private fun smooth(e0: Float, e1: Float, x: Float): Float {
    val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
