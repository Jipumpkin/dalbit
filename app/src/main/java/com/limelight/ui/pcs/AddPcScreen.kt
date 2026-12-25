package com.limelight.ui.pcs

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.ui.glass.ButtonTone
import com.limelight.ui.glass.DialogActions
import com.limelight.ui.glass.GlassColors
import com.limelight.ui.glass.GlassDialogCard
import com.limelight.ui.glass.GlassFieldBox
import com.limelight.ui.glass.GlassIcon
import com.limelight.ui.glass.GlassIconButton
import com.limelight.ui.glass.GlassPill
import com.limelight.ui.glass.GlassPopup
import com.limelight.ui.glass.GlassScreen
import com.limelight.ui.glass.GlassShapes
import com.limelight.ui.glass.GlassText
import com.limelight.ui.glass.GlassType
import com.limelight.ui.glass.NightWallpaper
import com.limelight.ui.glass.hideSystemStatusBar
import com.limelight.ui.glass.scrollEdgeFade
import com.limelight.utils.PcAdder

/*
 * Add a PC by address (prototype "PC 수동 추가"): a window with the address field, over the PC list and for
 * an art:// link. The adding itself is in PcAdder.
 */

@Stable
class AddPcModel {
    var host by mutableStateOf("")
    /** An add is running: the button shows it and the field is locked. */
    var busy by mutableStateOf(false)
    var open by mutableStateOf(true)
}

interface AddPcActions {
    fun submit()
    fun cancel()
}

/** For an art:// link: only the window, over the wallpaper. The activity goes when it has gone. */
fun showAddPcScreen(activity: ComponentActivity, adder: PcAdder) {
    activity.enableEdgeToEdge()
    hideSystemStatusBar(activity)
    activity.setContent {
        GlassScreen(wallpaper = { NightWallpaper() }) {
            AddPcPopup(adder.takeIf { it.model.open }, onGone = {
                activity.finish()
                @Suppress("DEPRECATION") activity.overridePendingTransition(0, 0)
            })
        }
    }
}

@Composable
internal fun AddPcPopup(adder: PcAdder?, onGone: () -> Unit = {}) {
    val focus = remember { FocusRequester() }
    GlassPopup(adder, { adder?.cancel() }, first = { focus }, onGone = onGone) { AddPcCard(it.model, it, focus) }
}

/**
 * With the on-screen keyboard up there may be little room. As in the settings' windows (EditorFrame) the
 * buttons then move next to the title and what explains goes; with less yet they stand beside the field, which is all there is.
 * The field stays in its place in the composition: anywhere else it would lose the focus, and the keyboard with it.
 * The width stays as well: it would be cut off at the sides until the glass has grown.
 */
@Composable
private fun AddPcCard(model: AddPcModel, actions: AddPcActions, focus: FocusRequester) = BoxWithConstraints(contentAlignment = Alignment.Center) {
    val short = maxHeight < 360.dp
    val tiny = maxHeight < 190.dp
    // By touch too: the on-screen keyboard comes up with the window
    LaunchedEffect(Unit) { focus.requestFocus() }
    val buttons: @Composable RowScope.() -> Unit = {
        GlassPill(stringResource(R.string.cancel), actions::cancel, tone = ButtonTone.Ghost)
        GlassPill(
            stringResource(if (model.busy) R.string.addpc_adding else R.string.addpc_add),
            actions::submit, tone = ButtonTone.Accent, enabled = !model.busy, busy = model.busy,
        )
    }
    GlassDialogCard(Modifier.padding(if (short) 8.dp else 16.dp).widthIn(max = 520.dp).fillMaxWidth()) {
        // Large text may need more than there is: the buttons stay whole
        val scroll = rememberScrollState()
        Column(
            Modifier.weight(1f, fill = false).scrollEdgeFade(scroll, 24.dp).verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!tiny) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.size(44.dp).clip(GlassShapes.Field).background(GlassColors.Fill2),
                    contentAlignment = Alignment.Center,
                ) { GlassIcon(R.drawable.gl_ic_plus, 22.dp) }
                GlassText(stringResource(R.string.pcs_add), GlassType.H2, Modifier.padding(start = 2.dp).weight(1f))
                if (short) buttons()
            }
            if (!short) GlassText(stringResource(R.string.addpc_body), GlassType.Body)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!short) GlassText(stringResource(R.string.addpc_label), GlassType.Small, color = GlassColors.T2)
                    AddressField(model, actions, focus)
                }
                if (tiny) buttons()
            }
            if (!short) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassIcon(R.drawable.gl_ic_info, 16.dp, GlassColors.T3)
                GlassText(stringResource(R.string.addpc_port_hint), GlassType.Small)
            }
        }
        if (!short) DialogActions(content = buttons)
    }
}

@Composable
private fun AddressField(model: AddPcModel, actions: AddPcActions, focus: FocusRequester) {
    var focused by remember { mutableStateOf(false) }
    GlassFieldBox(Modifier.fillMaxWidth(), focused = focused) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (model.host.isEmpty()) {
                GlassText(stringResource(R.string.addpc_hint), GlassType.Row, color = GlassColors.T3, maxLines = 1)
            }
            BasicTextField(
                value = model.host,
                onValueChange = { model.host = it },
                enabled = !model.busy,
                singleLine = true,
                textStyle = GlassType.Row,
                cursorBrush = SolidColor(GlassColors.Accent),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { actions.submit() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { focused = it.isFocused },
            )
        }
        if (model.host.isNotEmpty() && !model.busy) GlassIconButton(
            R.drawable.gl_ic_x, stringResource(R.string.settings_search_clear), { model.host = ""; focus.requestFocus() },
            // As far from the end of the field as from its upper and lower edge
            Modifier.offset(x = 12.dp), size = 44.dp, tone = ButtonTone.Fill2, iconSize = 16.dp,
        )
    }
}
