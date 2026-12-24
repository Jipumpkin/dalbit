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
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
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
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.limelight.ui.glass.liquid.DampedDragAnimation
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sign

/** Where each item of a [CapsuleBar] sits (x and width in px, inside the bar's inset). */
class CapsuleBarScope internal constructor(
    row: RowScope,
    internal val slots: MutableMap<Int, Pair<Float, Float>>,
    internal val clicks: MutableMap<Int, () -> Unit>,
    internal val hold: CapsuleHold,
    /** The invisible copy for the lens: the keyboard must not stop on its items a second time. */
    internal val copy: Boolean = false,
) : RowScope by row {
    internal fun Modifier.slot(index: Int): Modifier =
        this.onPlaced { slots[index] = it.positionInParent().x to it.size.width.toFloat() }
}

/** How long an item is held before the highlight comes to it: almost at once (user, 2026-12-24), only a quick tap is shorter. */
internal const val HoldMillis = 80L

/** The items in here take a hold after [millis] and not after the system's half a second. */
@Composable
internal fun SoonHeld(millis: Long = HoldMillis, content: @Composable () -> Unit) {
    val usual = LocalViewConfiguration.current
    val soon = remember(usual, millis) {
        object : ViewConfiguration by usual {
            override val longPressTimeoutMillis get() = millis
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides soon, content = content)
}

/** What the highlight does while an item other than the selected one is held. */
internal class CapsuleHold(
    /** Comes to the item and stays lifted. */
    val start: (Int) -> Unit,
    val drag: (Float) -> Unit,
    /** Settles where it was let go, and only now opens that item. */
    val end: () -> Unit,
    /** Goes back to the selected item, which stays. */
    val cancel: () -> Unit,
)

private val BarHeight = 52.dp
private val ItemHeight = 44.dp

/**
 * Segmented capsule (scope switcher, editor tool bar). The selected item's lighter capsule sits
 * [GlassShapes.CapsuleInset] inside the outer one. On a change it lifts off the bar as a clear
 * lens, swells, squashes with its speed and settles on the new item; it can also be dragged.
 * Holding another item brings the highlight there, and it follows the finger from then on.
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
    val last = (count - 1).coerceAtLeast(1).toFloat()
    val slop = LocalViewConfiguration.current.touchSlop
    fun letGo() {
        animationScope.launch { offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f)) }
    }
    fun DampedDragAnimation.follow(dx: Float) {
        val width = slots[value.fastRoundToInt()]?.second ?: 1f
        updateValue((targetValue + dx / width).fastCoerceIn(0f, last))
        animationScope.launch { offsetAnimation.snapTo(offsetAnimation.value + dx) }
    }
    fun DampedDragAnimation.settle(tapped: Boolean) {
        val target = targetValue.fastRoundToInt().fastCoerceIn(0, count - 1)
        animateToValue(target.toFloat())
        if (target != current || tapped) clicks[target]?.invoke()
        letGo()
    }
    val drag = remember(animationScope, count) {
        var travelled = 0f
        DampedDragAnimation(
            animationScope = animationScope,
            initialValue = current.toFloat(),
            valueRange = 0f..last,
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 78f / 56f,
            onDragStarted = { travelled = 0f },
            onDragStopped = {
                // The highlight lies over the selected item, so a tap on that item ends here too
                settle(tapped = travelled < slop)
            },
            onDrag = { _, dragAmount ->
                travelled += abs(dragAmount.x)
                follow(dragAmount.x)
            },
        )
    }
    val hold = remember(drag) {
        // A gesture can be cancelled before it became a hold
        var held = false
        CapsuleHold(
            start = { index ->
                held = true
                drag.press()
                drag.updateValue(index.toFloat())
            },
            drag = { drag.follow(it) },
            end = {
                held = false
                drag.settle(tapped = false)
            },
            cancel = {
                if (held) {
                    held = false
                    drag.animateToValue(current.toFloat())
                    letGo()
                }
            },
        )
    }
    LaunchedEffect(drag, selected, asking) {
        if (!asking && drag.targetValue != selected.toFloat()) drag.animateToValue(selected.toFloat())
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
    LimitTextScale { Box(modifier.height(BarHeight), contentAlignment = Alignment.CenterStart) {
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
        ) { SoonHeld { CapsuleBarScope(this, slots, clicks, hold).content() } }

        if (glassOn) {
            // An invisible copy of bar and items, recorded so the lens can magnify it.
            Row(
                Modifier
                    .clearAndSetSemantics {}
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .graphicsLayer { pull() }
                    .drawBackdrop(
                        backdrop = backdrop!!,
                        shape = { GlassShapes.Pill },
                        effects = {
                            val progress = drag.pressProgress
                            vibrancy()
                            blur(GlassKind.Plain.blurDp.dp.toPx())
                            lens(24.dp.toPx() * progress, 24.dp.toPx() * progress)
                        },
                        highlight = { Highlight.Default.copy(alpha = drag.pressProgress) },
                        onDrawSurface = { drawRect(GlassKind.Plain.fill) },
                    )
                    .height(ItemHeight)
                    .padding(horizontal = GlassShapes.CapsuleInset),
                verticalAlignment = Alignment.CenterVertically,
            ) { CapsuleBarScope(this, slots, clicks, hold, copy = true).content() }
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
                    .then(drag.modifier)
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
                    .then(drag.modifier)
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
            .focusProperties { canFocus = !copy }
            .focusRing(GlassShapes.Pill)
            .clickable(interactionSource = null, indication = null, role = Role.Tab, onClick = onClick)
            // Inside the clickable: it takes the release of a hold, so that does not click as well
            .pointerInput(hold, index) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { hold.start(index) },
                    onDragEnd = hold.end,
                    onDragCancel = hold.cancel,
                ) { _, dragAmount -> hold.drag(dragAmount.x) }
            }
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) GlassIcon(icon, 18.dp)
        if (caption != null) GlassText(caption, GlassType.Cap, color = Color.White.copy(alpha = 0.6f))
        GlassText(text, GlassType.Label.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium), maxLines = 1)
    }
}
