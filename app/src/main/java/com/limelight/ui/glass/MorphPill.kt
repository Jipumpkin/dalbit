// No reference: Kyant's catalog has no glass that changes its size or parts (looked through its components and destinations).
// The idea is iOS 26's glass that parts like a drop (GlassEffectContainer). How it moves is DropMotion.kt, how it looks DropGlass.kt.
package com.limelight.ui.glass

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastMapIndexed
import androidx.compose.ui.util.fastRoundToInt
import com.limelight.ui.glass.liquid.GlassMoves
import com.limelight.ui.glass.liquid.InteractiveHighlight
import com.limelight.ui.glass.liquid.liquidClickable
import com.limelight.ui.glass.liquid.liquidPress
import com.limelight.ui.glass.liquid.rememberLiquidPress
import kotlin.coroutines.coroutineContext

/** The round button beside a [MorphPill]. */
internal class SideButton(
    @DrawableRes val icon: Int, val label: String, val tone: ButtonTone,
    /** For one that turns into a question. */
    val menu: PopupButton? = null,
    val onClick: () -> Unit,
)

private val High = 52.dp
private val Beside = 8.dp
private val Inset = 24.dp
/** In a pill whose width is given: the texts of all states are to fit in it. */
private val InsetFixed = 10.dp
private val IconSize = 18.dp
/** How far letters are blurred at most (the prototype's 4.5). */
private val Haze = 4.5.dp

/**
 * A large coloured pill whose look follows what it does: when that changes, its new colour soaks in from the icon, it gets as
 * wide as the new text needs, and the old text blurs away before the new one gets sharp. A [side] button that comes along parts
 * from its end like a drop, in the pill's colour first; one that goes flows back into it. Nothing moves when it is first seen.
 * With [sideFirst] that is the left end. The other end is then to be held in its place by what this is in.
 */
