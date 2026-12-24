// Ported from Kyant0/AndroidLiquidGlass (catalog app), Apache License 2.0,
// https://github.com/Kyant0/AndroidLiquidGlass. Changes: package name, the strength (PressFeel), a tap that is over
// before the light is there shows it all the same, the light fades from its middle on and reaches further, it stays in the
// round shape and not in its rectangle, it can lie over the content, a card can press it without the gesture (CardPress), and
// a glass of its own shape can draw it (DropGlass).
package com.limelight.ui.glass.liquid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.util.fastCoerceIn
import com.kyant.backdrop.RuntimeShader
import com.kyant.backdrop.asComposeShader
import com.limelight.ui.glass.GlassSupport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class InteractiveHighlight(
    val animationScope: CoroutineScope,
    /** On something as large as a card the light would be a spot with an edge, and too bright under text. */
    private val card: Boolean = false,
    val position: (size: Size, offset: Offset) -> Offset = { _, offset -> offset }
) {

    private val pressProgressAnimationSpec =
        spring(0.5f, 300f, 0.001f)
    private val positionAnimationSpec =
        spring(0.5f, 300f, Offset.VisibilityThreshold)

    private val pressProgressAnimation =
        Animatable(0f, 0.001f)
    private val positionAnimation =
        Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)

    private var startPosition = Offset.Zero
    private var release: Job? = null
    val pressProgress: Float get() = pressProgressAnimation.value
    val offset: Offset get() = positionAnimation.value - startPosition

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
            drawLight(null, BlendMode.Plus)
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
        val progress = pressProgressAnimation.value
        if (progress <= 0f) return
        fun fill(brush: Brush) =
            if (outline != null) drawOutline(outline, brush, blendMode = blend) else drawRect(brush, blendMode = blend)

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
    internal fun finger(size: Size): Offset = position(size, positionAnimation.value).inside(size)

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
        startPosition = at
        animationScope.launch {
            launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
            launch { positionAnimation.snapTo(startPosition) }
        }
    }

    fun release() {
        release = animationScope.launch {
            // The spring needs a tenth of a second to get there, a quick tap is shorter
            withTimeoutOrNull(200) { snapshotFlow { pressProgressAnimation.value }.first { it >= 0.95f } }
            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
            launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
        }
    }

    fun cancel() {
        animationScope.launch {
            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
            launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
        }
    }

    val gestureModifier: Modifier =
        Modifier.pointerInput(animationScope) {
            inspectDragGestures(
                onDragStart = { down -> press(down.position) },
                onDragEnd = { release() },
                onDragCancel = { cancel() },
            ) { change, _ ->
                animationScope.launch { positionAnimation.snapTo(change.position) }
            }
        }
}
