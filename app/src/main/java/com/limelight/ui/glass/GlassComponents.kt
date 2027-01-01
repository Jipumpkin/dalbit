package com.limelight.ui.glass

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.graphicsLayer
import com.limelight.ui.glass.liquid.EdgeLine
import com.limelight.ui.glass.liquid.Shared
import com.limelight.ui.glass.liquid.InteractiveHighlight
import com.limelight.ui.glass.liquid.PressFeel
import com.limelight.ui.glass.liquid.SharedPill
import com.limelight.ui.glass.liquid.liquidClickable
import com.limelight.ui.glass.liquid.liquidPress
import com.limelight.ui.glass.liquid.rememberCardPress
import com.limelight.ui.glass.liquid.rememberLiquidPress
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---- press feedback -------------------------------------------------------------------------

/**
 * Something to press that is not glass itself: a row, a menu item, a tile. It lights up and swells a little, as the glass
 * buttons do (user, 2026-12-24; the kit had it shrink). The light lies over all of it, in [shape].
 */
@Composable
fun Modifier.pressable(
    onClick: () -> Unit,
    enabled: Boolean = true,
    role: Role = Role.Button,
    label: String? = null,
    /** Outline of the light and the focus ring. */
    shape: Shape = GlassShapes.Pill,
    /** False where something else answers the finger. */
    answers: Boolean = true,
): Modifier {
    val press = rememberCardPress(PressFeel.Row, alone = false)
    // In a menu out of a button the finger may come from another row, or from the button
    val hand = LocalMenuHand.current
    return this
        .then(if (hand != null && enabled) hand.row(onClick) else Modifier)
        .then(if (answers) Modifier.graphicsLayer {
            press.layer(this)
            if (press.scale != 1f) compositingStrategy = ClipInScaled
        } else Modifier)
        .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
        .focusRing(shape)
        .clickable(press.source, indication = null, enabled = enabled, role = role, onClick = onClick)
        .then(if (answers) press.light.over(shape) else Modifier)
        .then(if (answers && enabled) Modifier.hovers(press.light::hover) else Modifier)
}

/** True inside a dialog: secondary text is drawn with the Plus blend mode. */
val LocalGlassPlusText = androidx.compose.runtime.staticCompositionLocalOf { false }

// ---- icons and text -------------------------------------------------------------------------

@Composable
fun GlassIcon(@DrawableRes icon: Int, size: Dp = 20.dp, tint: Color = Color.Unspecified, modifier: Modifier = Modifier) {
    val local = LocalGlassContentColor.current
    val color = when {
        tint != Color.Unspecified -> tint
        local != Color.Unspecified -> local
        else -> GlassColors.T1
    }
    Image(
        painterResource(icon),
        contentDescription = null,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(color),
    )
}

@Composable
fun GlassText(
    text: String,
    style: TextStyle = GlassType.Label,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    /** Characters to highlight: what a search found. */
    mark: IntRange? = null,
) {
    // Inside an adaptive surface the kit's white turns black over light pictures, keeping each
    // style's own transparency.
    val local = LocalGlassContentColor.current
    val resolved = when {
        color != Color.Unspecified -> style.copy(color = color)
        local != Color.Unspecified -> style.copy(color = local.copy(alpha = local.alpha * style.color.alpha))
        else -> style
    }
    // Secondary text in dialogs is added onto the glass ("plus lighter"), as catalog DialogContent.
    val plus = LocalGlassPlusText.current && resolved.color.alpha < 1f
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    BasicText(
        text,
        (if (plus) modifier.graphicsLayer(blendMode = androidx.compose.ui.graphics.BlendMode.Plus) else modifier)
            .then(if (mark != null) Modifier.drawBehind { layout?.let { drawMark(it, mark) } } else Modifier),
        style = resolved,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = if (mark != null) ({ layout = it }) else null,
    )
}

