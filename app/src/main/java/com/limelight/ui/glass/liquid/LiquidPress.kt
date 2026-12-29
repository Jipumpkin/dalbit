// Press motion from Kyant0/AndroidLiquidGlass (catalog LiquidButton), Apache License 2.0,
// https://github.com/Kyant0/AndroidLiquidGlass. Split out so every button shares it.
package com.limelight.ui.glass.liquid

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import com.limelight.ui.glass.LocalScreenMotion
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.limelight.ui.glass.GlassShapes
import com.limelight.ui.glass.LocalGlassBackdrop
import com.limelight.ui.glass.LocalOnGlass
import com.limelight.ui.glass.ProvideGlassBackdrop
import com.limelight.ui.glass.focusRing
import com.limelight.ui.glass.hovers
import kotlin.math.tanh

/**
 * How strongly a button answers a press. Glass swells by [Button] and stretches no further than [StretchMost] and [LeanMost], however
 * far it is dragged (user, 2026-12-28, ui-prototype/press). Its light is a little stronger than the reference's .08, .15 and .25, and
 * reaches much further (user, 2026-12-24).
 */
internal object PressFeel {
    /** How much higher a button of glass gets: as on an iPhone. */
    val Button = 19.dp
    /** The same for a card, a row, and a button painted on other glass, which has less room around it. */
    val Swell = 8.dp
    /** How much wider at most, so that it does not reach what is beside it. */
    val Wide = 16.dp
    /** The same for a row: menus and lists in windows leave 6dp and more beside it. */
    val Row = 10.dp
    /** What is small grows by no more than a round button does. */
    const val Most = 0.15f
    /** How much longer it gets along a drag and how far it goes along, at most. */
    val StretchMost = 12.dp
    val LeanMost = 8.dp
    /** What it does of the first bit of a drag: the reference's own. */
    const val Stretch = 4f / 52f
    const val Lean = 0.05f
    /** White over all of it, and the light under the finger; [Flat] takes the place of both where there are no shaders. */
    const val Glow = 0.10f
    const val Finger = 0.20f
    const val Flat = 0.26f
    /** Where the light under the finger has faded out, in heights of the button. It fades from its middle on, without an edge. */
    const val Reach = 2.5f
    /** The same three for a card or a row: there is text on it. */
    const val CardGlow = 0.16f
    const val CardFinger = 0.14f
    const val CardFlat = 0.22f

    /** [Button] where the next one is this near: as much is left between them as in the top bar. */
    fun beside(gap: Dp): Dp = minOf(Button, (gap - 2.5.dp) * 2)
}

/** How much the buttons in here swell, where they are closer to each other or to an edge than [PressFeel.Button] needs. */
internal val LocalPressSwell = staticCompositionLocalOf<Dp?> { null }

/** The press state of one button: how far it is pressed and where the finger is. */
@Composable
internal fun rememberLiquidPress(
    swell: Dp = LocalPressSwell.current ?: if (LocalOnGlass.current) PressFeel.Swell else PressFeel.Button,
): InteractiveHighlight {
    val scope = rememberCoroutineScope()
    val press = remember(scope, swell) { InteractiveHighlight(scope, swell = swell) }
    val motion = LocalScreenMotion.current
    if (motion != null) {
        LaunchedEffect(press, motion) {
            var frozen = false
            snapshotFlow { motion.unseen to motion.covering }
                .distinctUntilChanged()
                .collect { (unseen, covering) ->
                    if (unseen) {
                        frozen = false
                        press.freeze(reset = true)
                    } else if (covering) {
                        frozen = true
                        press.freeze(reset = false)
                    } else if (frozen) {
                        frozen = false
                        if (press.busy) press.cancel()
                    }
                }
        }
    }
    return press
}

/**
 * While pressed the button swells and leans a little towards the finger, stretching
 * along the drag, as the reference's LiquidButton does, but only so far. Use as a graphics layer block.
 */
fun GraphicsLayerScope.liquidPress(press: InteractiveHighlight) {
    if (press.hidden()) {
        translationX = 0f
        translationY = 0f
        scaleX = 1f
        scaleY = 1f
        return
    }
    val move = pressMove(press, size)
    translationX = move.x
    translationY = move.y
    scaleX = move.scaleX
    scaleY = move.scaleY
}

/** How far a pressed button leans, in pixels, and how much larger it is around its middle. */
internal class PressMove(val x: Float, val y: Float, val scaleX: Float, val scaleY: Float)

private val Still = PressMove(0f, 0f, 1f, 1f)

/** [liquidPress] in numbers, for a button of [size] whose glass is not moved by a layer. */
internal fun Density.pressMove(press: InteractiveHighlight, size: Size) = pressMove(press.swell, press.growth, press.offset, size)

