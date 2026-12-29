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
import android.text.TextUtils
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.sp
import com.limelight.ui.glass.GlassAsk
import com.limelight.ui.glass.question
import com.limelight.R
import com.limelight.ui.glass.ButtonTone
import com.limelight.ui.glass.DialogActions
import com.limelight.ui.glass.GlassColors
import com.limelight.ui.glass.GlassDialogCard
import com.limelight.ui.glass.GlassFieldBox
import com.limelight.ui.glass.GlassIcon
import com.limelight.ui.glass.GlassIconButton
import com.limelight.ui.glass.GlassPill
import com.limelight.ui.glass.FocusWithPopup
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
    /** What is wrong with what was typed, until that changes. */
    var wrong by mutableStateOf<Int?>(null)
    /** The PC a link wants to be paired with, while the user is asked whether they know it. */
    var asks by mutableStateOf<String?>(null)
}

interface AddPcActions {
    fun submit()
    fun cancel()
    /** Yes to [AddPcModel.asks]. */
    fun accept()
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

/** The window, or what is asked in it first. */
private data class AddPage(val adder: PcAdder, val asks: String?)

@Composable
internal fun AddPcPopup(adder: PcAdder?, onGone: () -> Unit = {}, soon: PcAdder? = null) {
    val focus = remember { FocusRequester() }
    val cancel = remember { FocusRequester() }
    GlassPopup(
        adder?.let { AddPage(it, it.model.asks) }, { adder?.cancel() }, first = { if (it.asks != null) cancel else focus }, onGone = onGone,
        soon = soon?.let { AddPage(it, it.model.asks) },
    ) { (adder, asks) ->
        if (asks == null) AddPcCard(adder.model, adder, focus) else GlassAsk(
            question(stringResource(R.string.pair_pc_confirm_message, TextUtils.htmlEncode(asks)), stringResource(R.string.pair_pc_confirm_title)),
            stringResource(R.string.pcs_btn_pair), adder::accept, { adder.model.asks = null }, cancel, ButtonTone.Accent,
        )
    }
}

@Composable
private fun AddPcCard(model: AddPcModel, actions: AddPcActions, focus: FocusRequester) {
    FocusWithPopup(focus)
    EntryCard(R.drawable.gl_ic_plus, stringResource(R.string.pcs_add), stringResource(R.string.addpc_body), stringResource(R.string.addpc_port_hint), {
        GlassPill(stringResource(R.string.cancel), actions::cancel, tone = ButtonTone.Ghost)
        GlassPill(
            stringResource(if (model.busy) R.string.addpc_adding else R.string.addpc_add),
            actions::submit, tone = ButtonTone.Accent, enabled = !model.busy, busy = model.busy,
        )
    }) { label, _ ->
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            label(stringResource(R.string.addpc_label))
            EntryField(
                model.host, { model.host = it; model.wrong = null }, stringResource(R.string.addpc_hint), focus,
                label = stringResource(R.string.addpc_label), enabled = !model.busy, wrong = model.wrong != null, clears = true,
                keyboard = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done,
                ),
                actions = KeyboardActions(onDone = { actions.submit() }),
            )
        }
        EntryError(model.wrong?.let { stringResource(it) })
    }
}

/**
 * A window to type in. With the on-screen keyboard up there may be little room. As in the settings' windows (EditorFrame) the
 * [buttons] then move next to the title and what explains goes; with less yet they stand beside the [fields], which are all there is.
 * Those get what says what they are for, which goes too (then `named` is false, and an empty field has to say it), and stay in their place in the composition: anywhere else they would lose
 * the focus, and the keyboard with it. The width stays as well: it would be cut off at the sides until the glass has grown.
 */
@Composable
internal fun EntryCard(
    @DrawableRes icon: Int, title: String, body: String, hint: String? = null, buttons: @Composable RowScope.() -> Unit,
    fields: @Composable ColumnScope.(label: @Composable (String) -> Unit, named: Boolean) -> Unit,
) = BoxWithConstraints(contentAlignment = Alignment.Center) {
    val short = maxHeight < 360.dp
    val tiny = maxHeight < 190.dp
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
                ) { GlassIcon(icon, 22.dp) }
                GlassText(title, GlassType.H2, Modifier.padding(start = 2.dp).weight(1f))
                if (short) buttons()
            }
            if (!short) GlassText(body, GlassType.Body)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    fields({ if (!short) GlassText(it, GlassType.Small, color = GlassColors.T2) }, !short)
                }
                if (tiny) buttons()
            }
            if (!short && hint != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassIcon(R.drawable.gl_ic_info, 16.dp, GlassColors.T3)
                GlassText(hint, GlassType.Small)
            }
        }
        if (!short) DialogActions(content = buttons)
    }
}

/** What is wrong with what was typed, under its field. The screen reader says it when it comes. */
@Composable
internal fun EntryError(text: String?) {
    if (text != null) GlassText(text, GlassType.Small.copy(fontSize = 14.sp), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = GlassColors.DangerText)
}

/** One line to type in an [EntryCard]. [label]: what the screen reader calls it. With [clears] a button empties it. */
@Composable
internal fun EntryField(
    value: String, onChange: (String) -> Unit, hint: String, focus: FocusRequester, label: String, enabled: Boolean = true, wrong: Boolean = false,
    clears: Boolean = false, keyboard: KeyboardOptions, actions: KeyboardActions, transformation: VisualTransformation = VisualTransformation.None,
) {
    var focused by remember { mutableStateOf(false) }
    GlassFieldBox(Modifier.fillMaxWidth(), focused = focused, wrong = wrong) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) GlassText(hint, GlassType.Row, color = GlassColors.T3, maxLines = 1)
            BasicTextField(
                value = value, onValueChange = onChange, enabled = enabled, singleLine = true,
                textStyle = GlassType.Row, cursorBrush = SolidColor(GlassColors.Accent),
                keyboardOptions = keyboard, keyboardActions = actions, visualTransformation = transformation,
                modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = label },
            )
        }
        if (clears && value.isNotEmpty() && enabled) GlassIconButton(
            R.drawable.gl_ic_x, stringResource(R.string.settings_search_clear), { onChange(""); focus.requestFocus() },
            // As far from the end of the field as from its upper and lower edge
            Modifier.offset(x = 12.dp), size = 44.dp, tone = ButtonTone.Fill2, iconSize = 16.dp,
        )
    }
}
