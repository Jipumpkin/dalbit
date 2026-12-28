// Toggle and slider after Kyant0/AndroidLiquidGlass (catalog LiquidToggle and LiquidSlider),
// Apache License 2.0, https://github.com/Kyant0/AndroidLiquidGlass. Changes: Dalbit colours,
// plain Boolean/Float parameters, the edge of the knobs (KnobLens), and the flat versions below Android 13 (no lens shader).
package com.limelight.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.effects.blur
import com.limelight.ui.glass.liquid.DampedDragAnimation
import com.limelight.ui.glass.liquid.KnobRim
import kotlinx.coroutines.flow.collectLatest
import com.limelight.ui.glass.liquid.PillLight
import com.limelight.ui.glass.liquid.SharedPill
import com.limelight.ui.glass.liquid.knobLens
import com.limelight.ui.glass.liquid.pillLens

private val TrackColor = Color(0xFF787880).copy(alpha = 0.36f)

/** Of the knob, in the picture of what is behind it: that is larger, but begins at the corner of the knob. */
private fun DrawScope.middle(held: Float): Offset = KnobRim.room(this, held).let { center - Offset(it.toFloat(), it.toFloat()) }

/**
 * On/off switch. The knob turns into a clear lens while held or dragged and squashes with its
 * speed; the track fades to green. Not [enabled] it shows its state and does not move; who uses it dims it.
 */
@Composable
fun GlassToggle(
    checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, label: String? = null, enabled: Boolean = true,
) {
    if (!GlassSupport.shader) {
        FlatToggle(checked, onChange, modifier, label, enabled)
        return
    }
    val selected by rememberUpdatedState(checked)
    val onSelect by rememberUpdatedState(onChange)
    val touch by rememberUpdatedState(rememberTouchBack())
    val backdrop = LocalGlassBackdrop.current ?: emptyBackdrop()

    val density = LocalDensity.current
    val dragWidth = with(density) { 20.dp.toPx() }
    val animationScope = rememberCoroutineScope()
    var didDrag by remember { mutableStateOf(false) }
    var fraction by remember { mutableFloatStateOf(if (checked) 1f else 0f) }
    val drag = remember(animationScope) {
        DampedDragAnimation(
            animationScope = animationScope,
            initialValue = fraction,
            valueRange = 0f..1f,
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 1.5f,
            onDragStarted = {},
            onDragStopped = {
                if (didDrag) {
                    fraction = if (targetValue >= 0.5f) 1f else 0f
                    if ((fraction == 1f) != selected) touch.switched(fraction == 1f)
                    onSelect(fraction == 1f)
                    didDrag = false
                } else {
                    fraction = if (selected) 0f else 1f
                    touch.switched(fraction == 1f)
                    onSelect(fraction == 1f)
                }
            },
            onDrag = { _, dragAmount ->
                if (!didDrag) didDrag = dragAmount.x != 0f
                fraction = (fraction + dragAmount.x / dragWidth).fastCoerceIn(0f, 1f)
            },
        )
    }
    LaunchedEffect(drag) {
        snapshotFlow { fraction }.collectLatest { drag.updateValue(it) }
    }
    LaunchedEffect(drag) {
        snapshotFlow { selected }.collectLatest { isOn ->
            val target = if (isOn) 1f else 0f
            if (target != fraction) {
                fraction = target
                drag.animateToValue(target)
            }
        }
    }

    val trackBackdrop = rememberLayerBackdrop()
    Box(
        modifier.semantics {
            role = Role.Switch
            stateDescription = if (checked) "켜짐" else "꺼짐"
            if (label != null) contentDescription = label
            if (!enabled) disabled()
        },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .layerBackdrop(trackBackdrop)
                .drawBehind { drawOutline(SharedPill.createOutline(size, layoutDirection, this), lerp(TrackColor, GlassColors.Ok, drag.value)) }
                .size(64.dp, 28.dp)
        )
        Box(
            Modifier
                .graphicsLayer {
                    val padding = 2.dp.toPx()
                    translationX = lerp(padding, padding + dragWidth, drag.value)
                }
                .then(if (enabled) drag.modifier else Modifier)
                .pillLens(
                    backdrop = rememberCombinedBackdrop(
                        backdrop,
                        rememberBackdrop(trackBackdrop) { drawBackdrop ->
                            val progress = drag.pressProgress
                            scale(lerp(2f / 3f, 0.75f, progress), lerp(0f, 0.75f, progress), middle(progress)) { drawBackdrop() }
                        },
                    ),
                    light = remember { PillLight.knob() },
                    held = { drag.pressProgress },
                    effects = {
                        val progress = drag.pressProgress
                        blur(8.dp.toPx() * (1f - progress))
                        knobLens(progress, deep = 5.dp, amount = 10.dp, rim = KnobRim.Switch)
                    },
                    move = {
                        scaleX = drag.scaleX
                        scaleY = drag.scaleY
                        val velocity = drag.velocity / 50f
                        scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                        scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                    },
                    surface = { drawRect(Color.White.copy(alpha = 1f - drag.pressProgress)) },
                )
                .size(40.dp, 24.dp)
        )
    }
}

