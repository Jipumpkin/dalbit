// The highlight and its motion after Kyant0/AndroidLiquidGlass (catalog LiquidBottomTabs), Apache License 2.0,
// https://github.com/Kyant0/AndroidLiquidGlass, as in CapsuleBar.kt. Changes: a column with rows of different heights,
// and no dragging, because the column scrolls.
package com.limelight.ui.glass

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
import kotlin.math.floor

/** How much larger the highlight is on its way, each side together. */
private val Swell = 8.dp

/**
 * A column of rows with one glass highlight on the row [marked]. On a change it lifts off as a clear lens, slides to the
 * new row and settles there. Put it in a [GlassPanel], which the highlight samples. [marked] -1: there is none.
 */
@Composable
internal fun GlassMarkColumn(
    count: Int, marked: Int, shape: Shape, onClick: (Int) -> Unit, modifier: Modifier = Modifier, spacing: Dp = 2.dp,
    row: @Composable (index: Int) -> Unit,
) {
    // y and height of each row
    val slots = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    var focused by remember { mutableIntStateOf(-1) }
    val backdrop = LocalGlassBackdrop.current
    val glassOn = backdrop != null && GlassSupport.shader && marked >= 0
    val scope = rememberCoroutineScope()
    // The scales run from 0 to 1 here: how much of [Swell] there is
    val mark = remember(scope, count) {
        DampedDragAnimation(
            scope, marked.toFloat(), 0f..(count - 1).coerceAtLeast(1).toFloat(), visibilityThreshold = 0.001f,
            initialScale = 0f, pressedScale = 1f, onDragStarted = {}, onDragStopped = {}, onDrag = { _, _ -> },
        )
    }
    LaunchedEffect(mark, marked) { if (mark.targetValue != marked.toFloat()) mark.animateToValue(marked.toFloat()) }

    fun slotAt(v: Float): Pair<Float, Float>? {
        val i = floor(v).toInt().coerceAtLeast(0)
        val a = slots[i] ?: return null
        val b = slots[i + 1] ?: a
        val f = (v - i).coerceIn(0f, 1f)
        return lerp(a.first, b.first, f) to lerp(a.second, b.second, f)
    }

    val rows = rememberLayerBackdrop()
    Box(modifier) {
        // An invisible copy of the rows, recorded for the lens. It lies under them: they take the taps
        if (glassOn) Column(
            Modifier.matchParentSize().clearAndSetSemantics {}.alpha(0f).layerBackdrop(rows),
            verticalArrangement = Arrangement.spacedBy(spacing),
        ) { repeat(count) { Box(Modifier.fillMaxWidth()) { row(it) } } }

        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing)) {
            repeat(count) { i ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .onPlaced { slots[i] = it.positionInParent().y to it.size.height.toFloat() }
                        .onFocusChanged { if (it.isFocused) focused = i else if (focused == i) focused = -1 }
                        .pressable({ onClick(i) }, role = Role.Tab, shape = shape)
                        .clip(shape),
                ) { row(i) }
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
                        drawRect(Color.White.copy(alpha = 0.18f), alpha = 1f - 0.7f * progress)
                        drawRect(Color.Black.copy(alpha = 0.03f * progress))
                    },
                )
                .then(ring)
        ) else Box(
            place
                .graphicsLayer(swell)
                .clip(shape)
                .drawBehind { drawRect(Color.White.copy(alpha = 0.18f + 0.08f * mark.pressProgress)) }
                .then(ring)
        )
    }
}