@Composable
internal fun MorphPill(
    text: String, @DrawableRes icon: Int, tone: ButtonTone, onClick: () -> Unit, modifier: Modifier = Modifier, side: SideButton? = null,
    /** Gets how much wider it is with a side button out than it is just now, while it is measured. See [leaving]. */
    spare: MutableIntState? = null,
    /** For a pill that turns into a question. */
    menu: PopupButton? = null,
    /** How wide the pill is whatever it says. It gets wider only for a text that does not fit. */
    width: Dp = Dp.Unspecified, sideFirst: Boolean = false,
    /**
     * Reserves the side button's room in this layout's own outer width and aligns the active pill to the end,
     * so splitting or joining does not relayout sibling rows or redraw adjacent glass on every frame.
     */
    reserveSide: Boolean = false,
) {
    val press = rememberLiquidPress()
    val dropPress = rememberLiquidPress()
    val density = LocalDensity.current
    val high = with(density) { High.roundToPx() }
    val gap = with(density) { Beside.roundToPx() }
    // So that everything is on whole pixels at rest
    val unit = high / (2 * DropMotion.R.toFloat())
    val color = tone.glassTint!!
    val morph = remember(press, dropPress, unit, sideFirst) { Morph(color, side, gap / unit.toDouble(), press, dropPress, sideFirst) }
    remember(morph, text, icon) { morph.say(text, icon, tone.text) }
    if (side != null) morph.side = side
    // Hold the motion lease synchronously on state change, before LaunchedEffect/steadyFrames can yield to idle pre-warming
    SideEffect {
        if (side != null != morph.motion.out) morph.lock()
        else if (!morph.isBusy) morph.unlock()
    }
    DisposableEffect(morph) { onDispose { morph.unlock() } }
    LaunchedEffect(morph, color) { morph.ink.soak(color) }
    LaunchedEffect(morph, text, icon, side != null) { morph.turn(side != null) }
    LaunchedEffect(morph) { morph.run() }
    val apart by remember(morph) { derivedStateOf { morph.look(); morph.motion.seen } }
    val inset = if (width.isSpecified) InsetFixed else Inset
    val shown = morph.side.takeIf { side != null || apart }
    if (shown != null) morph.scene.own = shown.tone.glassTint!!
    val join = LocalGlassJoin.current
    val isMorphing = remember(morph) { { morph.isBusy || morph.ink.busy } }
    val elsewhere = remember(join) { join?.let { { it.on } } }
    val currentTone by rememberUpdatedState(tone)
    val currentSide by rememberUpdatedState(side)
    val mainTint = remember { { currentTone.glassTint?.let { it to currentTone.tintAlpha } } }
    val sideTint = remember { { currentSide?.tone?.let { t -> t.glassTint?.let { it to t.tintAlpha } } } }
    val sideActive = remember { { currentSide != null } }

    Layout(
        {
            Box(Modifier.dropGlass(morph.scene, unit, elsewhere))
            Box(
                Modifier
                    .then(join?.place(press, menu, tint = mainTint, morphing = isMorphing) ?: Modifier)
                    .then(menu?.over(press, tone.paint()) ?: Modifier)
                    .graphicsLayer {
                        liquidPress(press)
                        shape = GlassShapes.Cut
                        clip = true
                    }
                    .liquidClickable(press, onClick, lit = false)
                    .then(menu?.face() ?: Modifier),
                propagateMinConstraints = true,
            ) {
                val words = morph.words
                Layout({ words.fastForEach { key(it.text, it.icon) { Said(it, morph, inset, now = it === words.last()) } } }, measurePolicy = remember(words) { Words(words) })
            }
            if (shown != null) Box(
                Modifier
                    .then(join?.place(dropPress, shown.menu, tint = sideTint, morphing = isMorphing, active = sideActive) ?: Modifier)
                    .then(shown.menu?.over(dropPress, shown.tone.paint()) ?: Modifier)
                    .graphicsLayer {
                        liquidPress(dropPress)
                        shape = GlassShapes.Cut
                        clip = true
                    }
                    .liquidClickable(dropPress, shown.onClick, enabled = side != null, label = shown.label, lit = false)
                    .then(shown.menu?.face() ?: Modifier)
                    .graphicsLayer { morph.look(); haze(morph.motion.icon) },
                contentAlignment = Alignment.Center,
            ) { GlassIcon(shown.icon, 20.dp, shown.tone.text) }
        },
        modifier,
    ) { parts, limits ->
        morph.look()
        val motion = morph.motion
        // Room for the drop is kept from the start, or a narrow pill would break its text only at the end
        val room = if (limits.hasBoundedWidth) (limits.maxWidth - if (reserveSide || side != null) high + gap else 0).coerceAtLeast(high) else Constraints.Infinity
        val says = parts[1].maxIntrinsicWidth(Constraints.Infinity)
        val wants = (if (width.isSpecified) maxOf(says, width.roundToPx()) else says).coerceIn(high, room)
        morph.wants(wants, unit)
        val wide = (motion.width * unit).fastRoundToInt().coerceIn(high, room)
        val pill = parts[1].measure(Constraints(wide, wide, high, limits.maxHeight.coerceAtLeast(high)))
        motion.big = pill.height / 2.0 / unit
        if (width.isSpecified) morph.scene.iconAt = ((wide - says) / 2f + (inset + IconSize / 2).toPx()) / unit
        val drop = parts.getOrNull(2)?.measure(Constraints.fixed(high, high))
        val all = limits.constrainWidth(((motion.width + motion.beside) * unit).fastRoundToInt())
        val slot = if (reserveSide) limits.constrainWidth(maxOf(all, wants + gap + high)) else all
        val shift = slot - all
        spare?.intValue = if (reserveSide) 0 else (wants + gap + high - all).coerceAtLeast(0)
        // As large as it gets on the way (with slack when side is reserved), so its backdrop texture is not reallocated on frame 1 of split
        val bleed = DropScene.Bleed.roundToPx()
        val slack = if (reserveSide) 32.dp.roundToPx() else 0
        val need = maxOf((morph.widest * unit).fastRoundToInt(), wants + slack) + if (reserveSide || motion.out || motion.seen) high + gap else 0
        val most = morph.keepGlass(need)
        val glass = parts[0].measure(Constraints.fixed(most + bleed * 2, pill.height + bleed * 2))
        layout(slot, pill.height) {
            // Right-aligned inside [slot], and from the end that stays within [all]
            fun Placeable.at(x: Int, y: Int, z: Float = 0f) = place(shift + if (sideFirst) all - x - this.width else x, y, z)
            glass.at(-bleed, -bleed)
            // The pill over it, for the finger: the drop begins under its end
            drop?.at((motion.dropAt * unit - high / 2f).fastRoundToInt(), (pill.height - high) / 2)
            pill.at(0, 0, 1f)
        }
    }
}

