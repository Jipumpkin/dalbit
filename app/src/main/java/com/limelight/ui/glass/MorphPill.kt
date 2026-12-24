// No reference: Kyant's catalog has no glass that changes its size or parts (looked through its components and destinations).
// The idea is iOS 26's glass that parts like a drop (GlassEffectContainer), here with two capsules, one coming from under the other.
package com.limelight.ui.glass

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.limelight.ui.glass.liquid.liquidClickable
import com.limelight.ui.glass.liquid.liquidPress
import com.limelight.ui.glass.liquid.rememberLiquidPress
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/** The round button beside a [MorphPill]. */
internal class SideButton(@DrawableRes val icon: Int, val label: String, val tone: ButtonTone, val onClick: () -> Unit)

private val High = 52.dp
private val Beside = 8.dp
private val Inset = 24.dp

/** A drop settles with a hair of a swing; the calm springs are for what is as large as a window. */
private val PartSpring = spring(dampingRatio = 0.78f, stiffness = 75f, visibilityThreshold = 0.001f)
private val WideSpring = spring(dampingRatio = 0.82f, stiffness = 100f, visibilityThreshold = 0.5f)

/**
 * A large coloured pill whose look follows what it does: when that changes, its new colour soaks in from the icon, it gets as
 * wide as the new text needs, and the text melts over. A [side] button that comes along parts from its end like a drop, in
 * the pill's colour first; one that goes flows back into it. Nothing moves when it is first seen.
 */
@Composable
internal fun MorphPill(
    text: String, @DrawableRes icon: Int, tone: ButtonTone, onClick: () -> Unit, modifier: Modifier = Modifier, side: SideButton? = null,
    /** Gets how much wider it is with a side button out than it is just now, while it is measured. See [leaving]. */
    spare: MutableIntState? = null,
) {
    val morph = remember { Morph(tone, side) }
    val color = tone.glassTint!!
    LaunchedEffect(color) { morph.ink.soak(color) }
    LaunchedEffect(Unit) { morph.follow() }
    if (side != null) morph.side = side
    LaunchedEffect(side != null) { morph.part(side) }
    val apart by remember { derivedStateOf { morph.parted.value > 0f } }
    val shown = morph.side.takeIf { side != null || apart }

    val press = rememberLiquidPress()
    Layout(
        {
            Box(
                Modifier
                    .surface(morph.ink) { liquidPress(press); morph.swell(this) }
                    .liquidClickable(press, onClick)
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.melt(text to icon).then(morph.content), contentAlignment = Alignment.Center) {
                    key(text, icon) {
                        Row(
                            Modifier.padding(horizontal = Inset),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            GlassIcon(icon, 18.dp, tone.text)
                            GlassText(text, GlassType.Label.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), color = tone.text, maxLines = 2)
                        }
                    }
                }
            }
            if (shown != null) {
                val drop = rememberLiquidPress()
                Box(
                    Modifier.surface(morph.dropInk) { liquidPress(drop) }.liquidClickable(drop, shown.onClick, enabled = side != null, label = shown.label),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassIcon(shown.icon, 20.dp, shown.tone.text, Modifier.graphicsLayer {
                        val p = part(morph.parted.value, 0.5f, 1f)
                        alpha = p
                        scaleX = lerp(0.6f, 1f, p)
                        scaleY = scaleX
                    })
                }
            }
        },
        modifier,
    ) { parts, limits ->
        val high = High.roundToPx()
        val gap = Beside.roundToPx()
        val q = morph.parted.value
        // Room for the drop is kept from the start, or a narrow pill would break its text only at the end
        val room = if (limits.hasBoundedWidth) (limits.maxWidth - if (side != null) high + gap else 0).coerceAtLeast(high) else Constraints.Infinity
        val wants = parts[0].maxIntrinsicWidth(Constraints.Infinity).coerceIn(high, room)
        morph.wants = wants
        val wide = morph.width?.value?.fastRoundToInt()?.coerceIn(high, room) ?: wants
        val pill = parts[0].measure(Constraints(wide, wide, high, limits.maxHeight.coerceAtLeast(high)))
        val right = wide + (high + gap) * q
        // Its near end holds on to the pill while the far one is on its way, then lets go
        val left = lerp((wide - high).toFloat(), (wide + gap).toFloat(), part(q, 0.45f, 1f))
        val dropWide = (right - left).fastRoundToInt().coerceAtLeast(1)
        // Smaller than the pill's end at first, so that nothing of it is seen; and thinner while it is long
        val dropHigh = minOf(high * lerp(0.86f, 1f, part(q, 0.1f, 0.7f)) - (dropWide - high).coerceAtLeast(0) * 0.16f, high.toFloat()).fastRoundToInt()
        val drop = parts.getOrNull(1)?.measure(Constraints.fixed(dropWide, dropHigh))
        val all = maxOf(wide, right.fastRoundToInt())
        spare?.intValue = (wants + gap + high - all).coerceAtLeast(0)
        layout(all, pill.height) {
            // Under the pill
            drop?.place(left.fastRoundToInt(), (pill.height - drop.height) / 2)
            pill.place(0, 0)
        }
    }
}

