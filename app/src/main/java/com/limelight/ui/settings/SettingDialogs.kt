// 참고: 시안 ui-prototype/build/src/SetList.html, SetSlider.html, SetInfo.html. 입력칸은 ui/pcs/AddPcScreen.kt,
// 값 규칙은 옛 preferences/의 SeekBarPreference, TrackpadStepsPreference, StreamSettings.
package com.limelight.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.limelight.R
import com.limelight.preferences.PreferenceConfiguration
import com.limelight.preferences.PreferenceDetails
import com.limelight.preferences.SettingKind
import com.limelight.preferences.SettingSpec
import com.limelight.preferences.SliderRange
import com.limelight.profiles.SettingsProfile
import com.limelight.ui.glass.*
import kotlin.math.abs
import kotlin.math.roundToInt

internal sealed interface SettingsDialog {
    /** Where leaving it goes; null for the screen. */
    val parent: SettingsDialog? get() = null

    data object PickPc : SettingsDialog
    /** Asked by [button], in its glass. */
    class ResetAll(val button: PopupButton) : SettingsDialog
    /** Takes over the settings of another app. */
    class ImportApp(val sources: List<ImportSource>) : SettingsDialog {
        val scroll = ScrollState(0)
        var chosen: ImportSource? by mutableStateOf(null)
    }
    /** The editor of a setting. */
    class Edit(val spec: SettingSpec) : SettingsDialog
    class Info(val spec: SettingSpec, override val parent: SettingsDialog? = null) : SettingsDialog
    /** Shown after a native resolution or frame rate was chosen. */
    class NativeWarning(@StringRes val title: Int, override val parent: SettingsDialog? = null) : SettingsDialog

    /** One that others open on top of: where it was scrolled to and what opened the other. */
    sealed class Base : SettingsDialog {
        val scroll = ScrollState(0)
        val focus = FocusRequester()
        var opened: Any? by mutableStateOf(null)
    }
    class Presets(val book: PresetBook) : Base()
    class PresetMenu(val preset: SettingsProfile, val network: Int, override val parent: Presets) : SettingsDialog
    class PresetEdit(val book: PresetBook, val draft: PresetDraft, override val parent: Presets?) : Base()
    class PresetValue(val spec: SettingSpec, override val parent: PresetEdit) : SettingsDialog
    class PresetLeave(override val parent: PresetEdit) : SettingsDialog
    class PresetDelete(val book: PresetBook, val preset: SettingsProfile, override val parent: Base) : SettingsDialog
}

/** Where back, Esc and a tap beside the dialog go. A changed preset is asked about first. */
internal fun SettingsDialog.back(): SettingsDialog? =
    if (this is SettingsDialog.PresetEdit && draft.changed) SettingsDialog.PresetLeave(this) else parent

/** Does a tap on the row open a dialog here, as opposed to another screen? */
internal val SettingSpec.hasEditor: Boolean
    get() = kind != SettingKind.TOGGLE && stores

@Composable
internal fun SettingsDialogs(model: SettingsModel, actions: SettingActions, compact: Boolean, show: (SettingsDialog?) -> Unit) {
    // Not when the slider is gone: its window takes a moment to go, and the glass goes back to what is stored along with it
    val trying = (model.dialog as? SettingsDialog.Edit)?.spec?.key == GlassLook.PREF
    DisposableEffect(trying) { onDispose { if (trying) GlassLook.tried = null } }
    Dialogs(model, actions, compact, show)
}

