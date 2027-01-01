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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.effects.lens
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign
import com.limelight.ui.glass.liquid.EdgeLine
import com.limelight.ui.glass.liquid.PillLight
import com.limelight.ui.glass.liquid.PressMove
import com.limelight.ui.glass.liquid.SharedPill
import com.limelight.ui.glass.liquid.pillLens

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
/** At least: short words would leave the highlight almost round. */
private val ItemWidth = 88.dp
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
    enabled: () -> Boolean = { true },
    onActive: (Boolean) -> Unit = {},
    content: @Composable CapsuleBarScope.() -> Unit,
) {
    val slots = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val clicks = remember { mutableMapOf<Int, () -> Unit>() }
    val count by remember { derivedStateOf { slots.size } }
    val current by rememberUpdatedState(selected)
    val canDrag by rememberUpdatedState(enabled)
    val activeChanged by rememberUpdatedState(onActive)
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
        Modifier.marks(
            mark,
            place = { it.x - inset },
            enabled = { canDrag() },
            onActive = { activeChanged(it) },
        ) { at ->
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

    val tabsBackdrop = rememberLayerBackdrop()
    val edge = remember { EdgeLine(GlassShapes.Pill) }
    val line = remember { Paint() }
    val join = LocalGlassJoin.current?.takeIf { !tinted && backdrop != null && GlassSupport.blur }
    val elsewhere = remember(join) { join?.let { { it.on } } }
    val joinPlace = join?.placeCustom(
        busy = { drag.pressProgress > 0f || abs(offsetAnimation.value) > 0.5f },
        progress = { drag.pressProgress },
        move = { size ->
            val w = size.width.coerceAtLeast(1f)
            val frac = (offsetAnimation.value / w).fastCoerceIn(-1f, 1f)
            val tx = 4.dp.toPx() * frac.sign * EaseOut.transform(abs(frac))
            val s = lerp(1f, 1f + 8.dp.toPx() / w, drag.pressProgress)
            PressMove(tx, 0f, s, s)
        },
        finger = { Offset.Zero },
        light = { 0f },
        hover = { 0f },
        tint = { null },
    ) ?: Modifier
    val glassLayer: GraphicsLayerScope.() -> Unit = remember(drag) {
        {
            val w = size.width.coerceAtLeast(1f)
            val scale = lerp(1f, 1f + 8.dp.toPx() / w, drag.pressProgress)
            scaleX = scale
            scaleY = scale
        }
    }
    LimitTextScale { Box(modifier.height(BarHeight).then(finger), contentAlignment = Alignment.CenterStart) {
        // The bar and its visible items.
        Row(
            Modifier
                .then(joinPlace)
                .graphicsLayer { pull() }
                .then(
                    if (tinted) Modifier.tint(GlassShapes.Pill)
                    else Modifier.glass(GlassShapes.Pill, layerBlock = glassLayer, elsewhere = elsewhere)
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
                        drawOutline(SharedPill.createOutline(size, layoutDirection, this), GlassKind.Plain.paint)
                        line.color = Color.White.copy(alpha = 0.7f * drag.pressProgress)
                        with(edge) { draw(-0.5.dp.toPx(), 0.5.dp.toPx(), line) }
                    }
                    .height(ItemHeight)
                    .padding(horizontal = GlassShapes.CapsuleInset),
                verticalAlignment = Alignment.CenterVertically,
            ) { CapsuleBarScope(this, slots, clicks, mark, copy = true).content() }
        }

        // The highlight: placed in the layout phase, so moving it never recomposes the bar.
        val place = Modifier.layout { measurable, _ ->
            val s = slotAt(drag.value, slots)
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
                    .pillLens(
                        backdrop = rememberCombinedBackdrop(backdrop!!, tabsBackdrop),
                        light = remember { PillLight.mark() },
                        held = { drag.pressProgress },
                        effects = {
                            val progress = drag.pressProgress
                            lens(10.dp.toPx() * progress, 14.dp.toPx() * progress, chromaticAberration = true)
                        },
                        move = squash,
                        surface = {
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
                        drawOutline(GlassShapes.Pill.createOutline(size, layoutDirection, this), Color.White, alpha = 0.20f + 0.08f * drag.pressProgress)
                    }
            )
        }
    } }
}

/**
 * One item of a [CapsuleBar]; [index] ties it to the bar's sliding highlight. Its width does not depend on what is chosen (user,
 * 2026-12-27): a text that changes with that would push the bar and all beside it.
 * @param label what it says to TalkBack, where that is more than [text]
 */
@Composable
fun CapsuleBarScope.CapsuleItem(
    text: String,
    index: Int,
    selected: Boolean,
    onClick: () -> Unit,
    @DrawableRes icon: Int? = null,
    caption: String? = null,
    label: String? = null,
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
            .widthIn(min = ItemWidth)
            .then(if (label == null || copy) Modifier else Modifier.semantics { contentDescription = label })
            // For the keyboard and TalkBack: the bar has the touches
            .then(
                if (copy) Modifier
                else Modifier.focusRing(GlassShapes.Pill)
                    .clickable(interactionSource = null, indication = null, role = Role.Tab) { mark.open(index) }
                    .then(if (selected) Modifier else Modifier.hoverVeil(GlassShapes.Pill, HoverOut))
            )
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) GlassIcon(icon, 18.dp)
        if (caption != null) GlassText(caption, GlassType.Cap, color = Color.White.copy(alpha = 0.6f))
        Box(contentAlignment = Alignment.Center) {
            // As wide as when it is chosen
            GlassText(text, GlassType.Label.copy(fontWeight = FontWeight.Bold), Modifier.alpha(0f).clearAndSetSemantics {}, maxLines = 1)
            GlassText(text, GlassType.Label.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium), maxLines = 1)
        }
    }
}
