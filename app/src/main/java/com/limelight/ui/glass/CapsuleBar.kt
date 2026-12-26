// Motion after Kyant0/AndroidLiquidGlass (catalog LiquidBottomTabs), Apache License 2.0,
// https://github.com/Kyant0/AndroidLiquidGlass. Changes: items of different widths (the highlight
// interpolates between their measured slots), Dalbit sizes and colours, a tint variant, and holding
// an item that is not selected (the highlight comes to it).
package com.limelight.ui.glass

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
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
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sign

/** Where each item of a [CapsuleBar] sits (x and width in px, inside the bar's inset). */
class CapsuleBarScope internal constructor(
    row: RowScope,
    internal val slots: MutableMap<Int, Pair<Float, Float>>,
    internal val clicks: MutableMap<Int, () -> Unit>,
    internal val mark: GlassMark,
    /** The invisible copy for the lens: only to be looked at. */
    internal val copy: Boolean = false,
) : RowScope by row {
    internal fun Modifier.slot(index: Int): Modifier =
        this.onPlaced { slots[index] = it.positionInParent().x to it.size.width.toFloat() }
}

private val BarHeight = 52.dp
private val ItemHeight = 44.dp
/** What an item shows under a mouse pointer is 0.89 times as high as the bar: that much larger than the item. */
private val HoverOut = (BarHeight * 0.89f - ItemHeight) / 2

/**
 * Segmented capsule (scope switcher, editor tool bar). The selected item's lighter capsule sits
 * [GlassShapes.CapsuleInset] inside the outer one. On a change it lifts off the bar as a clear
 * lens, swells, squashes with its speed and settles on the new item. Under a finger it is on the
 * item nearest to that one, all the way until it is let go ([GlassMark]).
 * @param asking the item let go last asks something before [selected] changes (which PC to open).
 *   The highlight waits on it, and goes back when the question closes without an answer.
 */