@Composable
private fun Dialogs(
    model: SettingsModel, actions: SettingActions, compact: Boolean, show: (SettingsDialog?) -> Unit, cancel: FocusRequester = remember { FocusRequester() },
) = GlassPopup(
    model.dialog, { show(model.dialog?.back()) },
    look = {
        when (it) {
            // An explanation leaves what it explains in sight
            is SettingsDialog.Info -> PopupLook.Note
            is SettingsDialog.ResetAll -> PopupLook.Ask
            else -> PopupLook.Window
        }
    },
    from = { (it as? SettingsDialog.ResetAll)?.button },
    // Back in a dialog: to what was open on top of it
    first = { if (it is SettingsDialog.ResetAll) cancel else (it as? SettingsDialog.Base)?.run { focus.takeIf { opened != null } } },
    wary = { it is SettingsDialog.PresetLeave || it is SettingsDialog.PresetDelete },
    soon = model.soonPresets,
) { dialog ->
    val close = { show(dialog.back()) }
    when (dialog) {
        SettingsDialog.PickPc -> PickDialog(
            stringResource(R.string.settings_choose_pc),
            model.pcs.map { it.name }, model.pcs.indexOfFirst { it.uuid == model.pc?.uuid },
            stringResource(R.string.settings_no_pcs), close,
        ) {
            model.openPc(model.pcs[it])
            close()
        }
        is SettingsDialog.ResetAll -> GlassAsk(
            Question(
                stringResource(R.string.settings_reset_all_title, model.scopeName().orEmpty()),
                AnnotatedString(
                    stringResource(if (model.scope == Scope.APP) R.string.settings_reset_all_app_message else R.string.settings_reset_all_pc_message),
                ),
            ),
            stringResource(R.string.settings_reset_all), {
                // With nothing left to reset the button goes
                dialog.button.leaves = true
                close()
                model.resetAll()
            }, close, cancel,
        )
        is SettingsDialog.ImportApp -> ImportAppDialog(model, dialog, close)
        is SettingsDialog.Edit -> EditDialog(scopeEditor(model, actions, dialog.spec, compact, close)) {
            show(SettingsDialog.NativeWarning(it))
        }
        is SettingsDialog.Info -> InfoDialog(dialog.spec)
        is SettingsDialog.NativeWarning -> DialogFrame(stringResource(dialog.title)) {
            GlassText(stringResource(R.string.text_native_res_dialog), GlassType.Body)
            DialogActions { GlassPill(stringResource(R.string.custom_resolution_done), close, tone = ButtonTone.Accent) }
        }
        is SettingsDialog.Presets -> PresetsDialog(model, dialog, compact, show)
        is SettingsDialog.PresetMenu -> PresetMenuDialog(model, dialog, show)
        is SettingsDialog.PresetEdit -> PresetEditDialog(model, actions, dialog, compact, show)
        is SettingsDialog.PresetValue -> EditDialog(presetEditor(model, actions, dialog, compact, show)) {
            show(SettingsDialog.NativeWarning(it, dialog.parent))
        }
        is SettingsDialog.PresetLeave -> PresetLeaveDialog(model, dialog, show)
        is SettingsDialog.PresetDelete -> PresetDeleteDialog(model, dialog, show)
    }
}

@Composable
private fun EditDialog(editor: Editor, warnNative: (Int) -> Unit) {
    val spec = editor.spec
    when {
        spec.kind == SettingKind.CHOICE -> ListDialog(editor, warnNative)
        spec.kind == SettingKind.SLIDER -> SliderDialog(editor, spec.range!!)
        spec.kind == SettingKind.TRACKPAD_STEPS -> TrackpadStepsDialog(editor)
        spec.key == "edit_diy_w_h" -> CustomSizesDialog(editor)
        spec.key == "custom_refresh_rate" -> TextDialog(editor, KeyboardType.Decimal, 7, R.string.pref_enter_value_0_9999, ::refreshRate)
        else -> TextDialog(editor, KeyboardType.Text, 500, 0) { it.trim() }
    }
}

