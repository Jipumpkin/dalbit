// 참고: 창의 초점과 Esc는 ui/settings/SettingDialogs.kt, 회전 표시는 ui/pcs/PcScreen.kt, 모양은 시안 ui-prototype/build/src/NetTest.html.
package com.limelight.ui.glass

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Turns while it is shown: take it out of the composition when the wait is over, or the screen never rests. */
@Composable
fun GlassSpinner(size: Dp = 16.dp, width: Dp = 2.dp) {
    val frontFn = LocalScreenFront.current
    val visible by remember(frontFn) { derivedStateOf(frontFn) }
    val place = LocalScreenPlace.current
    // Under another screen or waiting unseen, nobody sees it: stop spinning so idle stays at 0 frames
    val hidden = !visible && place != null && (place.above && place.over.waits || !place.above && place.over.stands)
    val turn = if (hidden) remember { mutableFloatStateOf(0f) }
    else rememberInfiniteTransition(label = "spin").animateFloat(
        0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "turn",
    )
    // Only the layer turns: what it is in is not drawn again
    Canvas(Modifier.size(size).graphicsLayer { rotationZ = turn.value }) {
        val w = width.toPx()
        // Inside the box, unlike a stroke on its edge
        val arc = this.size.minDimension - w
        val corner = androidx.compose.ui.geometry.Offset(w / 2, w / 2)
        val box = androidx.compose.ui.geometry.Size(arc, arc)
        drawArc(Color.White.copy(alpha = 0.25f), 0f, 360f, false, corner, box, style = Stroke(w))
        drawArc(Color.White, 0f, 90f, false, corner, box, style = Stroke(w))
    }
}

/** Something goes on, and there is nothing to see of it yet. */
@Composable
internal fun BusyPill(text: String, modifier: Modifier = Modifier) = Row(
    modifier.heightIn(min = 44.dp).glass(GlassShapes.Pill).padding(start = 16.dp, top = 4.dp, end = 20.dp, bottom = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    GlassSpinner()
    GlassText(text, GlassType.Label.copy(fontSize = 14.sp), maxLines = 2)
}

/**
 * The keyboard's side of a window: the focus stays in it, Esc calls [onDismiss]. While not [active] it leaves the focus
 * alone. When it is active again the focus goes to where it was, by [returns]. The focus starts on [first], or on the first item,
 * and does so again with another [page] in it;
 * a text field that wants it by touch too has to ask for it itself.
 */
@Composable
internal fun DialogFocus(
    onDismiss: () -> Unit, first: FocusRequester? = null, active: Boolean = true, returns: FocusReturn? = null, page: Any? = null,
    waits: Boolean = false,
    content: @Composable () -> Unit,
) {
    val input = LocalInputModeManager.current
    val inside = remember { FocusRequester() }
    // By touch the frame takes the focus, and when nothing in the dialog can: Esc works and no key reaches the screen behind
    val frame = remember { FocusRequester() }
    var bare by remember { mutableStateOf(true) }
    var within by remember { mutableStateOf(false) }
    val at = remember { arrayOf<Any?>(null) }
    LaunchedEffect(input.inputMode, active, page) {
        // The first key on a keyboard ends the touch mode: whoever types stays in the field
        if (!active || within && at[0] == page) return@LaunchedEffect
        at[0] = page
        val keys = input.inputMode == InputMode.Keyboard
        if (!keys || !(returns?.back() == true || first?.requestFocus(FocusDirection.Enter) == true || inside.requestFocus(FocusDirection.Enter))) {
            bare = true
            frame.requestFocus()
        }
    }
    val escape = { key: KeyEvent ->
        (key.key == Key.Escape).also { if (it && key.type == KeyEventType.KeyUp) onDismiss() }
    }
    val baseInsets = withoutKeyboard()
    val ime = WindowInsets.ime
    val measuredHeight = remember { intArrayOf(0) }
    Box(
        Modifier
            .windowInsetsPadding(baseInsets)
            // Keep the layout modifier unconditionally attached so flipping waits=false never tears down/re-measures the popup subtree.
            // Shift above the keyboard without shrinking constraints (avoiding BoxWithConstraints subcomposition on every IME frame)
            // unless the dialog genuinely needs compact layout (< 360dp) or exceeds the remaining height above the keyboard.
            .layout { measurable, constraints ->
                if (waits) {
                    val p = measurable.measure(constraints).also { measuredHeight[0] = it.height }
                    return@layout layout(p.width, p.height) { p.place(0, 0) }
                }
                val extra = (ime.getBottom(this) - baseInsets.getBottom(this)).coerceAtLeast(0)
                val room = (constraints.maxHeight - extra).coerceAtLeast(0)
                val needsFit = extra > 0 && (room < 360.dp.roundToPx() || (measuredHeight[0] > 0 && measuredHeight[0] > room))
                val placeable = if (needsFit) {
                    measurable.measure(constraints.copy(minHeight = constraints.minHeight.coerceAtMost(room), maxHeight = room))
                } else {
                    measurable.measure(constraints).also { measuredHeight[0] = it.height }
                }
                layout(placeable.width, placeable.height) {
                    val shift = if (extra > 0) -extra / 2 else 0
                    placeable.place(0, shift)
                }
            }
            // Twice: while a text field has the focus, the on-screen keyboard would swallow Esc
            .onInterceptKeyBeforeSoftKeyboard(escape)
            .onPreviewKeyEvent(escape)
            .focusRequester(frame)
            .onFocusChanged {
                within = it.hasFocus && !it.isFocused
                if (within) bare = false
            }
            .focusProperties { canFocus = bare }
            .focusable()
            .focusRequester(inside)
            .focusGroup(),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** A message in a dialog: an icon, the title, [end] at the title's right, the text and the buttons, on two lines when they have to. */
@Composable
fun GlassNoticeCard(
    @DrawableRes icon: Int, title: String, text: String, width: Dp = 620.dp, tone: BadgeTone = BadgeTone.Neutral,
    end: @Composable () -> Unit = {}, buttons: (@Composable () -> Unit)? = null,
) {
    GlassDialogCard(
        Modifier.padding(16.dp).widthIn(max = width).fillMaxWidth()
            .semantics { paneTitle = title },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).clip(GlassShapes.Field).background(tone.fill), contentAlignment = Alignment.Center) {
                GlassIcon(icon, 20.dp, if (tone == BadgeTone.Neutral) GlassColors.T1 else tone.text)
            }
            GlassText(title, GlassType.H2, Modifier.weight(1f))
            end()
        }
        val scroll = rememberScrollState()
        Column(Modifier.weight(1f, fill = false).scrollEdgeFade(scroll, 24.dp).verticalScroll(scroll)) { GlassText(text, GlassType.Body) }
        if (buttons != null) FlowRow(
            Modifier.atWindowEnd().fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(10.dp),
        ) { buttons() }
    }
}