@Composable
fun CapsuleBar(
    selected: Int,
    modifier: Modifier = Modifier,
    tinted: Boolean = false,
    asking: Boolean = false,
    content: @Composable CapsuleBarScope.() -> Unit,
) {
    val slots = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val clicks = remember { mutableMapOf<Int, () -> Unit>() }
    val count by remember { derivedStateOf { slots.size } }
    val current by rememberUpdatedState(selected)
    val backdrop = LocalGlassBackdrop.current
    val glassOn = backdrop != null && !tinted && GlassSupport.shader

    val animationScope = rememberCoroutineScope()
    val offsetAnimation = remember { Animatable(0f) }
    val mark = remember(animationScope, count) {
        GlassMark(animationScope, count, current, slots, initialScale = 1f, pressedScale = 78f / 56f, { current }) { clicks[it]?.invoke() }
    }
    val drag = mark.motion
    LaunchedEffect(mark, selected, asking) { if (!asking) mark.follow(selected) }
    val inset = with(LocalDensity.current) { GlassShapes.CapsuleInset.toPx() }
    val finger = remember(mark) {
        var last = Float.NaN
        Modifier.marks(mark, place = { it.x - inset }) { at ->
            val by = if (at == null || last.isNaN()) 0f else at.x - last
            last = at?.x ?: Float.NaN
            animationScope.launch {
                if (at == null) offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f)) else offsetAnimation.snapTo(offsetAnimation.value + by)
            }
        }
    }

    // The bar follows a drag a little (4dp at most), as if pulled by the highlight.
    fun GraphicsLayerScope.pull() {
        val width = size.width.coerceAtLeast(1f)
        val fraction = (offsetAnimation.value / width).fastCoerceIn(-1f, 1f)
        translationX = 4.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
    }

    // x and width of the highlight for the animated (fractional) index.
    fun slotAt(v: Float): Pair<Float, Float>? {
        val i = floor(v).toInt().coerceAtLeast(0)
        val a = slots[i] ?: return null
        val b = slots[i + 1] ?: a
        val f = (v - i).coerceIn(0f, 1f)
        return lerp(a.first, b.first, f) to lerp(a.second, b.second, f)
    }

    val tabsBackdrop = rememberLayerBackdrop()
    LimitTextScale { Box(modifier.height(BarHeight).then(finger), contentAlignment = Alignment.CenterStart) {
        // The bar and its visible items.
        Row(
            Modifier
                .graphicsLayer { pull() }
                .then(
                    if (tinted) Modifier.tint(GlassShapes.Pill)
                    else Modifier.glass(GlassShapes.Pill, layerBlock = {
                        val scale = lerp(1f, 1f + 8.dp.toPx() / size.width, drag.pressProgress)
                        scaleX = scale
                        scaleY = scale
                    })
                )
                .height(BarHeight)
                .padding(horizontal = GlassShapes.CapsuleInset),
            verticalAlignment = Alignment.CenterVertically,
        ) { CapsuleBarScope(this, slots, clicks, mark).content() }

        if (glassOn) {
            // An invisible copy of the items, recorded so the lens can magnify it. Under them only the bar's colour and an
            // edge for the lens to bend: a glass of its own would be worked out anew on each frame of the way
            Row(
                Modifier
                    .clearAndSetSemantics {}
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .graphicsLayer { pull() }
                    .drawBehind {
                        val bar = GlassShapes.Pill.createOutline(size, layoutDirection, this)
                        drawOutline(bar, GlassKind.Plain.paint)
                        drawOutline(bar, Color.White, alpha = 0.7f * drag.pressProgress, style = Stroke(1.dp.toPx()))
                    }
                    .height(ItemHeight)
                    .padding(horizontal = GlassShapes.CapsuleInset),
                verticalAlignment = Alignment.CenterVertically,
            ) { CapsuleBarScope(this, slots, clicks, mark, copy = true).content() }
        }

        // The highlight: placed in the layout phase, so moving it never recomposes the bar.
        val place = Modifier.layout { measurable, _ ->
            val s = slotAt(drag.value)
            val w = (s?.second ?: 0f).fastRoundToInt().coerceAtLeast(0)
            val h = ItemHeight.roundToPx()
            val p = measurable.measure(Constraints.fixed(w, h))
            layout(w, h) { p.place((s?.first ?: 0f).fastRoundToInt() + GlassShapes.CapsuleInset.roundToPx(), 0) }
        }
        val squash: GraphicsLayerScope.() -> Unit = {
            scaleX = drag.scaleX
            scaleY = drag.scaleY
            val velocity = drag.velocity / 10f
            scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
            scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
        }
        if (glassOn) {
            Box(
                place
                    .graphicsLayer { pull() }
                    .drawBackdrop(
                        backdrop = rememberCombinedBackdrop(backdrop!!, tabsBackdrop),
                        shape = { GlassShapes.Pill },
                        effects = {
                            val progress = drag.pressProgress
                            lens(10.dp.toPx() * progress, 14.dp.toPx() * progress, chromaticAberration = true)
                        },
                        highlight = { Highlight.Default.copy(alpha = drag.pressProgress) },
                        shadow = { Shadow(alpha = drag.pressProgress) },
                        innerShadow = {
                            val progress = drag.pressProgress
                            InnerShadow(radius = 8.dp * progress, alpha = progress)
                        },
                        layerBlock = squash,
                        onDrawSurface = {
                            val progress = drag.pressProgress
                            drawRect(Color.White.copy(alpha = 0.20f), alpha = 1f - progress)
                            drawRect(Color.Black.copy(alpha = 0.03f * progress))
                        },
                    )
            )
        } else {
            Box(
                place
                    .graphicsLayer(squash)
                    .drawBehind {
                        drawRoundRect(
                            Color.White.copy(alpha = 0.20f + 0.08f * drag.pressProgress),
                            cornerRadius = CornerRadius(size.height / 2f),
                        )
                    }
            )
        }
    } }
}

/** One item of a [CapsuleBar]; [index] ties it to the bar's sliding highlight. */
@Composable
fun CapsuleBarScope.CapsuleItem(
    text: String,
    index: Int,
    selected: Boolean,
    onClick: () -> Unit,
    @DrawableRes icon: Int? = null,
    caption: String? = null,
) {
    clicks[index] = onClick
    if (!copy) {
        // An item that goes away (the app of a PC no longer shown) takes its place in the bar along
        DisposableEffect(index) {
            onDispose {
                slots -= index
                clicks -= index
            }
        }
    }
    Row(
        Modifier
            .slot(index)
            .height(ItemHeight)
            // For the keyboard and TalkBack: the bar has the touches
            .then(
                if (copy) Modifier
                else Modifier.focusRing(GlassShapes.Pill)
                    .clickable(interactionSource = null, indication = null, role = Role.Tab) { mark.open(index) }
                    .then(if (selected) Modifier else Modifier.hoverVeil(GlassShapes.Pill, HoverOut))
            )
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) GlassIcon(icon, 18.dp)
        if (caption != null) GlassText(caption, GlassType.Cap, color = Color.White.copy(alpha = 0.6f))
        GlassText(text, GlassType.Label.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium), maxLines = 1)
    }
}