/** What every editor needs: the setting, where it goes, and how to leave. */
internal class Editor(
    val settings: ScopedSettings, val spec: SettingSpec, val modes: DeviceModes?, val compact: Boolean,
    /** The button that gives the value up, and the name of what the setting follows then. */
    @StringRes val follow: Int, @StringRes val below: Int,
    /** Whose setting it is. */
    val badge: @Composable () -> Unit,
    private val store: (Any) -> Unit, private val drop: () -> Unit, val close: () -> Unit,
) {
    fun save(value: Any) {
        // "Done" without a change must not turn a followed value into one of its own
        if (value != settings.value(spec)) store(value)
        close()
    }

    fun reset() {
        drop()
        close()
    }
}

private fun scopeEditor(model: SettingsModel, actions: SettingActions, spec: SettingSpec, compact: Boolean, close: () -> Unit) = Editor(
    model.settings, spec, model.modes, compact,
    follow = when (model.scope) {
        Scope.GLOBAL -> R.string.settings_to_default
        Scope.PC -> R.string.settings_follow_global
        Scope.APP -> R.string.settings_follow_pc
    },
    below = when (model.scope) {
        Scope.GLOBAL -> R.string.settings_badge_default
        Scope.PC -> R.string.settings_value_global
        Scope.APP -> R.string.settings_value_pc
    },
    badge = {
        when (model.scope) {
            Scope.GLOBAL -> {}
            Scope.PC -> GlassBadge(stringResource(R.string.settings_scope_named, stringResource(R.string.settings_scope_pc), model.pc?.name.orEmpty()), BadgeTone.Teal)
            Scope.APP -> GlassBadge(stringResource(R.string.settings_scope_named, stringResource(R.string.settings_scope_app), model.app?.name.orEmpty()), BadgeTone.Accent)
        }
    },
    store = { actions.set(spec, it) }, drop = { actions.reset(spec) }, close = close,
)

// ---- list ------------------------------------------------------------------------------------

@Composable
private fun ListDialog(editor: Editor, warnNative: (Int) -> Unit) {
    val spec = editor.spec
    val settings = editor.settings
    val list = choices(LocalContext.current, settings, spec, editor.modes)
    val now = choiceValue(spec, settings.value(spec))
    val below = choiceValue(spec, settings.inherited(spec))
    var picked by remember { mutableStateOf(now) }
    EditorFrame(editor, onDone = {
        val choice = list.firstOrNull { it.value == picked }
        if (choice == null || choice.value == now) return@EditorFrame editor.close()
        editor.save(choice.value)
        if (choice.added) {
            when (spec.key) {
                "list_resolution" -> warnNative(R.string.title_native_res_dialog)
                "list_fps" -> warnNative(R.string.title_native_fps_dialog)
            }
        }
    }) {
        ChoiceList(list.map { it.name }, list.indexOfFirst { it.value == picked }, note = { i ->
            if (!list[i].usable) stringResource(R.string.settings_choice_later)
            else if (list[i].value == below) stringResource(editor.below) else null
        }, usable = { list[it].usable }) { picked = list[it].value }
    }
}

@Composable
internal fun ColumnScope.ChoiceList(
    names: List<String>, selected: Int, note: @Composable (Int) -> String? = { null }, usable: (Int) -> Boolean = { true },
    onPick: (Int) -> Unit,
) {
    val scroll = rememberScrollState()
    GlassCard(Modifier.weight(1f, fill = false)) {
        Column(Modifier.scrollEdgeFade(scroll, 36.dp).verticalScroll(scroll).padding(6.dp)) {
            names.forEachIndexed { i, name ->
                Row(
                    (if (usable(i)) Modifier else Modifier.alpha(0.45f))
                        .fillMaxWidth()
                        .semantics { this.selected = i == selected }
                        .pressable({ onPick(i) }, enabled = usable(i), role = Role.RadioButton, shape = GlassShapes.Row)
                        .clip(GlassShapes.Row)
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    GlassRadio(i == selected)
                    GlassText(name, GlassType.Row, Modifier.weight(1f))
                    note(i)?.let { GlassText(it, GlassType.Small, color = GlassColors.T3, maxLines = 1) }
                }
            }
        }
    }
}

