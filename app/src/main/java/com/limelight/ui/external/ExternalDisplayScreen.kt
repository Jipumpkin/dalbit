// 참고: 시안 ui-prototype/build/src/ExtDisplay.html (바탕, 점 무늬, 알약, 캡슐 바, 안내).
// 단추가 하는 일은 utils/ExternalDisplayControlActivity.java에 있던 그대로.
package com.limelight.ui.external

import android.content.Context
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.limelight.R
import com.limelight.ui.glass.*
import com.limelight.ui.glass.LimitTextScale

/*
 * What this device shows while it is the touchpad of a stream on an external display. The touches, keys and the
 * focus belong to the view around this one (ui/ExternalControllerView): nothing here but the buttons takes a
 * touch, and nothing takes the focus, or the keyboard would stop reaching the stream.
 */

@Stable
class ExternalDisplayModel {
    /** The PC and the app, as far as they are known. */
    var source by mutableStateOf("")
    /** Fingers move the picture instead of the cursor. */
    var zoom by mutableStateOf(false)
    /** The mouse mode is "off". */
    var touchOff by mutableStateOf(false)
}

interface ExternalDisplayActions {
    fun toggleZoom()
    fun toggleKeyboard()
    fun toggleFullKeyboard()
    fun showMenu()
    fun close()
}

fun externalDisplayView(context: Context, model: ExternalDisplayModel, actions: ExternalDisplayActions): ComposeView =
    ComposeView(context).apply {
        isFocusable = false
        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        setContent { ExternalDisplayScreen(model, actions) }
    }

private val Ground = Color(0xFF0D0D0E)
private val ControlWidth = 48.dp

@Composable
private fun ExternalDisplayScreen(model: ExternalDisplayModel, actions: ExternalDisplayActions) {
    // Held in the hands for the whole stream: a rim light following the tilt would redraw it all the time
    GlassScreen(Modifier.focusProperties { canFocus = false }, tilt = false, keys = false, wallpaper = { Wallpaper() }) {
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))) {
            Hint(model)
            if (maxWidth < 720.dp) Column(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StreamPill(model.source, Modifier.align(Alignment.Start))
                Controls(model, actions)
            } else Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 20.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.weight(1f)) { StreamPill(model.source) }
                Controls(model, actions)
            }
        }
    }
}

/** The night wallpaper, darker, under a grid of dots. */
@Composable
private fun BoxScope.Wallpaper() {
    Box(Modifier.matchParentSize().background(Ground))
    NightWallpaper(Modifier.alpha(0.45f), animate = false)
    Spacer(
        Modifier.matchParentSize().drawWithCache {
            val step = 28.dp.toPx()
            val area = size
            val dots = buildList {
                var y = step / 2f
                while (y < area.height) {
                    var x = step / 2f
                    while (x < area.width) {
                        add(Offset(x, y))
                        x += step
                    }
                    y += step
                }
            }
            onDrawBehind { drawPoints(dots, PointMode.Points, Color.White.copy(alpha = 0.10f), 2.dp.toPx(), StrokeCap.Round) }
        }
    )
}

@Composable
private fun StreamPill(source: String, modifier: Modifier = Modifier) = LimitTextScale {
    Row(
        modifier.glass(GlassShapes.Pill).height(52.dp).padding(start = 16.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlassIcon(R.drawable.gl_ic_display2)
        GlassText(stringResource(R.string.external_display_streaming), GlassType.Label.copy(fontWeight = FontWeight.Bold), maxLines = 1)
        if (source.isNotEmpty()) GlassText(source, GlassType.Small, Modifier.weight(1f, fill = false), maxLines = 1)
    }
}

@Composable
private fun Controls(model: ExternalDisplayModel, actions: ExternalDisplayActions) = LimitTextScale {
    Row(
        // The outer buttons' circles sit CapsuleInset inside the bar, their touch areas closer to its ends
        Modifier.glass(GlassShapes.Pill).height(52.dp).padding(horizontal = GlassShapes.CapsuleInset - (ControlWidth - 44.dp) / 2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Control(
            R.drawable.gl_ic_zoom,
            stringResource(if (model.zoom) R.string.game_menu_disable_zoom_mode else R.string.game_menu_enable_zoom_mode),
            actions::toggleZoom, on = model.zoom,
        )
        // The two keyboards look as in the quick menu, which has both of them too
        Control(R.drawable.ic_android_keyboard, stringResource(R.string.game_menu_toggle_keyboard), actions::toggleKeyboard)
        Control(R.drawable.ic_fullscreen_keyboard, stringResource(R.string.game_menu_toggle_virtual_keyboard_model), actions::toggleFullKeyboard)
        Row(
            Modifier
                .weight(1f, fill = false)
                .height(44.dp)
                .pressable(actions::showMenu)
                .clip(GlassShapes.Pill)
                .background(Color.White.copy(alpha = 0.20f))
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlassIcon(R.drawable.gl_ic_grid, 18.dp)
            GlassText(stringResource(R.string.quick_menu_title), GlassType.Label.copy(fontWeight = FontWeight.Bold), maxLines = 1)
        }
        Control(R.drawable.gl_ic_x, stringResource(R.string.game_menu_close), actions::close)
    }
}

/** A round button of the bar, 44 dp in a touch area of [ControlWidth] by the bar's height; [on] turns it white with a dark icon. */
@Composable
private fun Control(@DrawableRes icon: Int, label: String, onClick: () -> Unit, on: Boolean = false) {
    Box(Modifier.size(ControlWidth, 52.dp).pressable(onClick, label = label), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(44.dp).clip(GlassShapes.Pill).background(if (on) Color.White.copy(alpha = 0.92f) else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) { GlassIcon(icon, tint = if (on) Ground else GlassColors.T1) }
    }
}

/** What the fingers do right now. */
@Composable
private fun BoxScope.Hint(model: ExternalDisplayModel) {
    val (icon, title, text) = when {
        model.zoom -> Triple(R.drawable.gl_ic_zoom, R.string.external_display_zoom, R.string.external_display_zoom_hint)
        model.touchOff -> Triple(R.drawable.gl_ic_hand, R.string.external_display_touch_off, R.string.external_display_touch_off_hint)
        else -> Triple(R.drawable.gl_ic_hand, R.string.external_display_touchpad, R.string.external_display_touchpad_hint)
    }
    Column(
        Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassIcon(icon, 46.dp, GlassColors.T3)
        GlassText(stringResource(title), GlassType.Body.copy(fontSize = 18.sp, lineHeight = 26.sp, textAlign = TextAlign.Center))
        GlassText(stringResource(text), GlassType.Small.copy(textAlign = TextAlign.Center))
    }
}