/** A rounded box behind [mark], one on each line it is on. */
private fun DrawScope.drawMark(layout: TextLayoutResult, mark: IntRange) {
    val radius = CornerRadius(4.dp.toPx())
    for (line in 0 until layout.lineCount) {
        val start = maxOf(mark.first, layout.getLineStart(line))
        val end = minOf(mark.last + 1, layout.getLineEnd(line, visibleEnd = true))
        if (start >= end) continue
        val left = layout.getBoundingBox(start).left - 2.dp.toPx()
        val right = layout.getBoundingBox(end - 1).right + 2.dp.toPx()
        val top = layout.getLineTop(line)
        drawRoundRect(
            GlassColors.Accent.copy(alpha = 0.35f), Offset(left, top), Size(right - left, layout.getLineBottom(line) - top), radius,
        )
    }
}

// ---- buttons --------------------------------------------------------------------------------

/**
 * Button colours, only for emphasis: accent, wake (ok), sleep (warn), danger. [glassTint] makes the button coloured glass
 * (catalog LiquidButton's tint: hue blend, then the colour at [tintAlpha]); [fill] is its solid look where there is no glass,
 * and in windows and panels, which are glass themselves ([LocalOnGlass]).
 */
enum class ButtonTone(val fill: Color?, val text: Color, val glassTint: Color? = null, val tintAlpha: Float = 0.75f) {
    /** Glass over a wallpaper. */
    Glass(null, GlassColors.T1),
    Neutral(Color.White.copy(alpha = 0.14f), GlassColors.T1),
    Fill2(GlassColors.Fill2, GlassColors.T1),
    Accent(GlassColors.Accent, Color.White, GlassColors.Accent),
    Ok(GlassColors.Ok, Color.White, GlassColors.Ok),
    Warn(Color(0xE0FF9F0A), Color.White, Color(0xFFFF9F0A)),
    /** Lightly tinted: red text on faintly red glass, so a delete never shouts. */
    Danger(Color(0x33FF453A), GlassColors.DangerText, Color(0xFFFF453A), 0.22f),
    Ghost(Color.Transparent, GlassColors.T1),
}

/** What a button of this tone is painted with, for a menu that comes out of it. Null for plain glass. */
@Composable
internal fun ButtonTone.paint(): (() -> Color)? {
    if (this == ButtonTone.Glass) return null
    val glassOn = LocalGlassBackdrop.current != null && GlassSupport.blur && !LocalOnGlass.current
    return remember(this, glassOn) { { if (glassOn && glassTint != null) GlassLook.dye(glassTint, tintAlpha) else fill!! } }
}

/** What is only painted swells as what is on other glass does. */
@Composable
private fun rememberLiquidPress(tone: ButtonTone): InteractiveHighlight =
    if (tone == ButtonTone.Glass || tone.glassTint != null) rememberLiquidPress() else rememberLiquidPress(PressFeel.Swell)

@Composable
private fun Modifier.buttonSurface(
    tone: ButtonTone,
    shape: Shape,
    press: InteractiveHighlight? = null,
    luminance: GlassLuminance? = null,
): Modifier {
    val glassOn = LocalGlassBackdrop.current != null && GlassSupport.blur && !LocalOnGlass.current
    val block: (GraphicsLayerScope.() -> Unit)? = remember(press) { press?.let { p -> { liquidPress(p) } } }
    val elsewhere = remember(press) { press?.let { { it.elsewhere() || it.hidden() } } }
    return if (tone == ButtonTone.Glass) this.glass(shape, layerBlock = block, luminance = luminance, elsewhere = elsewhere)
    else if (glassOn && tone.glassTint != null) this.glass(shape, layerBlock = block, tint = tone.glassTint, tintAlpha = tone.tintAlpha, elsewhere = elsewhere)
    else this.then(if (block != null) Modifier.graphicsLayer(block) else Modifier)
        .clip(shape).background(tone.fill!!).then(
        if (tone == ButtonTone.Accent || tone == ButtonTone.Ok || tone == ButtonTone.Warn) Modifier.topSheen(shape) else Modifier
    )
}

