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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtMost
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.limelight.ui.glass.GlassShapes
import com.limelight.ui.glass.LocalGlassBackdrop
import com.limelight.ui.glass.ProvideGlassBackdrop
import com.limelight.ui.glass.focusRing
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

/** How strongly a button answers a press: about twice the reference, which has 4dp, .08, .15 and .25 (user, 2026-12-24). */
internal object PressFeel {
    /** How much higher it gets. */
    val Swell = 8.dp
    /** How much wider at most, so that it does not reach what is beside it. */
    val Wide = 16.dp
    /** How far it stretches along a drag: the reference's own. */
    val Stretch = 4.dp
    /** White over all of it, and the light under the finger; [Flat] takes the place of both where there are no shaders. */
    const val Glow = 0.16f
    const val Finger = 0.30f
    const val Flat = 0.42f
    /** The same two for a card: there is text on it. */
    const val CardFinger = 0.14f
    const val CardFlat = 0.22f
}

/** The press state of one button: how far it is pressed and where the finger is. */
@Composable
fun rememberLiquidPress(): InteractiveHighlight {
    val scope = rememberCoroutineScope()
    return remember(scope) { InteractiveHighlight(scope) }
}

/**
 * While pressed the button swells and leans a little towards the finger, stretching
 * along the drag, as the reference's LiquidButton does. Use as a graphics layer block.
 */
fun GraphicsLayerScope.liquidPress(press: InteractiveHighlight) {
    val width = size.width
    val height = size.height
    if (width <= 0f || height <= 0f) return

    val progress = press.pressProgress
    // A long one is as high as others but gets wider by the same factor: that is never less than the reference's
    val swell = maxOf(4.dp.toPx() / height, minOf(PressFeel.Swell.toPx() / height, PressFeel.Wide.toPx() / width))
    val scale = lerp(1f, 1f + swell, progress)

    val maxOffset = size.minDimension
    val initialDerivative = 0.05f
    val offset = press.offset
    translationX = maxOffset * tanh(initialDerivative * offset.x / maxOffset)
    translationY = maxOffset * tanh(initialDerivative * offset.y / maxOffset)

    val maxDragScale = PressFeel.Stretch.toPx() / height
    val offsetAngle = atan2(offset.y, offset.x)
    scaleX = scale +
        maxDragScale * abs(cos(offsetAngle) * offset.x / size.maxDimension) *
        (width / height).fastCoerceAtMost(1f)
    scaleY = scale +
        maxDragScale * abs(sin(offsetAngle) * offset.y / size.maxDimension) *
        (height / width).fastCoerceAtMost(1f)
}

/** Click handling and the focus ring of a capsule or round button, plus the light that gathers under the finger. Put it after the surface. */
@Composable
fun Modifier.liquidClickable(
    press: InteractiveHighlight,
    onClick: () -> Unit,
    enabled: Boolean = true,
    role: Role = Role.Button,
    label: String? = null,
): Modifier =
    this
        .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
        .focusRing(GlassShapes.Pill)
        .clickable(interactionSource = null, indication = null, enabled = enabled, role = role, onClick = onClick)
        .then(if (enabled) press.modifier.then(press.gestureModifier) else Modifier)

/**
 * The press of a glass card in a list. It swells and lights up as a button does, but only for a press of its own: not for
 * one on a button in it, and not where a scroll starts. It does not lean or stretch, for a drag moves the list.
 * Give [layer] to its glass, then [cardClickable], and put what is in it in an [InCard] if that samples what is behind the card.
 */
@Stable
internal class CardPress(private val light: InteractiveHighlight) {
    private val source = MutableInteractionSource()
    /** How much larger it gets at most. Known once [layer] has run, which is before anything in the card is drawn. */
    private var swell = 0f
    val scale: Float get() = 1f + swell * light.pressProgress

    val layer: GraphicsLayerScope.() -> Unit = {
        if (size.width > 0f && size.height > 0f) {
            swell = minOf(PressFeel.Swell.toPx() / size.height, PressFeel.Wide.toPx() / size.width)
            scaleX = scale
            scaleY = scale
        }
    }

    @Composable
    fun clickable(modifier: Modifier, onClick: () -> Unit, shape: Shape, role: Role): Modifier {
        LaunchedEffect(this) {
            source.interactions.collect {
                when (it) {
                    is PressInteraction.Press -> light.press(it.pressPosition)
                    is PressInteraction.Release -> light.release()
                    is PressInteraction.Cancel -> light.cancel()
                }
            }
        }
        return modifier.focusRing(shape).clickable(source, indication = null, role = role, onClick = onClick).then(light.modifier)
    }
}

@Composable
internal fun rememberCardPress(): CardPress {
    val scope = rememberCoroutineScope()
    return remember(scope) { CardPress(InteractiveHighlight(scope, card = true)) }
}

/** Click handling, the focus ring and the light of a card. Put it after the glass. */
@Composable
internal fun Modifier.cardClickable(press: CardPress, onClick: () -> Unit, shape: Shape, role: Role = Role.Button): Modifier =
    press.clickable(this, onClick, shape, role)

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
