// Ported from Kyant0/AndroidLiquidGlass (catalog app), Apache License 2.0,
// https://github.com/Kyant0/AndroidLiquidGlass. Changes: package name, the strength (PressFeel), a tap that is over
// before the light is there shows it all the same, the light fades from its middle on and reaches further, it stays in the
// round shape and not in its rectangle, it can lie over the content, a card can press it without the gesture (CardPress),
// a glass of its own shape can draw it (DropGlass), the light has springs of its own and stays where the finger was
// (docs/ui/글래스-규칙.md, "누를 때의 빛"), it answers a mouse pointer (Hover.kt), a button grows on a spring of its own
// (ui-prototype/press), and the glass of a group can draw the light (JoinedGlass.kt).
package com.limelight.ui.glass.liquid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.util.fastCoerceIn
import com.kyant.backdrop.RuntimeShader
import com.kyant.backdrop.asComposeShader
import com.limelight.ui.glass.GlassSupport
import com.limelight.ui.glass.HoverFeel
import com.limelight.ui.glass.hovers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class InteractiveHighlight(
    val animationScope: CoroutineScope,
    /** On something as large as a card the light would be a spot with an edge, and too bright under text. */
    private val card: Boolean = false,
    /** How much higher a button gets. */
    internal val swell: Dp = PressFeel.Swell,
    val position: (size: Size, offset: Offset) -> Offset = { _, offset -> offset }
) {

    // A button as on an iPhone: a response of a quarter of a second, and it swings once
    private val pressProgressAnimationSpec =
        if (card) spring(0.5f, 300f, 0.001f) else spring(0.63f, 631.7f, 0.001f)
    private val positionAnimationSpec =
        spring(0.5f, 300f, Offset.VisibilityThreshold)

    private val pressProgressAnimation =
        Animatable(0f, 0.001f)
    private val positionAnimation =
        Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)
    // Any less of these cannot be seen and would only ask for frames
    private val lightAnimation =
        Animatable(0f, 0.01f)
    private val hoverAnimation =
        Animatable(0f, 0.01f)

    private var startPosition = Offset.Zero
    /** Where the light is. It does not spring back with the button: that would show, for it goes slowly. */
    private var spot by mutableStateOf(Offset.Zero)
    private var pressJob: Job? = null
    private var release: Job? = null
    val pressProgress: Float get() = pressProgressAnimation.value
    /** How bright the light is, 0 to 1: it is there sooner than the button has grown, and goes more slowly. */
    val light: Float get() = lightAnimation.value
    /** How much a mouse pointer is over it, 0 to 1. */
    val hover: Float get() = hoverAnimation.value
    /** How far it has grown: under a finger by all of it, under a pointer by a part. */
    val growth: Float get() = pressProgress.let { it + HoverFeel.Grows * hover * (1f - it).fastCoerceIn(0f, 1f) }
    val offset: Offset get() = positionAnimation.value - startPosition
    /** It looks different from one at rest, for a finger. */
    internal val busy: Boolean get() = pressProgress != 0f || light != 0f || offset != Offset.Zero
    /** Something larger draws its glass and its light just now. Read while drawing. */
    internal var elsewhere: () -> Boolean = { false }
    /** A menu has taken over this button: do not read animated press state while hidden. */
    internal var hidden: () -> Boolean = { false }

    // Made at the first press: a list has one for each row
    private val shader by lazy(LazyThreadSafetyMode.NONE) {
        if (GlassSupport.shader) {
            RuntimeShader(
                """
uniform float2 size;
layout(color) uniform half4 color;
uniform float radius;
uniform float2 position;

half4 main(float2 coord) {
    float dist = distance(coord, position);
    float intensity = smoothstep(radius, 0.0, dist);
    return color * intensity;
}"""
            )
        } else {
            null
        }
    }

    /** Between the surface and what is on it. */
    val modifier: Modifier =
        Modifier.drawWithContent {
            if (!elsewhere() && !hidden()) drawLight(null, BlendMode.Plus)
            drawContent()
        }

    /**
     * Over all of it: for what has a picture or no surface of its own. [shape]: where nothing clips it. A veil and not added
     * light, which would leave nothing but white of a bright picture.
     */
    fun over(shape: Shape? = null): Modifier =
        Modifier.drawWithCache {
            val outline = shape?.createOutline(size, layoutDirection, this)
            onDrawWithContent {
                drawContent()
                drawLight(outline, BlendMode.SrcOver)
            }
        }

    private fun DrawScope.drawLight(outline: Outline?, blend: BlendMode) {
        val progress = light
        val hover = hover
        if (progress <= 0f && hover <= 0f) return
        fun fill(brush: Brush) =
            if (outline != null) drawOutline(outline, brush, blendMode = blend) else drawRect(brush, blendMode = blend)

        if (hover > 0f) fill(SolidColor(Color.White.copy(HoverFeel.Light * hover)))
        if (progress <= 0f) return
        val shader = shader
        if (shader != null) {
            fill(SolidColor(Color.White.copy((if (card) PressFeel.CardGlow else PressFeel.Glow) * progress)))
            shader.apply {
                val position = finger(size)
                setFloatUniform("size", size.width, size.height)
                setColorUniform("color", Color.White.copy((if (card) PressFeel.CardFinger else PressFeel.Finger) * progress))
                setFloatUniform("radius", size.minDimension * (if (card) 4f else PressFeel.Reach))
                setFloatUniform("position", position.x, position.y)
            }
            fill(ShaderBrush(shader.asComposeShader()))
        } else {
            fill(SolidColor(Color.White.copy((if (card) PressFeel.CardFlat else PressFeel.Flat) * progress)))
        }
    }

    /** Where the light is brightest, on something of [size]. */
    internal fun finger(size: Size): Offset = position(size, spot).inside(size)

    /**
     * The nearest point in the round-ended shape the buttons have, a little larger: so the light gathers at the edge a finger
     * is dragged over, by as much on every side. In their rectangle it would go around a square, and gather at its corners only.
     */
    private fun Offset.inside(size: Size): Offset {
        val round = size.minDimension / 2f
        val middle = Offset(x.fastCoerceIn(round, size.width - round), y.fastCoerceIn(round, size.height - round))
        val out = this - middle
        val far = out.getDistance()
        val limit = round * 1.4f
        return if (far <= limit) this else middle + out * (limit / far)
    }

    fun press(at: Offset) {
        release?.cancel()
        pressJob?.cancel()
        startPosition = at
        spot = at
        pressJob = animationScope.launch {
            launch { lightAnimation.animateTo(1f, LightComes) }
            launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
            launch { positionAnimation.snapTo(startPosition) }
        }
    }

    /** Stops the animations where they are (while another screen fades over this one), optionally snapping to rest once unseen. */
    fun freeze(reset: Boolean = false) {
        pressJob?.cancel()
        release?.cancel()
        if (reset && busy) {
            animationScope.launch {
                lightAnimation.snapTo(0f)
                pressProgressAnimation.snapTo(0f)
                positionAnimation.snapTo(startPosition)
            }
        }
    }

    fun release() {
        if (pressJob?.isActive != true) {
            if (release?.isActive != true && busy) cancel()
            return
        }
        release = animationScope.launch {
            // The springs need a tenth of a second to get there, a quick tap is shorter
            launch {
                withTimeoutOrNull(200) { snapshotFlow { light }.first { it >= 0.95f } }
                lightAnimation.animateTo(0f, LightGoes)
            }
            withTimeoutOrNull(200) { snapshotFlow { pressProgressAnimation.value }.first { it >= 0.95f } }
            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
            launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
        }
    }

    fun cancel() {
        pressJob?.cancel()
        release?.cancel()
        release = animationScope.launch {
            launch { lightAnimation.animateTo(0f, LightGoes) }
            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
            launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
        }
    }

    /** A mouse pointer has come over it, or has gone. */
    fun hover(over: Boolean) {
        animationScope.launch { hoverAnimation.animateTo(if (over) 1f else 0f, HoverFeel.Motion) }
    }

    val gestureModifier: Modifier =
        Modifier.pointerInput(animationScope) {
            inspectDragGestures(
                onDragStart = { down -> press(down.position) },
                onDragEnd = { release() },
                onDragCancel = { cancel() },
            ) { change, _ ->
                spot = change.position
                animationScope.launch { positionAnimation.snapTo(change.position) }
            }
        }.hovers(::hover)

    internal companion object {
        /** Those of iOS 26.1 (docs/ui/애플-자료.md 3.1): responses of 0.1 and 0.5 seconds, without a bounce. */
        const val Comes = 3950f
        const val Goes = 158f
        private val LightComes = spring(1f, Comes, 0.01f)
        private val LightGoes = spring(1f, Goes, 0.01f)
    }
}