/** The 1px light line on the top edge of solid emphasis buttons (`inset 0 1px 0 rgba(255,255,255,.35)`). */
fun Modifier.topSheen(shape: Shape): Modifier =
    this.border(0.5.dp, Color.White.copy(alpha = 0.22f), shape)

/** Round icon button: 44 (default), 52 (lg) or 60 (xl) dp. */
@Composable
internal fun GlassIconButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    tone: ButtonTone = ButtonTone.Glass,
    iconTint: Color = Color.Unspecified,
    iconSize: Dp = 20.dp,
    /** Over cover art: the glass and icon adapt to a light picture (see [GlassLuminance]). */
    adaptive: Boolean = false,
    /** With [adaptive]: how bright it is there, for the first frame. */
    light: Float? = null,
    /** For a button that turns into a menu. */
    menu: PopupButton? = null,
) {
    val press = rememberLiquidPress(tone)
    val luminance = if (adaptive && tone == ButtonTone.Glass) rememberGlassLuminance(light) else null
    val tint = when {
        iconTint != Color.Unspecified -> iconTint
        luminance != null -> luminance.contentColor
        else -> tone.text
    }
    val join = LocalGlassJoin.current?.takeIf { (tone == ButtonTone.Glass || tone.glassTint != null) && luminance == null }
    Box(
        modifier
            .then(join?.place(press, menu, tint = { tone.glassTint?.let { it to tone.tintAlpha } }) ?: Modifier)
            .then(menu?.place(press, luminance, tone.paint()) ?: Modifier)
            .size(size)
            .buttonSurface(tone, CircleShape, press, luminance)
            .liquidClickable(press, onClick, label = label)
            .then(if (menu != null) Modifier.opensHeld(menu, press, onClick) else Modifier)
            .then(menu?.face() ?: Modifier),
        contentAlignment = Alignment.Center,
    ) { GlassIcon(icon, iconSize, tint) }
}

/** Capsule button with optional leading icon: 44 dp, or 52 dp bold when [large]. */
@Composable
internal fun GlassPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    tone: ButtonTone = ButtonTone.Neutral,
    large: Boolean = false,
    enabled: Boolean = true,
    /** Over cover art: the glass and text adapt to a light picture (see [GlassLuminance]). */
    adaptive: Boolean = false,
    /** With [adaptive]: how bright it is there, for the first frame. */
    light: Float? = null,
    /** For a button whose work takes a while. True while it does: a mark turns in it. Its width goes smoothly after its text. */
    busy: Boolean? = null,
    /** For a button that turns into a question. */
    menu: PopupButton? = null,
) {
    val press = rememberLiquidPress(tone)
    val luminance = if (adaptive && tone == ButtonTone.Glass) rememberGlassLuminance(light) else null
    val textColor = luminance?.contentColor ?: tone.text
    val join = LocalGlassJoin.current?.takeIf { (tone == ButtonTone.Glass || tone.glassTint != null) && luminance == null }
    Row(
        modifier
            .then(join?.place(press, menu, tint = { tone.glassTint?.let { it to tone.tintAlpha } }) ?: Modifier)
            .then(menu?.place(press, luminance, tone.paint()) ?: Modifier)
            .heightIn(min = if (large) 52.dp else 44.dp)
            .buttonSurface(tone, GlassShapes.Pill, press, luminance)
            .liquidClickable(press, onClick, enabled)
            .then(menu?.face() ?: Modifier)
            .padding(horizontal = if (large) 24.dp else 18.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        val face = @Composable { waits: Boolean, says: String ->
            if (waits) GlassSpinner()
            if (icon != null) GlassIcon(icon, 18.dp, textColor)
            GlassText(
                says,
                if (large) GlassType.Label.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold) else GlassType.Label,
                color = textColor,
                maxLines = 2,
            )
        }
        if (busy == null) face(false, text) else AnimatedContent(
            busy to text,
            transitionSpec = {
                // The new text comes when there is room for it. What the button swells to is not cut off
                fadeIn(tween(160, delayMillis = 90)) togetherWith fadeOut(tween(80)) using SizeTransform(clip = false) { _, _ ->
                    spring(1f, 440f, IntSize.VisibilityThreshold)
                }
            },
            contentAlignment = Alignment.Center, label = "busy",
        ) { (waits, says) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { face(waits, says) }
        }
    }
}

