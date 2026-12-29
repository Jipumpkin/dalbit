// Toggle and slider after Kyant0/AndroidLiquidGlass (catalog LiquidToggle and LiquidSlider),
// Apache License 2.0, https://github.com/Kyant0/AndroidLiquidGlass. Changes: Dalbit colours,
// plain Boolean/Float parameters, iPhone iOS 26 Settings visuals & knob lens (2026-12-29),
// magnetic slider checkpoints (SliderDetent), and flat versions below Android 13 (no lens shader).
package com.limelight.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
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
import kotlinx.coroutines.flow.collectLatest
import com.limelight.ui.glass.liquid.PillLight
import com.limelight.ui.glass.liquid.SharedPill
import com.limelight.ui.glass.liquid.knobLens
import com.limelight.ui.glass.liquid.pillLens
import kotlin.math.abs

private val ToggleTrackColor = Color(0xFF787880).copy(alpha = 0.40f)
private val SliderTrackColor = Color(0xFF787880).copy(alpha = 0.24f)
private val CheckpointDotColor = Color.White.copy(alpha = 0.22f)

/**
 * On/off switch. The knob turns into a clear lens while held or dragged and squashes with its
 * speed; the track smoothly flips green past halfway. Not [enabled] it shows its state and does not move; who uses it dims it.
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
    val dragWidth = with(density) { 22.dp.toPx() }
    val animationScope = rememberCoroutineScope()
    var didDrag by remember { mutableStateOf(false) }
    var fraction by remember { mutableFloatStateOf(if (checked) 1f else 0f) }
    val trackFill = remember { Animatable(if (checked) 1f else 0f) }
    val drag = remember(animationScope) {
        DampedDragAnimation(
            animationScope = animationScope,
            initialValue = fraction,
            valueRange = 0f..1f,
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 1.56f,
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
    val trackOn = if (didDrag) fraction >= 0.5f else selected
    LaunchedEffect(trackOn) {
        trackFill.animateTo(if (trackOn) 1f else 0f, spring(dampingRatio = 1f, stiffness = 320f, visibilityThreshold = 0.002f))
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
                .drawBehind { drawOutline(SharedPill.createOutline(size, layoutDirection, this), lerp(ToggleTrackColor, GlassColors.Ok, trackFill.value)) }
                .size(63.dp, 28.dp)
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
                            scale(lerp(2f / 3f, 0.75f, progress), lerp(0f, 0.75f, progress)) { drawBackdrop() }
                        },
                    ),
                    light = remember { PillLight.knob() },
                    held = { drag.pressProgress },
                    effects = {
                        val progress = drag.pressProgress
                        blur(8.dp.toPx() * (1f - progress))
                        knobLens(progress, deep = 3.85.dp, amount = 7.7.dp)
                    },
                    move = {
                        scaleX = drag.scaleX
                        scaleY = drag.scaleY
                        val stretch = (abs(drag.velocity) / 50f * 0.45f).fastCoerceIn(0f, 0.14f)
                        scaleX *= 1f + stretch
                        scaleY /= 1f + stretch
                    },
                    surface = { drawRect(Color.White.copy(alpha = 1f - drag.pressProgress)) },
                )
                .size(37.dp, 24.dp)
        )
    }
}

/** Track with accent fill and a knob that turns into a lens while held; [value] is 0..1. [rest]: the default, which can be felt. */
@Composable
fun GlassSlider(value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier, rest: Float? = null) {
    val touch by rememberUpdatedState(rememberTouchBack())
    val stops = remember(rest) { SliderStops(rest) }
    if (!GlassSupport.shader) {
        FlatSlider(value, onChange, modifier, stops, rest) { touch.tick() }
        return
    }
    val current by rememberUpdatedState(value)
    val onValueChange by rememberUpdatedState(onChange)
    val backdrop = LocalGlassBackdrop.current ?: emptyBackdrop()
    val trackBackdrop = rememberLayerBackdrop()
    val detent = rememberSliderDetent()
    val density = LocalDensity.current
    val knobWidthPx = with(density) { SliderKnobWidth.toPx() }
    val knobHalfPx = knobWidthPx / 2f
    val range = 0f..1f

    BoxWithConstraints(
        modifier.fillMaxWidth().height(36.dp).padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val trackWidth = constraints.maxWidth
        val travel by rememberUpdatedState((trackWidth - knobWidthPx).coerceAtLeast(1f))
        val animationScope = rememberCoroutineScope()
        val pull = rememberSliderPull()
        var didDrag by remember { mutableStateOf(false) }
        val drag = remember(animationScope, pull, stops, detent) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = current,
                valueRange = range,
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 1.56f,
                onDragStarted = {
                    didDrag = false
                    pull.grab(current, travel)
                    detent.start(current, travel)
                    stops.start(current)
                },
                onDragStopped = {
                    pull.release()
                    if (didDrag) {
                        onValueChange(targetValue)
                        didDrag = false
                    }
                },
                onDrag = { _, dragAmount ->
                    if (!didDrag) didDrag = dragAmount.x != 0f
                    if (didDrag) {
                        pull.move(dragAmount.x, travel)
                        val prevLock = detent.lockedCheckpoint
                        val to = detent.resolve(pull.fingerPx, travel)
                        val snapped = detent.lockedCheckpoint != null && detent.lockedCheckpoint != prevLock
                        if (snapped || stops.reaches(to)) touch.tick()
                        onValueChange(to)
                    }
                },
            )
        }
        LaunchedEffect(drag) {
            snapshotFlow { current }.collectLatest { if (drag.targetValue != it) drag.updateValue(it) }
        }

        // The layer of the pull and checkpoint dots is inside, so the lens over the track sees them as well
        Box(
            Modifier
                .fillMaxWidth()
                .height(36.dp)
                .layerBackdrop(trackBackdrop),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .graphicsLayer { with(pull) { track(size.width) } }
                    .pointerInput(animationScope, detent, stops) {
                        detectTapGestures { position ->
                            val target = detent.snapTap(position.x - knobHalfPx, travel)
                            if (stops.reaches(target) || SliderCheckpoints.any { abs(target - it) < 0.0001f }) touch.tick()
                            drag.animateToValue(target)
                            onValueChange(target)
                        }
                    }
                    .drawBehind {
                        val knobHalf = SliderKnobHalf.toPx()
                        val dotTravel = (size.width - knobHalf * 2f).coerceAtLeast(0f)
                        val dotY = size.height / 2f + 8.7.dp.toPx()
                        val dotR = 1.5.dp.toPx()
                        for (cp in SliderCheckpoints) {
                            drawCircle(CheckpointDotColor, dotR, Offset(knobHalf + cp * dotTravel, dotY))
                        }
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    Modifier
                        .background(SliderTrackColor, GlassShapes.Pill)
                        .height(6.dp)
                        .fillMaxWidth()
                )
                Box(
                    Modifier
                        .background(GlassColors.Accent, GlassShapes.Pill)
                        .height(6.dp)
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            val width = sliderFillWidth(drag.progress, constraints.maxWidth.toFloat(), knobWidthPx)
                            layout(width, placeable.height) { placeable.place(0, 0) }
                        }
                )
            }
        }

        Box(
            Modifier
                .graphicsLayer {
                    translationX = drag.progress.fastCoerceIn(0f, 1f) * (trackWidth - size.width).coerceAtLeast(0f) + pull.out
                }
                .then(drag.modifier)
                .pillLens(
                    backdrop = rememberCombinedBackdrop(
                        backdrop,
                        rememberBackdrop(trackBackdrop) { drawBackdrop ->
                            val progress = drag.pressProgress
                            scale(lerp(2f / 3f, 1f, progress), lerp(0f, 1f, progress)) { drawBackdrop() }
                        },
                    ),
                    light = remember { PillLight.knob() },
                    held = { drag.pressProgress },
                    effects = {
                        val progress = drag.pressProgress
                        blur(8.dp.toPx() * (1f - progress))
                        knobLens(progress, deep = 4.2.dp, amount = 7.1.dp)
                    },
                    move = {
                        scaleX = drag.scaleX
                        scaleY = drag.scaleY
                        val stretch = (abs(drag.velocity) / 10f * 0.35f).fastCoerceIn(0f, 0.12f)
                        scaleX *= 1f + stretch
                        scaleY /= 1f + stretch
                    },
                    surface = { drawRect(Color.White.copy(alpha = 1f - drag.pressProgress)) },
                )
                .size(SliderKnobWidth, 24.dp)
        )
    }
}
