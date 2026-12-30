// 참고 없음: 시안 ui-prototype/y1/y1-5-intro.html 안 C. 픽셀 D 좌표는 ui/DalbitLoaderView.kt, 창과 유리는 GlassPopup/GlassDialogCard 재사용.
package com.limelight.ui.intro

import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.RoundedRectangle
import com.limelight.R
import com.limelight.ui.glass.ButtonTone
import com.limelight.ui.glass.GlassColors
import com.limelight.ui.glass.GlassDialogCard
import com.limelight.ui.glass.GlassIcon
import com.limelight.ui.glass.GlassPill
import com.limelight.ui.glass.GlassPopup
import com.limelight.ui.glass.GlassShapes
import com.limelight.ui.glass.GlassText
import com.limelight.ui.glass.GlassType
import com.limelight.ui.glass.PopupLook
import com.limelight.ui.glass.animationsOn
import com.limelight.ui.glass.atWindowEnd
import com.limelight.ui.glass.liquid.GlassMoves

/** Matches DalbitLoaderView's exact 12-pixel D stroke + 1 floating bit geometry. */
private val DalbitPixels: List<Pair<Float, Float>> = listOf(
    0f to 0f, 0f to 1f, 0f to 2f, 0f to 3f, 0f to 4f,
    1f to 4f, 2f to 4f, 3f to 3f, 3f to 2f, 3f to 1f, 2f to 0f, 1f to 0f,
    4.4f to -0.5f,
)
private val PixelShape = RoundedRectangle(2.8.dp)
private val IconBadgeShape = GlassShapes.Row
private val DotInactiveColor = Color.White.copy(alpha = 0.28f)

/**
 * 0.6s parallel brand opening drawn over the screen's live [NightWallpaper].
 * Holds [GlassMoves.hold] only while animating so idle pre-warming and tilt light updates never
 * stutter the fade-out, and releases immediately on completion or cancellation.
 * Reads animation progress solely in draw/layer phases to avoid recomposition.
 */
@Composable
internal fun IntroOpeningOverlay(onFinished: () -> Unit) {
    val activity = LocalActivity.current
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        if (activity != null && !animationsOn(activity)) {
            onFinished()
            return@LaunchedEffect
        }
        val release = GlassMoves.hold()
        try {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = IntroOpeningTiming.TOTAL_MS.toInt(),
                    easing = LinearEasing,
                ),
            )
        } finally {
            release()
        }
        onFinished()
    }

    val unitDp = 1.75.dp
    val cellDp = unitDp * 7.5f
    val stepDp = unitDp * 9f
    val boxW = unitDp * 47.1f
    val boxH = unitDp * 48f
    val topShift = unitDp * 4.5f

    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(GlassColors.Ground, alpha = IntroOpeningTiming.veilAlpha(progress.value))
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.graphicsLayer {
                val p = progress.value
                val scale = IntroOpeningTiming.contentScale(p)
                alpha = IntroOpeningTiming.markAlpha(p)
                scaleX = scale
                scaleY = scale
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(Modifier.size(width = boxW, height = boxH)) {
                DalbitPixels.forEachIndexed { index, (col, row) ->
                    val isBit = index == DalbitPixels.lastIndex
                    val x = stepDp * col
                    val y = stepDp * row + topShift
                    Box(
                        Modifier
                            .offset(x = x, y = y)
                            .size(cellDp)
                            .graphicsLayer {
                                val enter = IntroOpeningTiming.pixelProgress(progress.value, index, DalbitPixels.size)
                                val s = 0.45f + 0.55f * enter
                                alpha = enter
                                scaleX = s
                                scaleY = s
                            }
                            .then(
                                if (isBit) {
                                    Modifier.drawBehind {
                                        drawCircle(
                                            brush = Brush.radialGradient(
                                                colors = listOf(Color.White.copy(alpha = 0.42f), Color.Transparent),
                                                center = center,
                                                radius = size.maxDimension * 1.45f,
                                            ),
                                            radius = size.maxDimension * 1.45f,
                                            center = center,
                                        )
                                    }
                                } else Modifier
                            )
                            .background(if (isBit) Color.White else Color(0xFFEBEBF0), PixelShape),
                    )
                }
            }
            GlassText(
                text = stringResource(R.string.pcs_title),
                style = GlassType.H1.copy(fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
                modifier = Modifier.graphicsLayer {
                    val enter = IntroOpeningTiming.wordmarkProgress(progress.value)
                    alpha = enter
                    translationY = (1f - enter) * 10.dp.toPx()
                },
                maxLines = 1,
            )
        }
    }
}

private data class StepCopy(
    @DrawableRes val icon: Int,
    @StringRes val title: Int,
    @StringRes val body: Int,
)