/** A capsule button of glass, as high as the round ones of the top bar, with what the caller puts in it. */
@Composable
internal fun GlassCapsule(
    onClick: () -> Unit, label: String, modifier: Modifier = Modifier,
    /** Less than at the start where an arrow ends it. */
    end: Dp = 18.dp,
    /** For a button that turns into a menu. */
    menu: PopupButton? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val press = rememberLiquidPress()
    Row(
        modifier
            .then(LocalGlassJoin.current?.place(press, menu) ?: Modifier)
            .then(menu?.place(press, null) ?: Modifier)
            .height(52.dp)
            .buttonSurface(ButtonTone.Glass, GlassShapes.Pill, press)
            .liquidClickable(press, onClick, label = label)
            .then(if (menu != null) Modifier.opensHeld(menu, press, onClick) else Modifier)
            .then(menu?.face() ?: Modifier)
            .padding(start = 18.dp, end = end),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

// ---- small status pieces --------------------------------------------------------------------

enum class BadgeTone(val fill: Color, val text: Color) {
    Neutral(GlassColors.Fill2, GlassColors.T2),
    Ok(Color(0x3830D158), GlassColors.OkText),
    /** App level ("이 앱에서 변경"). */
    Accent(Color(0x470A84FF), GlassColors.AccentText),
    /** PC level ("이 PC"). */
    Teal(Color(0x3840C8E0), GlassColors.TealText),
    Warn(Color(0x38FF9F0A), GlassColors.WarnText),
    Danger(Color(0x38FF453A), GlassColors.DangerText),
}

@Composable
fun GlassBadge(text: String, tone: BadgeTone = BadgeTone.Neutral, modifier: Modifier = Modifier) {
    Box(
        modifier.heightIn(min = 22.dp).background(tone.fill, SharedPill).padding(horizontal = 9.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) { GlassText(text, GlassType.Cap.copy(fontWeight = FontWeight.Medium), color = tone.text, maxLines = 1) }
}

enum class DotTone(val color: Color, val glow: Boolean) {
    Online(GlassColors.Ok, true), Offline(Color(0xFF8E8E93), false), Warn(GlassColors.Warn, true)
}

@Composable
fun StatusDot(tone: DotTone = DotTone.Online, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(9.dp)
            .then(if (tone.glow) Modifier.shadow(6.dp, CircleShape, ambientColor = tone.color, spotColor = tone.color) else Modifier)
            .clip(CircleShape)
            .background(tone.color)
    )
}

// ---- controls -------------------------------------------------------------------------------

/** iOS switch, 51x31, green when on. */
@Composable
internal fun FlatToggle(
    checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, label: String? = null, enabled: Boolean = true,
) {
    val touch = rememberTouchBack()
    val knob by animateDpAsState(if (checked) 22.dp else 2.dp, spring(dampingRatio = 0.7f), label = "knob")
    Box(
        modifier
            .size(51.dp, 31.dp)
            .pressable({ touch.switched(!checked); onChange(!checked) }, enabled, role = Role.Switch, label = label)
            .clip(GlassShapes.Pill)
            .background(if (checked) GlassColors.Ok else Color(0x5C787880)),
    ) {
        Box(
            Modifier
                .offset(x = knob, y = 2.dp)
                .size(27.dp)
                .shadow(3.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

/** Track with accent fill and a white 37x24dp pill knob; [value] is 0..1. */
@Composable
internal fun FlatSlider(
    value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier, stops: SliderStops, rest: Float? = null, onStop: () -> Unit,
) {
    val change by rememberUpdatedState(onChange)
    val current by rememberUpdatedState(value)
    val stop by rememberUpdatedState(onStop)
    val pull = rememberSliderPull()
    val detent = rememberSliderDetent()
    val density = LocalDensity.current
    val knobWidthPx = with(density) { SliderKnobWidth.toPx() }
    val knobHalfPx = knobWidthPx / 2f
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(36.dp)
            .padding(horizontal = 14.dp)
            .pointerInput(detent, stops) {
                detectTapGestures {
                    val travel = (size.width - knobWidthPx).coerceAtLeast(1f)
                    val target = detent.snapTap(it.x - knobHalfPx, travel)
                    if (stops.reaches(target) || SliderCheckpoints.any { cp -> kotlin.math.abs(target - cp) < 0.0001f }) stop()
                    change(target)
                }
            }
            .pointerInput(pull, stops, detent) {
                detectDragGestures(
                    onDragStart = {
                        val travel = (size.width - knobWidthPx).coerceAtLeast(1f)
                        pull.grab(current, travel)
                        detent.start(current, travel)
                        stops.start(current)
                    },
                    onDragEnd = pull::release,
                    onDragCancel = pull::release,
                ) { finger, _ ->
                    val travel = (size.width - knobWidthPx).coerceAtLeast(1f)
                    pull.to(finger.position.x - knobHalfPx, travel)
                    val prevLock = detent.lockedCheckpoint
                    val to = detent.resolve(pull.fingerPx, travel)
                    val snapped = detent.lockedCheckpoint != null && detent.lockedCheckpoint != prevLock
                    if (snapped || stops.reaches(to)) stop()
                    change(to)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val trackWidth = constraints.maxWidth.toFloat()
        Box(
            Modifier
                .fillMaxWidth()
                .height(36.dp)
                .graphicsLayer { with(pull) { track(size.width) } }
                .drawBehind {
                    val knobHalf = SliderKnobHalf.toPx()
                    val dotTravel = (size.width - knobHalf * 2f).coerceAtLeast(0f)
                    val dotY = size.height / 2f + 8.7.dp.toPx()
                    val dotR = 1.5.dp.toPx()
                    val dotColor = Color.White.copy(alpha = 0.22f)
                    for (cp in SliderCheckpoints) {
                        drawCircle(dotColor, dotR, Offset(knobHalf + cp * dotTravel, dotY))
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(6.dp).background(Color(0xFF787880).copy(alpha = 0.24f), GlassShapes.Pill))
            Box(
                Modifier
                    .height(6.dp)
                    .background(GlassColors.Accent, GlassShapes.Pill)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val width = sliderFillWidth(value, constraints.maxWidth.toFloat(), knobWidthPx)
                        layout(width, placeable.height) { placeable.place(0, 0) }
                    }
            )
        }
        Box(
            Modifier
                .graphicsLayer {
                    translationX = value.coerceIn(0f, 1f) * (trackWidth - size.width).coerceAtLeast(0f) + pull.out
                }
                .size(SliderKnobWidth, 24.dp)
                .shadow(4.dp, GlassShapes.Pill)
                .clip(GlassShapes.Pill)
                .background(Color.White)
        )
    }
}

@Composable
fun GlassRadio(selected: Boolean, modifier: Modifier = Modifier) {
    val ring by animateDpAsState(if (selected) 7.dp else 2.dp, label = "radio")
    Box(
        modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(if (selected) GlassColors.Accent else Color.White.copy(alpha = 0.4f)),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(24.dp - ring * 2).clip(CircleShape).background(if (selected) Color.White else GlassColors.Ground))
    }
}

// ---- rows, cards, fields --------------------------------------------------------------------

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    GlassText(text, GlassType.Sect, modifier.padding(start = 6.dp, top = 6.dp, end = 6.dp))
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    fill: Color = GlassColors.Fill,
    shape: Shape = GlassShapes.Card,
    /** Needed when something in it reaches its corners. In a list better without: each clip to a [shape] costs a mask on each frame. */
    clip: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column((if (clip) modifier.clip(shape) else modifier).background(fill, Shared(shape)), content = content)
}

/** The light and the focus ring of a joined row: as far inside the card as in the lists of the other windows, so the press never fills it. */
private val JoinedLight = InsetShape(6.dp, GlassShapes.Card.inner(6.dp))

/**
 * A settings row (`.row`): title with an optional badge, a sub line, the value, and trailing
 * pieces (reset button, chevron).
 */
@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    badge: String? = null,
    badgeTone: BadgeTone = BadgeTone.Neutral,
    sub: String? = null,
    value: String? = null,
    onClick: (() -> Unit)? = null,
    shape: Shape = GlassShapes.Row,
    /** One of the rows of a [GlassCard], which cuts its corners: the fills meet, and [shape] is not used. */
    joined: Boolean = false,
    /** Narrow windows: the value goes under the title, so both keep their room. */
    valueBelow: Boolean = false,
    /** Characters of the title to highlight. */
    mark: IntRange? = null,
    /** After the badge (info button). */
    afterBadge: @Composable RowScope.() -> Unit = {},
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val fill = Color.White.copy(alpha = 0.06f)
    // With much larger text the badge and the value would leave the title a few letters, or none
    val large = LocalDensity.current.fontScale > BarTextScale
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 74.dp)
            // Outside the press: a row that grows would lay its fill over the next one, a bright line between them
            .then(if (joined) Modifier.background(fill) else Modifier)
            .then(if (onClick != null) Modifier.pressable(onClick, shape = if (joined) JoinedLight else shape) else Modifier)
            // Not clipped: a list of rows would make a mask for each of them on each frame
            .then(if (joined) Modifier else Modifier.background(fill, Shared(shape)))
            .padding(start = 20.dp, top = 12.dp, end = 16.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // The title gives way, not the badge
                GlassText(title, GlassType.Row, Modifier.weight(1f, fill = false), maxLines = if (large) 4 else 2, mark = mark)
                if (badge != null && !large) ChangingBadge(badge, badgeTone)
                afterBadge()
            }
            if (badge != null && large) ChangingBadge(badge, badgeTone)
            if (value != null && (valueBelow || large)) {
                GlassText(value, GlassType.Label.copy(fontWeight = FontWeight.Bold), maxLines = 2)
            }
            if (sub != null) GlassText(sub, GlassType.Small)
        }
        if (value != null && !valueBelow && !large) {
            GlassText(
                value, GlassType.Row.copy(fontWeight = FontWeight.Bold), Modifier.widthIn(max = 320.dp), maxLines = 2,
            )
        }
        trailing()
    }
}

/** Text field look (`.field`); [focused] draws the 2dp accent ring. */
@Composable
fun GlassFieldBox(
    modifier: Modifier = Modifier,
    focused: Boolean = false,
    /** What is in it cannot be used. */
    wrong: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val line = remember { EdgeLine(GlassShapes.Field) }
    val paint = remember { Paint() }
    val isFocused by rememberUpdatedState(focused)
    val isWrong by rememberUpdatedState(wrong)
    Row(
        modifier
            .heightIn(min = 52.dp)
            .background(Color.White.copy(alpha = 0.08f), GlassShapes.Field)
            .drawBehind {
                paint.color = if (isWrong) GlassColors.DangerText else if (isFocused) GlassColors.Accent else Color.White.copy(alpha = 0.14f)
                val wide = if (isFocused || isWrong) 2.dp.toPx() else 1.dp.toPx()
                with(line) { draw(0f, wide, paint) }
            }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

// ---- menus and dialogs ----------------------------------------------------------------------

/** A popover menu (`.menu`): strong glass, 38dp squircle, 8dp padding. Scrolls when it is higher than the room it gets. */
@Composable
fun GlassMenu(modifier: Modifier = Modifier, tinted: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val state = rememberScrollState()
    val scroll = Modifier.verticalScroll(state)
    val hand = LocalMenuHand.current
    if (hand != null) SideEffect { hand.scrolls = { state.maxValue > 0 } }
    val sized = modifier.widthIn(min = 260.dp)
    val window = LocalWindowGrowth.current
    if (tinted || LocalOverButton.current) {
        val glass = if (tinted) Modifier.tint(GlassShapes.Menu) else Modifier
        Column(sized.then(glass).then(scroll).padding(GlassShapes.MenuInset), content = content)
    } else if (window != null) {
        // Between two windows: in their glass
        WindowCard(window, sized, GlassShapes.Menu) { Column(scroll.padding(GlassShapes.MenuInset), content = content) }
    } else {
        GlassPanel(sized, GlassShapes.Menu, GlassKind.Menu, surfaceModifier = scroll.padding(GlassShapes.MenuInset), content = content)
    }
}

@Composable
fun GlassMenuTitle(text: String, @DrawableRes icon: Int? = null) {
    Row(
        Modifier.padding(start = 18.dp, top = 10.dp, end = 18.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) GlassIcon(icon, 16.dp, Color.White.copy(alpha = 0.7f))
        GlassText(text, GlassType.Small.copy(fontWeight = FontWeight.Medium), color = Color.White.copy(alpha = 0.7f))
    }
}

@Composable
fun GlassMenuItem(
    text: String,
    onClick: () -> Unit,
    @DrawableRes icon: Int? = null,
    end: String? = null,
    danger: Boolean = false,
    selected: Boolean = false,
) {
    val color = if (danger) GlassColors.DangerText else GlassColors.T1
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .pressable(onClick, shape = GlassShapes.MenuItem)
            .clip(GlassShapes.MenuItem)
            .background(if (selected) Color.White.copy(alpha = 0.10f) else Color.Transparent)
            .padding(horizontal = 18.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) GlassIcon(icon, 18.dp, color)
        // With much larger text there is no room for both beside each other
        val below = LocalDensity.current.fontScale > BarTextScale
        Column(Modifier.weight(1f)) {
            GlassText(text, GlassType.Row.copy(fontWeight = FontWeight.Normal), color = color, maxLines = 2)
            if (end != null && below) GlassText(end, GlassType.Small)
        }
        if (end != null && !below) GlassText(end, GlassType.Small)
    }
}

@Composable
fun GlassMenuSeparator() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).height(1.dp).background(GlassColors.Line))
}