/** For a button that has grown by [progress] of its [swell] and is dragged by [offset]. */
internal fun Density.pressMove(swell: Dp, progress: Float, offset: Offset, size: Size): PressMove {
    val width = size.width
    val height = size.height
    if (width <= 0f || height <= 0f) return Still

    // A long one is as high as others but gets wider by the same factor: that is never less than the reference's
    val larger = maxOf(4.dp.toPx() / height, minOf(swell.toPx() / height, maxOf(PressFeel.Wide, swell).toPx() / width))
    val scale = lerp(1f, 1f + larger, progress)

    val far = offset.getDistance()
    if (far == 0f) return PressMove(0f, 0f, scale, scale)
    val way = offset / far
    // Both begin as fast as in the reference and come to an end
    val most = PressFeel.StretchMost.toPx()
    val longer = most * (1f - 1f / (far * PressFeel.Stretch / most + 1f))
    val along = PressFeel.LeanMost.toPx().let { it * tanh(PressFeel.Lean * far / it) }
    val flat = (height / width) * (height / width)
    return PressMove(
        way.x * along, way.y * along,
        scale + longer * way.x * way.x / width,
        scale + longer * way.y * way.y * flat / height,
    )
}

/** Click handling and the focus ring of a capsule or round button, plus the light that gathers under the finger. Put it after the surface. */
@Composable
fun Modifier.liquidClickable(
    press: InteractiveHighlight,
    onClick: () -> Unit,
    enabled: Boolean = true,
    role: Role = Role.Button,
    label: String? = null,
    /** False where the glass draws the light itself. */
    lit: Boolean = true,
): Modifier =
    this
        .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
        .focusRing(GlassShapes.Pill)
        .clickable(interactionSource = null, indication = null, enabled = enabled, role = role, onClick = onClick)
        .then(if (enabled && lit) press.modifier else Modifier)
        .then(if (enabled) press.gestureModifier else Modifier)

/**
 * The press of something in a list: a glass card, a picture or a row. It swells and lights up as a button does, but only for a
 * press of its own: not for one on a button in it, and not where a scroll starts. It does not lean or stretch, for a drag moves
 * the list. A glass card gives [layer] to its glass and then has [cardClickable]; what is in it goes in an [InCard] if that
 * samples what is behind the card. What is not glass has [pressable][com.limelight.ui.glass.pressable].
 */
@Stable
internal class CardPress(
    val light: InteractiveHighlight, private val wide: Dp,
    /** It grows a little under a mouse pointer, too. */
    private val alone: Boolean,
) {
    val source = MutableInteractionSource()
    /** How much larger it gets at most. Known once [layer] has run, which is before anything in the card is drawn. */
    private var swell = 0f
    val scale: Float get() = 1f + swell * if (alone) light.growth else light.pressProgress

    val layer: GraphicsLayerScope.() -> Unit = {
        if (size.width > 0f && size.height > 0f) {
            swell = minOf(PressFeel.Swell.toPx() / size.height, wide.toPx() / size.width, PressFeel.Most)
            scaleX = scale
            scaleY = scale
        }
    }

    suspend fun follow() = source.interactions.collect {
        when (it) {
            is PressInteraction.Press -> light.press(it.pressPosition)
            is PressInteraction.Release -> light.release()
            is PressInteraction.Cancel -> light.cancel()
        }
    }
}

/**
 * @param wide how much wider it gets at most, both sides together
 * @param alone it is not one of many rows
 */
@Composable
internal fun rememberCardPress(wide: Dp = PressFeel.Wide, alone: Boolean = true): CardPress {
    val scope = rememberCoroutineScope()
    val press = remember(scope, wide, alone) { CardPress(InteractiveHighlight(scope, card = true), wide, alone) }
    LaunchedEffect(press) { press.follow() }
    val motion = LocalScreenMotion.current
    if (motion != null) {
        LaunchedEffect(press, motion) {
            var frozen = false
            snapshotFlow { motion.unseen to motion.covering }
                .distinctUntilChanged()
                .collect { (unseen, covering) ->
                    if (unseen) {
                        frozen = false
                        press.light.freeze(reset = true)
                    } else if (covering) {
                        frozen = true
                        press.light.freeze(reset = false)
                    } else if (frozen) {
                        frozen = false
                        if (press.light.busy) press.light.cancel()
                    }
                }
        }
    }
    return press
}

/** Click handling, the focus ring and the light of a card. Put it after the glass. */
@Composable
internal fun Modifier.cardClickable(press: CardPress, onClick: () -> Unit, shape: Shape, role: Role = Role.Button): Modifier =
    focusRing(shape).clickable(press.source, indication = null, role = role, onClick = onClick).then(press.light.modifier).hovers(press.light::hover)

/** Glass in here shows what is behind the card in its own size, however large the card is just now. */
@Composable
internal fun InCard(press: CardPress, content: @Composable () -> Unit) {
    val behind = LocalGlassBackdrop.current ?: return content()
    ProvideGlassBackdrop(remember(behind, press) { BehindCard(behind, press) }, content)
}

/** A backdrop undoes only the scale of the glass it is drawn for, which here is in a scaled card as well. */
private class BehindCard(private val behind: Backdrop, private val press: CardPress) : Backdrop {
    override val isCoordinatesDependent get() = behind.isCoordinatesDependent

    override fun DrawScope.drawBackdrop(density: Density, coordinates: LayoutCoordinates?, layerBlock: (GraphicsLayerScope.() -> Unit)?) {
        val card = press.scale
        with(behind) {
            drawBackdrop(density, coordinates) {
                layerBlock?.invoke(this)
                scaleX *= card
                scaleY *= card
            }
        }
    }
}