/** Track with accent fill and a knob that turns into a lens while held; [value] is 0..1. [rest]: the default, which can be felt. */
@Composable
fun GlassSlider(value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier, rest: Float? = null) {
    val touch by rememberUpdatedState(rememberTouchBack())
    val stops = remember(rest) { SliderStops(rest) }
    if (!GlassSupport.shader) {
        FlatSlider(value, onChange, modifier, stops) { touch.tick() }
        return
    }
    val current by rememberUpdatedState(value)
    val onValueChange by rememberUpdatedState(onChange)
    val backdrop = LocalGlassBackdrop.current ?: emptyBackdrop()
    val trackBackdrop = rememberLayerBackdrop()
    val range = 0f..1f

    BoxWithConstraints(
        modifier.fillMaxWidth().height(36.dp).padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val trackWidth = constraints.maxWidth
        val animationScope = rememberCoroutineScope()
        val pull = rememberSliderPull()
        var didDrag by remember { mutableStateOf(false) }
        val drag = remember(animationScope, pull, stops) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = current,
                valueRange = range,
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 1.5f,
                onDragStarted = {
                    pull.grab(targetValue, trackWidth.toFloat())
                    stops.start(targetValue)
                },
                onDragStopped = {
                    pull.release()
                    if (didDrag) onValueChange(targetValue)
                },
                onDrag = { _, dragAmount ->
                    if (!didDrag) didDrag = dragAmount.x != 0f
                    if (didDrag) {
                        val to = pull.move(dragAmount.x, trackWidth.toFloat())
                        if (stops.reaches(to)) touch.tick()
                        onValueChange(to)
                    }
                },
            )
        }
        LaunchedEffect(drag) {
            snapshotFlow { current }.collectLatest { if (drag.targetValue != it) drag.updateValue(it) }
        }

        // The layer of the pull is inside, so the lens over the track sees it as well
        Box(Modifier.layerBackdrop(trackBackdrop)) { Box(Modifier.graphicsLayer { with(pull) { track(size.width) } }) {
            Box(
                Modifier
                    .background(TrackColor, GlassShapes.Pill)
                    .pointerInput(animationScope) {
                        detectTapGestures { position ->
                            val target = (position.x / trackWidth).coerceIn(range)
                            drag.animateToValue(target)
                            onValueChange(target)
                        }
                    }
                    .height(6.dp)
                    .fillMaxWidth()
            )
            Box(
                Modifier
                    .background(GlassColors.Accent, GlassShapes.Pill)
                    .height(6.dp)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val width = (constraints.maxWidth * drag.progress).fastRoundToInt()
                        layout(width, placeable.height) { placeable.place(0, 0) }
                    }
            )
        } }

        Box(
            Modifier
                .graphicsLayer {
                    translationX = (-size.width / 2f + trackWidth * drag.progress)
                        .fastCoerceIn(-size.width / 4f, trackWidth - size.width * 3f / 4f) + pull.out
                }
                .then(drag.modifier)
                .pillLens(
                    backdrop = rememberCombinedBackdrop(
                        backdrop,
                        rememberBackdrop(trackBackdrop) { drawBackdrop ->
                            val progress = drag.pressProgress
                            scale(lerp(2f / 3f, 1f, progress), lerp(0f, 1f, progress), middle(progress)) { drawBackdrop() }
                        },
                    ),
                    light = remember { PillLight.knob() },
                    held = { drag.pressProgress },
                    effects = {
                        val progress = drag.pressProgress
                        blur(8.dp.toPx() * (1f - progress))
                        knobLens(progress, deep = 10.dp, amount = 14.dp, rim = KnobRim.Slider)
                    },
                    move = {
                        scaleX = drag.scaleX
                        scaleY = drag.scaleY
                        val velocity = drag.velocity / 10f
                        scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                        scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                    },
                    surface = { drawRect(Color.White.copy(alpha = 1f - drag.pressProgress)) },
                )
                .size(40.dp, 24.dp)
        )
    }
}