/** One text of the pill, as sharp as it is just now. */
@Composable
private fun Said(word: Word, morph: Morph, inset: Dp, now: Boolean) {
    Row(
        Modifier
            .then(if (now) Modifier else Modifier.clearAndSetSemantics {})
            .graphicsLayer { morph.look(); haze(word.sharp) }
            .heightIn(min = High)
            .padding(horizontal = inset, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GlassIcon(word.icon, IconSize, word.color)
        GlassText(word.text, GlassType.Label.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), color = word.color, maxLines = 2)
    }
}

/** Blurred and faint at 0. Without blur only faint. */
private fun GraphicsLayerScope.haze(sharp: Double) {
    alpha = (sharp / 0.7).coerceIn(0.0, 1.0).toFloat()
    renderEffect = if (sharp > 0.0 && sharp < 0.995) blurOf(Haze.toPx() * (1 - sharp).toFloat()) else null
}

/**
 * The texts lie over each other in the middle, the last one is what the pill says now. Only that one counts for the size, and each
 * is laid out for the width it needs and not for the one the pill has just now: its lines would break on the way otherwise.
 */
private class Words(private val words: List<Word>) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val all = measurables.fastMapIndexed { i, it ->
            it.measure(Constraints(maxWidth = words[i].wide.takeIf { it > 0 } ?: constraints.maxWidth, maxHeight = constraints.maxHeight))
        }
        val high = maxOf(constraints.minHeight, all.last().height)
        return layout(constraints.maxWidth, high) {
            all.fastForEach { it.place((constraints.maxWidth - it.width) / 2, (high - it.height) / 2) }
        }
    }

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurables.last().maxIntrinsicWidth(height)
}

/**
 * For what takes the rest of a row beside a [MorphPill]: it leaves the room the side button would need from the start. Its lines
 * would break when the button comes, and the row would jump.
 */
internal fun Modifier.leaving(spare: MutableIntState): Modifier = layout { measurable, limits ->
    val inside = measurable.measure(limits.copy(minWidth = 0, maxWidth = (limits.maxWidth - spare.intValue).coerceAtLeast(0)))
    layout(limits.maxWidth, inside.height) { inside.place(0, 0) }
}

/** @param sharp 0 while it is not to be read, 1 when it is sharp */
private class Word(val text: String, @DrawableRes val icon: Int, val color: Color, var sharp: Double) {
    /** The width the pill gives it, in pixels. */
    var wide = 0
}

@Stable
private class Morph(color: Color, side: SideButton?, gap: Double, press: InteractiveHighlight, dropPress: InteractiveHighlight, toLeft: Boolean) {
    val motion = DropMotion(side != null, gap)
    val ink = Ink(color) { Offset.Zero }
    val scene = DropScene(motion, ink, press, dropPress, ::look, toLeft)
    var side by mutableStateOf(side)
    var words by mutableStateOf(emptyList<Word>())
        private set
    /** The widest the pill gets on its way. */
    var widest = 0.0
        private set
    private var glassWide = 0
    private var lease: (() -> Unit)? = null
    /** Goes up with every step: the numbers of [motion] are not watched by themselves. */
    private var steps by mutableIntStateOf(0)
    private var wakes by mutableIntStateOf(0)