/** Picks a PC at the tap. */
@Composable
private fun PickDialog(
    title: String, names: List<String>, selected: Int, emptyText: String, onClose: () -> Unit, onPick: (Int) -> Unit,
) {
    DialogFrame(title) {
        if (names.isEmpty()) GlassText(emptyText, GlassType.Body) else ChoiceList(names, selected, onPick = onPick)
        DialogActions { GlassPill(stringResource(R.string.cancel), onClose, tone = ButtonTone.Ghost) }
    }
}

// ---- slider ----------------------------------------------------------------------------------

private val BitrateQuickValues = listOf(20_000, 40_000, 60_000, 80_000, 120_000)

private fun SliderRange.fraction(value: Int) = ((value - min).toFloat() / (max - min)).coerceIn(0f, 1f)

/** One of the five labels under the slider: whole Mbps in between, not 75.5. */
private fun SliderRange.tick(i: Int): Int {
    val value = min + (max - min) * i / 4f
    return if (i in 1..3 && divisor >= 1000) (value / divisor).roundToInt() * divisor else stepped(value)
}

private fun SliderRange.stepped(value: Float): Int = ((value / step).roundToInt() * step).coerceIn(min, max)

@Composable
private fun SliderDialog(editor: Editor, range: SliderRange) {
    val spec = editor.spec
    val start = remember { (editor.settings.value(spec) as? Int) ?: range.min }
    val limit = if (range.manualMax > 0) range.manualMax else range.max
    var value by remember { mutableIntStateOf(start) }
    // Where the thumb is. Feeding the stepped value back would swallow small drags.
    var thumb by remember { mutableFloatStateOf(range.fraction(start)) }
    // What is being typed; null while the number follows the slider
    var typed by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current

    fun show(new: Int) {
        focus.clearFocus()
        typed = null
        value = new
        thumb = range.fraction(new)
    }
    /** The number as stored, whether or not it is in range. */
    fun parse(text: String): Int? = text.toDoubleOrNull()?.let { (it * range.divisor).coerceIn(-2e9, 2e9).roundToInt() }
    val wrong = typed?.let { text -> parse(text).let { it == null || it !in range.min..limit } } == true
    fun settle(): Int {
        val number = typed?.let(::parse)?.coerceIn(range.min, limit) ?: return value
        return if (range.manualMax > 0) number else range.stepped(number.toFloat())
    }

    // All glass shows it at once, this window too
    if (spec.key == GlassLook.PREF) LaunchedEffect(value) { GlassLook.tried = value }

    EditorFrame(editor, width = 600.dp, scrolls = true, onDone = { editor.save(settle()) }) {
        val step = if (range.keyStep > 0) range.keyStep else range.step
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            StepButton("−", range.number(step)) { show((settle() - step).coerceAtLeast(range.min)) }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                val title = stringResource(spec.titleRes)
                BasicTextField(
                    value = typed ?: range.number(value),
                    onValueChange = { text -> if (text.length <= 8 && text.all { it.isDigit() || it == '.' || it == '-' }) typed = text },
                    singleLine = true,
                    textStyle = GlassType.H1.copy(
                        fontSize = 56.sp, lineHeight = 64.sp, letterSpacing = (-1).sp, fontWeight = FontWeight.Bold,
                        color = if (wrong) GlassColors.DangerText else GlassColors.T1, textAlign = TextAlign.End,
                    ),
                    cursorBrush = SolidColor(GlassColors.Accent),
                    keyboardOptions = KeyboardOptions(
                        // The number keypads of some keyboards have no minus
                        keyboardType = if (range.min < 0) KeyboardType.Text else KeyboardType.Decimal, imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { show(settle()) }),
                    modifier = Modifier
                        .alignByBaseline()
                        .width(IntrinsicSize.Min)
                        .widthIn(min = 40.dp, max = 260.dp)
                        .semantics { contentDescription = title },
                )
                val unit = range.unitText()
                if (unit.isNotEmpty()) GlassText(unit, GlassType.H2, Modifier.alignByBaseline(), color = GlassColors.T2, maxLines = 1)
            }
            StepButton("+", range.number(step)) { show((settle() + step).coerceAtMost(limit)) }
        }
        if (value == 0 && typed == null && spec.key == "seekbar_metered_bitrate_kbps") {
            GlassText(
                valueText(editor.settings, spec, 0), GlassType.Small, Modifier.align(Alignment.CenterHorizontally).comesLater(),
                color = GlassColors.T2,
            )
        }
        Column(Modifier.makesWay(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            GlassSlider(thumb, {
                focus.clearFocus()
                typed = null
                thumb = it
                val tickIndex = SliderCheckpoints.indexOfFirst { cp -> abs(it - cp) < 0.0001f }
                value = if (tickIndex >= 0) range.tick(tickIndex) else range.stepped(range.min + it * (range.max - range.min))
            }, rest = remember { (editor.settings.default(spec) as? Int)?.let { range.fraction(it) } })
            Layout(
                content = {
                    for (i in 0..4) {
                        GlassText(range.number(range.tick(i)), GlassType.Cap, maxLines = 1)
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            ) { measurables, constraints ->
                val childConstraints = Constraints(maxWidth = constraints.maxWidth)
                val placeables = measurables.map { it.measure(childConstraints) }
                val knobHalfPx = SliderKnobHalf.toPx()
                val travel = (constraints.maxWidth - knobHalfPx * 2f).coerceAtLeast(0f)
                val height = placeables.maxOfOrNull { it.height } ?: 0
                layout(constraints.maxWidth, height) {
                    placeables.forEachIndexed { i, p ->
                        val centerX = knobHalfPx + (i / 4f) * travel
                        val x = (centerX - p.width / 2f).roundToInt().coerceIn(0, (constraints.maxWidth - p.width).coerceAtLeast(0))
                        p.placeRelative(x, 0)
                    }
                }
            }
        }
        if (spec.key == "seekbar_bitrate_kbps") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                BitrateQuickValues.forEach { quick ->
                    QuickValue(range.number(quick), selected = typed == null && quick == value) { show(quick) }
                }
            }
        }
        GlassText(
            stringResource(R.string.settings_slider_hint, range.number(range.min), numberText(range, limit)),
            GlassType.Small, Modifier.align(Alignment.CenterHorizontally),
            color = if (wrong) GlassColors.DangerText else GlassColors.T3,
        )
    }
}

