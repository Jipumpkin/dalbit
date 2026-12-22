package com.limelight.ui.glass

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

/**
 * For a list that runs under a bar or fades out at its ends: an item that gets the focus is scrolled until it is
 * clear of [start] and [end]. Compose stops at the list's own edge, which leaves the item under the bar.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FocusScrollInsets(start: Dp, end: Dp, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val spec = remember(density, start, end) {
        val startPx = with(density) { start.toPx() }
        val endPx = with(density) { end.toPx() }
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                insetScrollDistance(offset, size, containerSize, startPx, endPx)
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

/** How far to scroll: 0 when the item is already clear. One too big for the room between shows its start. */
internal fun insetScrollDistance(offset: Float, size: Float, container: Float, start: Float, end: Float): Float {
    val before = offset - start
    val after = offset + size - (container - end)
    return when {
        size > container - start - end -> before
        before < 0f -> before
        after > 0f -> after
        else -> 0f
    }
}