/**
 * For what takes the rest of a row beside a [MorphPill]: it leaves the room the side button would need from the start. Its lines
 * would break when the button comes, and the row would jump.
 */
internal fun Modifier.leaving(spare: MutableIntState): Modifier = layout { measurable, limits ->
    val inside = measurable.measure(limits.copy(minWidth = 0, maxWidth = (limits.maxWidth - spare.intValue).coerceAtLeast(0)))
    layout(limits.maxWidth, inside.height) { inside.place(0, 0) }
}

@Stable
private class Morph(tone: ButtonTone, side: SideButton?) {
    /** From the icon, which is where the text of a pill begins. */
    val ink = Ink(tone.glassTint!!) { Offset(minOf(Inset.toPx() + 9.dp.toPx(), size.width / 2), size.height / 2) }
    /** From the far end: the near one is still the pill's. */
    val dropInk = Ink((side?.tone ?: tone).glassTint!!) { Offset(size.width, size.height / 2) }
    var side by mutableStateOf(side)
    /** 0: the side button is in the pill, 1: it is beside it. */
    val parted = Animatable(if (side != null) 1f else 0f)
    /** How wide the text has to be, in pixels. */
    var wants by mutableIntStateOf(0)
    /** Null until it was measured. */
    var width by mutableStateOf<Animatable<Float, *>?>(null)

    suspend fun follow() = snapshotFlow { wants }.filter { it > 0 }.collectLatest { to ->
        val now = width
        if (now == null) width = Animatable(to.toFloat())
        else if (now.targetValue != to.toFloat() || now.value != to.toFloat()) {
            steadyFrames()
            now.animateTo(to.toFloat(), WideSpring)
        }
    }

    suspend fun part(side: SideButton?) = kotlinx.coroutines.coroutineScope {
        val out = side != null
        if (parted.value == if (out) 1f else 0f) return@coroutineScope
        if (out && parted.value == 0f) dropInk.set(ink.old)
        launch { dropInk.soak(if (side != null) side.tone.glassTint!! else ink.color) }
        steadyFrames()
        parted.animateTo(if (out) 1f else 0f, PartSpring)
        if (!out) this@Morph.side = null
    }

    /** The glass bulges while a drop leaves it or comes back. */
    fun swell(layer: GraphicsLayerScope) {
        val by = 1f + 0.05f * sin(PI.toFloat() * parted.value.fastCoerceIn(0f, 1f))
        layer.scaleX *= by
        layer.scaleY *= by
    }

    /** Laid out for the width it will have, in the middle of the one it has: the text would break on the way otherwise. */
    val content = Modifier.layout { measurable, limits ->
        val bounded = limits.hasBoundedWidth
        val inside = measurable.measure(Constraints(maxWidth = if (bounded) maxOf(limits.maxWidth, wants) else Constraints.Infinity, maxHeight = limits.maxHeight))
        val wide = if (bounded) limits.maxWidth else inside.width
        layout(wide, inside.height) { inside.place((wide - inside.width) / 2, 0) }
    }
}

/** Glass in the colour of [ink]; solid where there is no glass, as every coloured button. */
@Composable
private fun Modifier.surface(ink: Ink, block: GraphicsLayerScope.() -> Unit): Modifier =
    if (LocalGlassBackdrop.current != null && GlassSupport.blur) glass(GlassShapes.Pill, layerBlock = block, ink = ink)
    else graphicsLayer(block).clip(GlassShapes.Pill).drawBehind {
        with(ink) {
            drawRect(brush())
            drawFront()
        }
    }.topSheen(GlassShapes.Pill)

/** Goes to [target] when that changes, once the frames come evenly. To be read while drawing. */
@Composable
internal fun rememberCalm(target: Float, response: Float = 0.6f): State<Float> {
    val value = remember { Animatable(target) }
    LaunchedEffect(target) {
        if (value.value != target) {
            steadyFrames()
            value.animateTo(target, calmSpring(response))
        }
    }
    return value.asState()
}