@Composable
private fun StepButton(sign: String, step: String, onClick: () -> Unit) = GlassPill(sign + step, onClick, tone = ButtonTone.Fill2)

@Composable
private fun QuickValue(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .pressable(onClick)
            .clip(GlassShapes.Pill)
            .background(Color.White.copy(alpha = if (selected) 0.24f else 0.14f))
            .heightIn(min = 36.dp)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        GlassText(text, if (selected) GlassType.Label.copy(fontWeight = FontWeight.Bold) else GlassType.Label, maxLines = 1)
    }
}

// ---- text ------------------------------------------------------------------------------------

/** [accept] turns the text into what is stored, or null when it cannot be used. */
@Composable
private fun TextDialog(
    editor: Editor, keyboard: KeyboardType, maxLength: Int, @StringRes error: Int, accept: (String) -> String?,
) {
    // One line: a list of names may have been stored with line breaks
    var text by remember {
        mutableStateOf(editor.settings.value(editor.spec)?.toString().orEmpty().split('\n').joinToString(", ") { it.trim() })
    }
    var wrong by remember { mutableStateOf(false) }
    val done = {
        val value = accept(text)
        if (value == null) wrong = true else editor.save(value)
    }
    EditorFrame(editor, scrolls = true, onDone = done) {
        Field(text, { if (it.length <= maxLength) { text = it; wrong = false } }, Modifier.fillMaxWidth(), keyboard, name = stringResource(editor.spec.titleRes), onDone = done)
        if (wrong && error != 0) GlassText(stringResource(error), GlassType.Small, Modifier.comesLater(), color = GlassColors.DangerText)
    }
}