private fun stepCopy(step: IntroStep): StepCopy = when (step) {
    IntroStep.CONNECT_PC -> StepCopy(R.drawable.gl_ic_monitor, R.string.intro_step_pc_title, R.string.intro_step_pc_body)
    IntroStep.CONTROL_DECK -> StepCopy(R.drawable.gl_ic_gamepad, R.string.intro_step_deck_title, R.string.intro_step_deck_body)
    IntroStep.QUICK_MENU -> StepCopy(R.drawable.gl_ic_chev_up, R.string.intro_step_menu_title, R.string.intro_step_menu_body)
}

/**
 * First-run (and replayable) 3-card Liquid Glass onboarding modal using [GlassPopup] + [GlassDialogCard]
 * so it refracts the selected Y4 wallpaper, follows the squircle/Apple-2026 rim rules, handles Esc/Back
 * and focus trapping, and snaps cleanly when system animations are off.
 */
@Composable
internal fun IntroOnboardingPopup(
    open: Boolean,
    onDismiss: () -> Unit,
) {
    val steps = IntroStep.entries
    var stepIndex by remember { mutableIntStateOf(0) }
    val nextFocus = remember { FocusRequester() }

    LaunchedEffect(open) {
        if (open) stepIndex = 0
    }

    GlassPopup(
        item = Unit.takeIf { open },
        onDismiss = onDismiss,
        look = { PopupLook.Window },
        first = { nextFocus },
    ) {
        val currentStep = steps[stepIndex.coerceIn(0, steps.lastIndex)]
        val isFirst = stepIndex <= 0
        val isLast = stepIndex >= steps.lastIndex
        val stepIndicatorLabel = stringResource(R.string.intro_step_indicator, stepIndex + 1, steps.size)

        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val compactHeight = maxHeight < 460.dp
            val cardPadding = if (compactHeight) PaddingValues(horizontal = 22.dp, vertical = 18.dp) else PaddingValues(28.dp)
            val iconBoxSize = if (compactHeight) 48.dp else 64.dp
            val iconSize = if (compactHeight) 22.dp else 28.dp
            val sectionGap = if (compactHeight) 10.dp else 16.dp
            val buttonLarge = !compactHeight

            GlassDialogCard(
                modifier = Modifier.padding(16.dp).widthIn(max = 520.dp).fillMaxWidth(),
                padding = cardPadding,
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(sectionGap),
                ) {
                    AnimatedContent(
                        targetState = currentStep,
                        transitionSpec = {
                            fadeIn(tween(180)) togetherWith fadeOut(tween(120)) using SizeTransform(clip = false)
                        },
                        label = "introStep",
                    ) { step ->
                        val copy = stepCopy(step)
                        Column(
                            Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(sectionGap),
                        ) {
                            Box(
                                Modifier
                                    .size(iconBoxSize)
                                    .background(GlassColors.Accent.copy(alpha = 0.18f), IconBadgeShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                GlassIcon(copy.icon, iconSize, GlassColors.Accent2)
                            }
                            Column(
                                Modifier.fillMaxWidth().heightIn(min = if (compactHeight) 64.dp else 88.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                GlassText(
                                    text = stringResource(copy.title),
                                    style = GlassType.H2.copy(
                                        fontSize = if (compactHeight) 20.sp else 22.sp,
                                        textAlign = TextAlign.Center,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                GlassText(
                                    text = stringResource(copy.body),
                                    style = GlassType.Body.copy(textAlign = TextAlign.Center),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }

                    Row(
                        Modifier.semantics { contentDescription = stepIndicatorLabel },
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        steps.forEachIndexed { idx, _ ->
                            val selected = idx == stepIndex
                            val dotWidth by animateDpAsState(if (selected) 24.dp else 8.dp, tween(180), label = "dotW")
                            val dotColor by animateColorAsState(if (selected) GlassColors.Accent else DotInactiveColor, tween(180), label = "dotC")
                            Box(Modifier.width(dotWidth).height(8.dp).background(dotColor, GlassShapes.Pill))
                        }
                    }
                }

                Spacer(Modifier.height(if (compactHeight) 2.dp else 6.dp))

                Row(
                    Modifier.atWindowEnd().fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassPill(
                        text = stringResource(R.string.intro_skip),
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp),
                        tone = ButtonTone.Neutral,
                        large = buttonLarge,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!isFirst) {
                            GlassPill(
                                text = stringResource(R.string.intro_prev),
                                onClick = { stepIndex = (stepIndex - 1).coerceAtLeast(0) },
                                modifier = Modifier.heightIn(min = 48.dp),
                                tone = ButtonTone.Neutral,
                                large = buttonLarge,
                            )
                        }
                        GlassPill(
                            text = stringResource(if (isLast) R.string.intro_start else R.string.intro_next),
                            onClick = {
                                if (isLast) onDismiss() else stepIndex = (stepIndex + 1).coerceAtMost(steps.lastIndex)
                            },
                            modifier = Modifier.heightIn(min = 48.dp).focusRequester(nextFocus),
                            tone = ButtonTone.Accent,
                            large = buttonLarge,
                        )
                    }
                }
            }
        }
    }
}
