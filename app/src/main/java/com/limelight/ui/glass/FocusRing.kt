// From moonlight-vplus (app/src/main/java/com/limelight/ui/GamepadFocusOutline.kt), GPL-3.0. Changes: drawn
// on top of the content and inside its edge, so a clip or a fill does not hide it; white; FocusReturn and keyActivated added.
package com.limelight.ui.glass

import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.dp

private val RingWidth = 2.5.dp

/** Where the focus was last among the items under [LocalFocusReturn], to go back there when a dialog over them closes. */
class FocusReturn {
    internal var last: FocusRequester? = null

    /** False when that item is gone or there was none. */
    fun back(): Boolean = last?.requestFocus(FocusDirection.Enter) == true
}

val LocalFocusReturn = staticCompositionLocalOf<FocusReturn?> { null }

/**
 * Shows where the keyboard or gamepad is. Put it right before the clickable (or focusable) it is for.
 * Nothing is drawn while the screen is used by touch.
 */
@Composable
fun Modifier.focusRing(shape: Shape): Modifier {
    // Read in the draw phase only: moving the focus redraws two items and recomposes none
    var focused by remember { mutableStateOf(false) }
    val input = LocalInputModeManager.current
    val focusReturn = LocalFocusReturn.current
    val self = remember { FocusRequester() }
    DisposableEffect(focusReturn) {
        onDispose { if (focusReturn?.last === self) focusReturn.last = null }
    }
    return this
        .focusRequester(self)
        .onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) focusReturn?.last = self
        }
        .drawWithContent {
            drawContent()
            if (focused && input.inputMode == InputMode.Keyboard) drawRing(shape)
        }
}

/** The same on something drawn smaller than the clickable around it, which [source] belongs to. */
@Composable
fun Modifier.focusRing(shape: Shape, source: InteractionSource): Modifier {
    val focused = source.collectIsFocusedAsState()
    val input = LocalInputModeManager.current
    return drawWithContent {
        drawContent()
        if (focused.value && input.inputMode == InputMode.Keyboard) drawRing(shape)
    }
}

/** The same on something that is drawn over the clickable. [focused] is read while drawing. */
@Composable
internal fun Modifier.focusRing(shape: Shape, focused: () -> Boolean): Modifier {
    val input = LocalInputModeManager.current
    return drawWithContent {
        drawContent()
        if (input.inputMode == InputMode.Keyboard && focused()) drawRing(shape)
    }
}

private fun DrawScope.drawRing(shape: Shape) {
    val width = RingWidth.toPx()
    val inside = Size(size.width - width, size.height - width)
    if (inside.minDimension <= 0f) return
    translate(width / 2f, width / 2f) {
        drawOutline(shape.createOutline(inside, layoutDirection, this), Color.White, style = Stroke(width))
    }
}

/** For a control that only knows touch: it takes the focus, and enter, space or the gamepad's A runs [action]. */
@Composable
fun Modifier.keyActivated(shape: Shape, action: () -> Unit): Modifier = this
    .focusRing(shape)
    .onKeyEvent {
        val hit = it.key == Key.Enter || it.key == Key.NumPadEnter || it.key == Key.Spacebar || it.key == Key.DirectionCenter
        if (hit && it.type == KeyEventType.KeyUp) action()
        hit
    }
    .focusable()