/**
 * For a one-line field. While a word is being typed, Enter on a real keyboard may come from the on-screen keyboard as a changed word
 * with a line break (Gboard, Korean): that is [onEnter], and the text stays as it was.
 */
internal fun oneLine(onEnter: () -> Unit, onChange: (String) -> Unit): (String) -> Unit =
    { text -> if (text.endsWith('\n')) onEnter() else onChange(text.replace('\n', ' ')) }

@Composable
internal fun Field(
    text: String, onChange: (String) -> Unit, modifier: Modifier, keyboard: KeyboardType, label: String = "",
    style: TextStyle = GlassType.Row, name: String = label, onDone: (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    GlassFieldBox(modifier, focused) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (text.isEmpty() && label.isNotEmpty()) GlassText(label, GlassType.Row, color = GlassColors.T3, maxLines = 1)
            BasicTextField(
                value = text, onValueChange = oneLine({ onDone?.invoke() }, onChange), singleLine = true, textStyle = style,
                cursorBrush = SolidColor(GlassColors.Accent),
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false, keyboardType = keyboard, imeAction = if (onDone != null) ImeAction.Done else ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                    .then(if (name.isEmpty()) Modifier else Modifier.semantics { contentDescription = name }),
            )
        }
    }
}

@Composable
private fun CustomSizesDialog(editor: Editor) {
    val context = LocalContext.current
    val sizes = remember {
        mutableStateListOf<String>().apply {
            PreferenceConfiguration.parseCustomResolutions(editor.settings.value(editor.spec)?.toString())
                .forEach { add("${it[0]}x${it[1]}") }
        }
    }
    var width by remember { mutableStateOf("") }
    var height by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun add(): Boolean {
        val size = PreferenceConfiguration.parseCustomResolution("${width}x$height")
        val name = size?.let { "${it[0]}x${it[1]}" }
        error = when (name) {
            null -> context.getString(R.string.custom_resolution_invalid, "${width}x$height")
            in sizes -> context.getString(R.string.custom_resolution_duplicate, name)
            else -> null
        }
        if (name == null || error != null) return false
        sizes += name
        width = ""
        height = ""
        return true
    }
    EditorFrame(editor, onDone = {
        // Typed but not added yet: that is what the user wants too
        if ((width.isEmpty() && height.isEmpty()) || add()) {
            val value = sizes.joinToString(", ")
            if (value.isEmpty() && editor.settings.value(editor.spec) == null) editor.close() else editor.save(value)
        }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val digits = { text: String -> text.length <= 5 && text.all(Char::isDigit) }
            Field(width, { if (digits(it)) width = it }, Modifier.weight(1f), KeyboardType.Number, stringResource(R.string.custom_resolution_width))
            GlassText("×", GlassType.Row, color = GlassColors.T2)
            Field(
                height, { if (digits(it)) height = it }, Modifier.weight(1f), KeyboardType.Number,
                stringResource(R.string.custom_resolution_height), onDone = { add() },
            )
            GlassPill(stringResource(R.string.custom_resolution_add), { add() })
        }
        error?.let { GlassText(it, GlassType.Small, Modifier.comesLater(), color = GlassColors.DangerText) }
        if (sizes.isEmpty()) {
            GlassText(stringResource(R.string.custom_resolution_empty), GlassType.Small, Modifier.makesWay(), color = GlassColors.T3)
        } else {
            val scroll = rememberScrollState()
            GlassCard(Modifier.weight(1f, fill = false).makesWay()) {
                Column(Modifier.scrollEdgeFade(scroll, 36.dp).verticalScroll(scroll).padding(6.dp)) {
                    sizes.toList().forEach { size ->
                        Row(Modifier.fillMaxWidth().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            GlassText(size.replace("x", " × "), GlassType.Row, Modifier.weight(1f))
                            GlassIconButton(
                                R.drawable.gl_ic_trash, stringResource(R.string.custom_resolution_remove, size), { sizes -= size },
                                size = 44.dp, tone = ButtonTone.Ghost, iconSize = 18.dp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackpadStepsDialog(editor: Editor) {
    fun fields(text: String?) = PreferenceConfiguration.parseTrackpadSpeedSteps(text)?.map(Int::toString)
    val steps = remember {
        mutableStateListOf<String>().apply {
            addAll(
                fields(editor.settings.value(editor.spec)?.toString())
                    ?: fields(PreferenceConfiguration.DEFAULT_TRACKPAD_SPEED_STEPS)!!
            )
        }
    }
    var problem by remember { mutableIntStateOf(0) }
    EditorFrame(editor, width = 560.dp, scrolls = true, description = R.string.trackpad_steps_hint, onDone = {
        val text = steps.joinToString(",")
        problem = PreferenceConfiguration.trackpadSpeedStepsProblem(text)
        if (problem == 0) editor.save(text)
    }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            steps.forEachIndexed { i, step ->
                Column(
                    Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Field(
                        step, { if (it.length <= 3 && it.all(Char::isDigit)) { steps[i] = it; problem = 0 } },
                        Modifier.fillMaxWidth(), KeyboardType.Number, style = GlassType.Row.copy(textAlign = TextAlign.Center),
                        name = "${stringResource(editor.spec.titleRes)} ${i + 1}",
                    )
                    GlassText(
                        when (i) {
                            0 -> stringResource(R.string.trackpad_speed_slow)
                            steps.lastIndex -> stringResource(R.string.trackpad_speed_fast)
                            else -> "${i + 1}"
                        },
                        GlassType.Cap, maxLines = 1,
                    )
                }
            }
        }
        if (problem != 0) GlassText(stringResource(problem), GlassType.Small, Modifier.comesLater(), color = GlassColors.DangerText)
    }
}

// ---- about a setting -------------------------------------------------------------------------

/** What changing it costs, 1 to 3. Only for settings whose explanation says so. */
private class Cost(val network: Int, val device: Int, @StringRes val advice: Int)

private val Costs = mapOf(
    "list_resolution" to Cost(3, 3, R.string.settings_advice_resolution),
    "list_fps" to Cost(2, 2, R.string.settings_advice_fps),
    "seekbar_bitrate_kbps" to Cost(3, 1, R.string.settings_advice_bitrate),
    "checkbox_enable_hdr" to Cost(2, 1, R.string.settings_advice_hdr),
)

@Composable
private fun InfoDialog(spec: SettingSpec) {
    val title = stringResource(spec.titleRes)
    val detail = PreferenceDetails.detailOf(spec.key).takeIf { it != 0 } ?: spec.summaryRes
    val host = PreferenceDetails.hostSettingOf(spec.key)
    val scroll = rememberScrollState()
    DialogFrame(title, width = 440.dp, style = GlassType.H3.copy(fontSize = 18.sp)) {
        Column(
            Modifier.weight(1f, fill = false).scrollEdgeFade(scroll, 36.dp).verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (detail != 0) GlassText(stringResource(detail), GlassType.Body)
            Costs[spec.key]?.let { cost ->
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CostRow(R.string.settings_cost_network) { Dots(cost.network) }
                        CostRow(R.string.settings_cost_device) { Dots(cost.device) }
                        CostRow(R.string.settings_advice) { GlassText(stringResource(cost.advice), GlassType.Label) }
                    }
                }
            }
            if (host != 0) {
                GlassText(stringResource(R.string.host_setting_title), GlassType.Label.copy(fontWeight = FontWeight.Bold))
                GlassText(stringResource(R.string.host_setting_message, title, stringResource(host)), GlassType.Small, color = GlassColors.T2)
            }
        }
    }
}

@Composable
private fun CostRow(@StringRes label: Int, content: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        GlassText(stringResource(label), GlassType.Small, Modifier.width(90.dp), color = GlassColors.T2)
        content()
    }
}

@Composable
private fun Dots(level: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (it < level) GlassColors.Warn else Color.White.copy(alpha = 0.2f)))
        }
        GlassText(
            stringResource(
                when (level) {
                    1 -> R.string.settings_cost_1
                    2 -> R.string.settings_cost_2
                    else -> R.string.settings_cost_3
                }
            ),
            GlassType.Small, Modifier.padding(start = 6.dp), color = GlassColors.T2,
        )
    }
}

