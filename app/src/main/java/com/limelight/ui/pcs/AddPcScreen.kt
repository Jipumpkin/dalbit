package com.limelight.ui.pcs

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.input.pointer.pointerInput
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
import com.limelight.ui.glass.GlassPill
import com.limelight.ui.glass.GlassScreen
import com.limelight.ui.glass.GlassScrim
import com.limelight.ui.glass.GlassShapes
import com.limelight.ui.glass.GlassText
import com.limelight.ui.glass.GlassType
import com.limelight.ui.glass.NightWallpaper
import com.limelight.ui.glass.hideSystemStatusBar
import com.limelight.ui.glass.scrollEdgeFade

/*
 * Add a PC by address (prototype "PC 수동 추가"): a dialog card with the address field over the
 * night wallpaper. The adding itself (parsing, the add thread, the result dialogs) stays in
 * AddComputerManually.
 */

@Stable
class AddPcModel(host: String = "") {
    var host by mutableStateOf(host)
    /** An add is running: the button shows it and the field is locked. */
    var busy by mutableStateOf(false)
}

interface AddPcActions {
    fun submit()
    fun cancel()
}

fun showAddPcScreen(activity: ComponentActivity, model: AddPcModel, actions: AddPcActions) {
    activity.enableEdgeToEdge()
    hideSystemStatusBar(activity)
    activity.setContent { AddPcScreen(model, actions) }
}

@Composable
fun AddPcScreen(model: AddPcModel, actions: AddPcActions) {
    BackHandler { actions.cancel() }
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focus.requestFocus() }

    GlassScreen(wallpaper = { NightWallpaper() }) {
        GlassScrim(onDismiss = actions::cancel) {
            Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp), contentAlignment = Alignment.Center) {
                GlassDialogCard(
                    Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        // A tap on the card is not a tap on the scrim
                        .pointerInput(Unit) { detectTapGestures { } },
                ) {
                    // Above the keyboard there may be little room, with large text above all: the buttons stay whole
                    val scroll = rememberScrollState()
                    Column(
                        Modifier.weight(1f, fill = false).scrollEdgeFade(scroll, 24.dp).verticalScroll(scroll),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(
                                Modifier.size(44.dp).clip(GlassShapes.Field).background(GlassColors.Fill2),
                                contentAlignment = Alignment.Center,
                            ) { GlassIcon(R.drawable.gl_ic_plus, 22.dp) }
                            GlassText(stringResource(R.string.pcs_add), GlassType.H2)
                        }
                        GlassText(stringResource(R.string.addpc_body), GlassType.Body)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassText(stringResource(R.string.addpc_label), GlassType.Small, color = GlassColors.T2)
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
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlassIcon(R.drawable.gl_ic_info, 16.dp, GlassColors.T3)
                            GlassText(stringResource(R.string.addpc_port_hint), GlassType.Small)
                        }
                    }
                    DialogActions {
                        GlassPill(stringResource(R.string.cancel), actions::cancel, tone = ButtonTone.Ghost)
                        GlassPill(
                            stringResource(if (model.busy) R.string.addpc_adding else R.string.addpc_add),
                            actions::submit, tone = ButtonTone.Accent, enabled = !model.busy,
                        )
                    }
                }
            }
        }
    }
}
