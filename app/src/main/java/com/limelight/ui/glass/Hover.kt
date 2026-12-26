// No reference: Kyant's catalog and DELOS-STREAM have nothing for a mouse pointer. What it does is Apple's (HIG, Pointing devices,
// and WWDC25 208): docs/ui/글래스-규칙.md, "마우스를 올렸을 때".
package com.limelight.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** What a mouse pointer (or a pen in the air) does to what it is over. */
internal object HoverFeel {
    /** White over it. */
    const val Light = 0.08f
    /** How far a button or a card on its own grows, as a part of what it does when it is pressed. A row stays as it is. */
    const val Grows = 0.35f
    val Motion = spring(1f, 440f, 0.01f)
}

/**
 * Tells when a mouse pointer comes over it and when it goes. A finger is no pointer, and neither is one with a button held down.
 * What is on something else takes the pointer from that: over the button of a card only the button answers.
 */
internal fun Modifier.hovers(onHover: (Boolean) -> Unit): Modifier = pointerInput(onHover) {
    var over = false
    fun now(value: Boolean) {
        if (value == over) return
        over = value
        onHover(value)
    }
    try {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                when (event.type) {
                    PointerEventType.Exit -> now(false)
                    PointerEventType.Enter, PointerEventType.Move -> {
                        val pointer = event.changes.first()
                        if (pointer.type == PointerType.Touch || pointer.pressed) continue
                        now(!pointer.isConsumed)
                        pointer.consume()
                    }
                }
            }
        }
    } finally {
        // It cannot be pressed any more, or is gone
        now(false)
    }
}

/** For one of several that share a highlight, which does not grow: a faint light in [shape] under a mouse pointer, larger by [out] on all sides. */
@Composable
internal fun Modifier.hoverVeil(shape: Shape, out: Dp = 0.dp): Modifier {
    val scope = rememberCoroutineScope()
    val seen = remember { Animatable(0f, 0.01f) }
    val tell = remember(scope, seen) { { over: Boolean -> scope.launch { seen.animateTo(if (over) 1f else 0f, HoverFeel.Motion) }; Unit } }
    return hovers(tell).drawWithCache {
        val more = out.toPx()
        // Made with the first pointer: most devices have none
        val outline by lazy(LazyThreadSafetyMode.NONE) { shape.createOutline(Size(size.width + 2 * more, size.height + 2 * more), layoutDirection, this) }
        onDrawBehind {
            if (seen.value > 0f) inset(-more) { drawOutline(outline, Color.White, HoverFeel.Light * seen.value) }
        }
    }
}