// ---- frame -----------------------------------------------------------------------------------

/**
 * The scope the value goes to, what the setting is, the editor, and "follow", cancel and done.
 * In a short window (a phone, or the keyboard is up) the buttons move next to the title.
 * [scrolls]: the editor has no scrolling part of its own.
 */
@Composable
private fun EditorFrame(
    editor: Editor, onDone: () -> Unit, width: Dp = 500.dp, @StringRes description: Int = 0, scrolls: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) = BoxWithConstraints(contentAlignment = Alignment.Center) {
    val short = maxHeight < 440.dp
    val tiny = maxHeight < 280.dp
    val follow: (@Composable () -> Unit)? = if (!editor.settings.canReset(editor.spec)) null else ({
        GlassPill(
            stringResource(editor.follow),
            editor::reset, icon = R.drawable.gl_ic_reset, tone = ButtonTone.Ghost,
        )
    })
    val leave: @Composable () -> Unit = {
        GlassPill(stringResource(R.string.cancel), editor.close, tone = ButtonTone.Ghost)
        GlassPill(stringResource(R.string.custom_resolution_done), onDone, tone = ButtonTone.Accent)
    }

    val spec = editor.spec
    val text = if (description != 0) description else if (spec.dialogRes != 0) spec.dialogRes else spec.summaryRes
    DialogFrame(stringResource(spec.titleRes), if (short) maxOf(width, 720.dp) else width, margin = if (short) 8.dp else 24.dp, badge = editor.badge, actions = {
        if (short) {
            follow?.invoke()
            leave()
        }
    }) {
        // With the keyboard up on a phone only the editor itself still fits
        if (text != 0 && !tiny) GlassText(stringResource(text), GlassType.Small, color = GlassColors.T2)
        Column(
            Modifier.weight(1f, fill = false).then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier),
            verticalArrangement = Arrangement.spacedBy(16.dp), content = content,
        )
        if (!short) Actions(editor.compact, follow, leave)
    }
}

/** [start] sits at the left; on narrow windows it gets a line of its own. */
@Composable
internal fun Actions(compact: Boolean, start: (@Composable () -> Unit)?, end: @Composable () -> Unit) {
    if (compact && start != null) {
        Column(Modifier.atWindowEnd(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            start()
            DialogActions(alone = false) { end() }
        }
    } else {
        DialogActions {
            if (start != null) {
                start()
                Box(Modifier.weight(1f))
            }
            end()
        }
    }
}

/** A dialog card. [title] null: no top line. */
@Composable
internal fun DialogFrame(
    title: String?, width: Dp = 500.dp, style: TextStyle = GlassType.H2, badge: @Composable () -> Unit = {},
    margin: Dp = 24.dp, actions: @Composable RowScope.() -> Unit = {},
    icon: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit,
) {
    GlassDialogCard(Modifier.padding(margin).widthIn(max = width).fillMaxWidth()) {
        if (title != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            icon()
            GlassText(title, style, Modifier.weight(1f))
            Box(Modifier.widthIn(max = width / 2)) { badge() }
            actions()
        }
        content()
    }
}
