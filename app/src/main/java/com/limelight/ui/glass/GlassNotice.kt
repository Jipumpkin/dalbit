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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Turns while it is shown: take it out of the composition when the wait is over, or the screen never rests. */
@Composable
fun GlassSpinner(size: Dp = 16.dp, width: Dp = 2.dp) {
    val turn by rememberInfiniteTransition(label = "spin").animateFloat(
        0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "turn",
    )
    Canvas(Modifier.size(size)) {
        val w = width.toPx()
        // Inside the box, unlike a stroke on its edge
        val arc = this.size.minDimension - w
        val corner = androidx.compose.ui.geometry.Offset(w / 2, w / 2)
        val box = androidx.compose.ui.geometry.Size(arc, arc)
        drawArc(Color.White.copy(alpha = 0.25f), 0f, 360f, false, corner, box, style = Stroke(w))
        drawArc(Color.White, turn, 90f, false, corner, box, style = Stroke(w))
    }
}

/**
 * Holds a dialog over a screen: the scrim, the keyboard's focus inside it, and Esc. [onDismiss] is what Esc
 * and a tap beside the dialog do. The focus starts on [first], or on the first item; [step] is anything
 * that changes when the dialog shows something else, for the focus to start over.
 */
@Composable
fun GlassDialogLayer(
    onDismiss: () -> Unit, first: FocusRequester? = null, step: Any? = null, content: @Composable () -> Unit,
) = GlassScrim(onDismiss) { DialogFocus(onDismiss, first, step, content = content) }

/**
 * The keyboard's side of a window: the focus stays in it, Esc calls [onDismiss]. While not [active] it leaves the focus
 * alone. When it is active again the focus goes to where it was, by [returns]. The focus starts on [first], or on the first item;
 * a text field that wants it by touch too has to ask for it itself.
 */
@Composable
internal fun DialogFocus(
    onDismiss: () -> Unit, first: FocusRequester? = null, step: Any? = null, active: Boolean = true, returns: FocusReturn? = null,
    content: @Composable () -> Unit,
) {
    val input = LocalInputModeManager.current
    val inside = remember { FocusRequester() }
    // By touch the frame takes the focus, and when nothing in the dialog can: Esc works and no key reaches the screen behind
    val frame = remember { FocusRequester() }
    var bare by remember { mutableStateOf(true) }
    var within by remember { mutableStateOf(false) }
    LaunchedEffect(step, input.inputMode, active) {
        // The first key on a keyboard ends the touch mode: whoever types stays in the field
        if (!active || within) return@LaunchedEffect
        val keys = input.inputMode == InputMode.Keyboard
        if (!keys || !(returns?.back() == true || first?.requestFocus(FocusDirection.Enter) == true || inside.requestFocus(FocusDirection.Enter))) {
            bare = true
            frame.requestFocus()
        }
    }
    val escape = { key: KeyEvent ->
        (key.key == Key.Escape).also { if (it && key.type == KeyEventType.KeyUp) onDismiss() }
    }
    Box(
        Modifier
            .windowInsetsPadding(WindowInsets.safeDrawing)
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
            .semantics { paneTitle = title }
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).clip(GlassShapes.Field).background(tone.fill), contentAlignment = Alignment.Center) {
                GlassIcon(icon, 20.dp, if (tone == BadgeTone.Neutral) GlassColors.T1 else tone.text)
            }
            GlassText(title, GlassType.H2, Modifier.weight(1f))
            end()
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { GlassText(text, GlassType.Body) }
        if (buttons != null) FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(10.dp),
        ) { buttons() }
    }
}