/**
 * A dialog card (`.dialog`): strong glass (or tint over the stream), 44dp squircle, 26dp padding.
 * Place it inside a [GlassPopup].
 */
@Composable
fun GlassDialogCard(
    modifier: Modifier = Modifier,
    tinted: Boolean = false,
    padding: PaddingValues = PaddingValues(GlassShapes.DialogInset),
    content: @Composable ColumnScope.() -> Unit,
) {
    if (tinted) {
        Column(
            modifier.tint(GlassShapes.Dialog).padding(padding),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
        return
    }
    // Catalog DialogContent: the glass is the dialog kind, and secondary text is added onto it.
    val growth = checkNotNull(LocalWindowGrowth.current) { "A dialog needs a GlassPopup around it" }
    WindowCard(growth, modifier, GlassShapes.Dialog) {
        CompositionLocalProvider(LocalGlassPlusText provides true) {
            Column(Modifier.padding(padding), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
        }
    }
}

/** The last row of a dialog. [alone] false: it is in something larger that has [atWindowEnd] itself. */
@Composable
fun DialogActions(alone: Boolean = true, content: @Composable RowScope.() -> Unit) {
    Row((if (alone) Modifier.atWindowEnd() else Modifier).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End), content = content)
}

@Composable
fun ColumnScope.Grow() = Spacer(Modifier.weight(1f))