    val isBusy: Boolean get() {
        look()
        wakes
        return motion.moving || words.size > 1 || words.last().sharp < 1
    }
    private val busy get() = isBusy

    fun keepGlass(need: Int): Int {
        if (need > glassWide) glassWide = need
        return glassWide
    }

    fun lock() {
        if (lease == null) lease = GlassMoves.hold()
    }

    fun unlock() {
        lease?.invoke()
        lease = null
    }

    /** What reads the motion after this is run again when it has gone on. */
    fun look() { steps }

    /** What it says from now on. While it is composed. */
    fun say(text: String, @DrawableRes icon: Int, color: Color): Boolean {
        val word = words.find { it.text == text && it.icon == icon } ?: Word(text, icon, color, if (words.isEmpty()) 1.0 else 0.0)
        words = words.filter { it !== word && it.sharp > 0 } + word
        return true
    }

    fun turn(out: Boolean) {
        if (out != motion.out) lock()
        motion.turn(out)
        wakes++
    }

    /** How wide its text is, in pixels. While it is measured. */
    fun wants(wide: Int, unit: Float) {
        words.last().wide = wide
        val before = motion.moving
        if (!before) widest = 0.0
        motion.wideTo = wide / unit.toDouble()
        widest = maxOf(widest, motion.width, motion.wideTo)
        if (motion.moving && !before) Snapshot.withoutReadObservation {
            lock()
            wakes++
        }
    }

    suspend fun run() = snapshotFlow { wakes }.collect {
        if (!busy) {
            unlock()
            return@collect
        }
        lock()
        try {
            // The answer that changes it comes with the first frames of a screen, which are late
            if (pace() > 0f) steadyFrames()
            var last = 0L
            while (busy) {
                val pace = pace()
                // What is watched changes within the frame, too: after it, the effects of the glass would hear of it one frame late
                withFrameNanos {
                    GlassMoves.step()
                    if (pace == 0f) settle()
                    else if (last != 0L) step(((it - last) / 1e9 / pace).coerceIn(0.0, 0.05))
                    last = it
                    steps++
                }
            }
            if (!motion.out) side = null
        } finally {
            unlock()
        }
    }

    /** How many times slower the system wants things to move, 0 for not at all. */
    private suspend fun pace(): Float = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f

    private fun step(seconds: Double) {
        motion.step(seconds)
        val now = words.last()
        // When the two join, the text waits until they have
        if (motion.mayTalk) words.fastForEach { if (it !== now) it.sharp = maxOf(0.0, it.sharp - seconds / 0.13) }
        val rest = words.maxOf { if (it === now) 0.0 else it.sharp }
        // Without blur two texts at once would only be two texts
        if (rest < if (motion.out || !GlassSupport.blur) 0.05 else 0.5) now.sharp = minOf(1.0, now.sharp + seconds / 0.26)
        if (words.size > 1 && rest == 0.0) words = listOf(now)
    }

    private fun settle() {
        motion.settle()
        val now = words.last()
        now.sharp = 1.0
        words = listOf(now)
    }
}

/** Goes to [target] when that changes, once the frames come evenly. To be read while drawing. */
@Composable
internal fun rememberCalm(target: Float, response: Float = 0.6f): State<Float> {
    val value = remember { Animatable(target) }
    LaunchedEffect(target) {
        if (value.value != target) {
            val release = GlassMoves.hold()
            try {
                steadyFrames()
                value.animateTo(target, calmSpring(response))
            } finally {
                release()
            }
        }
    }
    return value.asState()
}
