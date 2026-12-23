// 참고: 화면 틀은 ui/settings/DebugInfoScreen.kt, 배치는 시안 ui-prototype/build/{src,src_p}/{DeckProfiles,DeckName}.html, 순서 바꾸기는 ui/glass/Reorder.kt.
package com.limelight.ui.deck

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.limelight.R
import com.limelight.binding.input.advance_setting.CrownThumbnailView
import com.limelight.binding.input.advance_setting.config.PageConfigController
import com.limelight.binding.input.advance_setting.element.CrownTemplateBundles.BundleType
import com.limelight.binding.input.advance_setting.share.CrownProfileShareManager
import com.limelight.ui.apps.AnchoredMenu
import com.limelight.ui.glass.*
import com.limelight.ui.settings.DialogFrame
import kotlin.math.max

/*
 * The Control Deck profiles (prototype "배치 프로필 목록", "새 배치 · 이름 변경"): a tap on a card uses its profile,
 * the pencil edits the layout, ⋮ has the rest. Files, the database and the other screens stay in
 * ControlDeckProfilesActivity.
 */

class DeckProfile(val id: Long, val name: String, val buttons: Int, val preview: CrownProfileShareManager.ProfilePreview?) {
    /** The one that is always there. */
    val isDefault get() = id == 0L
}

/** How a new profile begins. */
enum class ProfileStart { EMPTY, COPY, SET }

@Stable
class DeckProfilesModel {
    var profiles by mutableStateOf(emptyList<DeckProfile>())
    var current by mutableLongStateOf(0L)
    internal var dialog by mutableStateOf<ProfilesDialog?>(null)
}

internal sealed interface ProfilesDialog {
    class New(val suggested: String) : ProfilesDialog {
        var name by mutableStateOf("")
        var start by mutableStateOf(ProfileStart.COPY)
        var set by mutableStateOf<BundleType?>(null)
        /** Shows the sets in place of the rest. */
        var picking by mutableStateOf(false)
    }
    /** What ⋮ offers, at [at] in the screen without its insets. */
    class Menu(val profile: DeckProfile, val at: IntOffset) : ProfilesDialog
    class Rename(val profile: DeckProfile) : ProfilesDialog
    class Delete(val profile: DeckProfile) : ProfilesDialog
}

interface DeckProfilesActions {
    fun close()
    fun use(profile: DeckProfile)
    fun edit(profile: DeckProfile)
    /** Makes a profile and opens it in the editor. [set] goes with [ProfileStart.SET]. */
    fun create(name: String, start: ProfileStart, set: BundleType?)
    fun rename(profile: DeckProfile, name: String)
    fun duplicate(profile: DeckProfile)
    fun move(from: Int, to: Int)
    fun export(profile: DeckProfile)
    fun share(profile: DeckProfile)
    fun delete(profile: DeckProfile)
    fun import()
}

fun showDeckProfilesScreen(activity: ComponentActivity, model: DeckProfilesModel, actions: DeckProfilesActions) {
    activity.enableEdgeToEdge()
    hideSystemStatusBar(activity)
    activity.setContent { DeckProfilesScreen(model, actions) }
}

private val Gap = 14.dp
/** Narrower than this, a card's name and badge don't fit in one line. */
private val CardMin = 480.dp
private val CardHeight = 120.dp
private val MenuWidth = 300.dp
private val PictureShape = GlassShapes.Tile

@Composable
private fun DeckProfilesScreen(model: DeckProfilesModel, actions: DeckProfilesActions) {
    val status = rememberDalbitStatus()
    val focusReturn = remember { FocusReturn() }
    val input = LocalInputModeManager.current
    val dialog = model.dialog
    val show = { next: ProfilesDialog? ->
        model.dialog = next
        // While the dialog still has the focus: once it is gone the window gives the focus to its first item
        if (next == null && input.inputMode == InputMode.Keyboard) focusReturn.back()
    }
    val profiles = model.profiles
    val context = LocalContext.current

    GlassScreen(wallpaper = { NightWallpaper() }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val compact = maxWidth < 720.dp
            // A phone on its side: the new profile's two questions go beside each other
            val low = !compact && maxHeight < 480.dp
            val side = if (compact) 16.dp else 24.dp
            // Where the menu opens is told in this box, which leaves out the insets like the menu's own layer
            val inside = remember { arrayOfNulls<LayoutCoordinates>(1) }
            val density = LocalDensity.current
            CompositionLocalProvider(LocalFocusReturn provides focusReturn) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .onPlaced { inside[0] = it }
                        // Asks the model: a dialog that just closed is still in this composition's [dialog]
                        .focusProperties { onEnter = { if (model.dialog != null) cancelFocusChange() } }
                        .focusGroup(),
                ) {
                    val scroll = rememberScrollState()
                    val viewport = remember { arrayOfNulls<LayoutCoordinates>(1) }
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val columns = if (maxWidth - side * 2 >= CardMin * 2 + Gap) 2 else 1
                        val narrow = (maxWidth - side * 2 - Gap * (columns - 1)) / columns < CardMin
                        val reorder = rememberReorder(profiles.size, scroll, { viewport[0] }, grid = true, actions::move)
                        FocusScrollInsets(24.dp, 24.dp) {
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    // The content starts lower than the page: cut at its edge, the shadow of the cards would show a line
                                    .padding(top = if (compact) 88.dp else 92.dp)
                                    .onPlaced { viewport[0] = it }
                                    .scrollEdgeFade(scroll, 24.dp)
                                    .verticalScroll(scroll)
                                    .padding(start = side, end = side, top = 32.dp, bottom = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(Gap),
                            ) {
                                CardGrid(columns, Gap, Modifier.fillMaxWidth()) {
                                    profiles.forEachIndexed { i, profile ->
                                        key(profile.id) {
                                            ProfileCard(
                                                profile, profile.id == model.current, narrow, reorder.item(i),
                                                if (profiles.size > 1) Modifier.dragsItem(reorder, i, afterLongPress = true) else Modifier,
                                                onUse = { if (profile.id != model.current) actions.use(profile) },
                                                onEdit = { actions.edit(profile) },
                                                onMenu = { button ->
                                                    val b = inside[0]!!.localBoundingBoxOf(button)
                                                    show(ProfilesDialog.Menu(profile, with(density) {
                                                        IntOffset((b.right - MenuWidth.toPx()).toInt(), (b.bottom + 8.dp.toPx()).toInt())
                                                    }))
                                                },
                                            )
                                        }
                                    }
                                }
                                GlassText(
                                    stringResource(if (profiles.size > 1) R.string.deck_profiles_hint_order else R.string.deck_profiles_hint),
                                    GlassType.Small, Modifier.padding(horizontal = 8.dp),
                                )
                            }
                        }
                    }
                    DalbitTopBar(
                        status = status, title = stringResource(R.string.deck_profiles_title),
                        onBack = actions::close, backLabel = stringResource(R.string.applist_back),
                    ) {
                        // The kit's cap-bar: the main action as the lighter capsule
                        Row(Modifier.height(52.dp).glass(GlassShapes.Pill).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            BarItem(R.drawable.gl_ic_download, stringResource(R.string.deck_profile_import), false, compact, actions::import)
                            BarItem(R.drawable.gl_ic_plus, stringResource(R.string.deck_profile_new), true, compact) {
                                show(ProfilesDialog.New(PageConfigController.freeName(context, profiles.map { it.name })))
                            }
                        }
                    }
                }
            }
            val back = {
                if (dialog is ProfilesDialog.New && dialog.picking) dialog.picking = false else show(null)
            }
            BackHandler(enabled = dialog != null) { back() }
            when (dialog) {
                null -> Unit
                is ProfilesDialog.Menu -> GlassDialogLayer(back) {
                    AnchoredMenu(dialog.at) { ProfileMenu(model, dialog.profile, actions, show) }
                }
                is ProfilesDialog.New -> GlassDialogLayer(back, step = dialog.picking) {
                    if (dialog.picking) SetsDialog(dialog) else NewDialog(model, dialog, compact, low, { show(null) }, actions)
                }
                is ProfilesDialog.Rename -> {
                    val field = remember { FocusRequester() }
                    GlassDialogLayer(back, field) { RenameDialog(dialog.profile, field, { show(null) }, actions) }
                }
                is ProfilesDialog.Delete -> GlassDialogLayer(back) { DeleteDialog(dialog.profile, { show(null) }, actions) }
            }
        }
    }
}

@Composable
private fun BarItem(@DrawableRes icon: Int, text: String, on: Boolean, small: Boolean, onClick: () -> Unit) {
    val shaped = Modifier
        .height(44.dp)
        .pressable(onClick, label = text)
        .clip(GlassShapes.Pill)
        .background(Color.White.copy(alpha = if (on) 0.14f else 0f))
    if (small) Box(shaped.width(52.dp), contentAlignment = Alignment.Center) { GlassIcon(icon, 18.dp) }
    else Row(
        shaped.padding(start = 14.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GlassIcon(icon, 18.dp)
        GlassText(text, GlassType.Label, maxLines = 1)
    }
}

// ---- the cards -------------------------------------------------------------------------------

/** Items of one size in rows, all of them children of this layout, as [Reorder] wants them. */
@Composable
private fun CardGrid(columns: Int, gap: Dp, modifier: Modifier, content: @Composable () -> Unit) =
    Layout(content, modifier) { cards, constraints ->
        val space = gap.roundToPx()
        val width = (constraints.maxWidth - space * (columns - 1)) / columns
        val height = cards.maxOfOrNull { it.maxIntrinsicHeight(width) } ?: 0
        val placed = cards.map { it.measure(Constraints.fixed(width, height)) }
        val rows = (cards.size + columns - 1) / columns
        layout(constraints.maxWidth, max(0, rows * (height + space) - space)) {
            placed.forEachIndexed { i, card -> card.placeRelative(i % columns * (width + space), i / columns * (height + space)) }
        }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileCard(
    profile: DeckProfile, current: Boolean, narrow: Boolean, item: Modifier, drags: Modifier,
    onUse: () -> Unit, onEdit: () -> Unit, onMenu: (LayoutCoordinates) -> Unit,
) {
    val shape = GlassShapes.Panel
    GlassPanel(
        item
            .semantics { selected = current }
            .pressable(onUse, role = Role.RadioButton, shape = shape, pressedScale = 0.98f)
            .then(if (current) Modifier.border(2.dp, GlassColors.Ok.copy(alpha = 0.6f), shape) else Modifier),
        surfaceModifier = Modifier.padding(horizontal = 14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = CardHeight),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (narrow) 8.dp else 12.dp),
        ) {
            // Not the whole card: a long press on a button is not a drag
            Row(
                Modifier.weight(1f).heightIn(min = CardHeight).then(drags),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (narrow) 12.dp else 18.dp),
            ) {
                Picture(profile, if (narrow) Modifier.size(96.dp, 64.dp) else Modifier.size(132.dp, 88.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val fixed = stringResource(R.string.deck_profile_badge_default)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassText(profile.name, GlassType.H3.copy(fontSize = 19.sp), Modifier.weight(1f, fill = false), maxLines = 1)
                        if (profile.isDefault && !narrow) GlassBadge(fixed)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (current) GlassBadge(stringResource(R.string.deck_profile_badge_current), BadgeTone.Ok)
                        if (profile.isDefault && narrow) GlassBadge(fixed)
                        GlassText(buttons(profile), GlassType.Small, maxLines = 1)
                    }
                }
            }
            GlassIconButton(R.drawable.gl_ic_edit, stringResource(R.string.deck_profile_edit, profile.name), onEdit, size = 52.dp, iconSize = 18.dp)
            val button = remember { arrayOfNulls<LayoutCoordinates>(1) }
            GlassIconButton(
                R.drawable.gl_ic_more_v, stringResource(R.string.crown_profile_more, profile.name), { button[0]?.let(onMenu) },
                Modifier.onPlaced { button[0] = it }, size = 52.dp,
            )
        }
    }
}

@Composable
private fun buttons(profile: DeckProfile) = pluralStringResource(R.plurals.deck_profile_button_count, profile.buttons, profile.buttons)

/** The layout in small, drawn by the view the panels in the stream use. */
@Composable
private fun Picture(profile: DeckProfile, modifier: Modifier) {
    val context = LocalContext.current
    val view = remember(profile.preview, context) { CrownThumbnailView(context).apply { bind(profile.preview) } }
    Box(modifier.clip(PictureShape).drawBehind {
        view.inset = 7.dp.toPx()
        val width = size.width.toInt()
        val height = size.height.toInt()
        if (view.width != width || view.height != height) view.layout(0, 0, width, height)
        view.draw(drawContext.canvas.nativeCanvas)
    })
}

@Composable
private fun ProfileMenu(model: DeckProfilesModel, profile: DeckProfile, actions: DeckProfilesActions, show: (ProfilesDialog?) -> Unit) {
    val act = { what: () -> Unit -> { show(null); what() } }
    GlassMenu(Modifier.width(MenuWidth)) {
        GlassMenuTitle(profile.name)
        GlassMenuItem(stringResource(R.string.deck_profile_rename), { show(ProfilesDialog.Rename(profile)) }, R.drawable.gl_ic_edit)
        GlassMenuItem(stringResource(R.string.deck_profile_duplicate), act { actions.duplicate(profile) }, R.drawable.gl_ic_copy)
        GlassMenuItem(stringResource(R.string.deck_profile_export), act { actions.export(profile) }, R.drawable.gl_ic_save)
        GlassMenuItem(stringResource(R.string.deck_profile_share), act { actions.share(profile) }, R.drawable.gl_ic_upload)
        // What a drag does, for the keyboard, gamepad and TalkBack
        val place = model.profiles.indexOfFirst { it.id == profile.id }
        if (place > 0) GlassMenuItem(stringResource(R.string.deck_profile_move_back), act { actions.move(place, place - 1) }, R.drawable.gl_ic_chev_up)
        if (place in 0 until model.profiles.lastIndex) GlassMenuItem(
            stringResource(R.string.deck_profile_move_on), act { actions.move(place, place + 1) }, R.drawable.gl_ic_chev_down,
        )
        if (!profile.isDefault) {
            GlassMenuSeparator()
            GlassMenuItem(
                stringResource(R.string.deck_profile_delete), { show(ProfilesDialog.Delete(profile)) }, R.drawable.gl_ic_trash, danger = true,
            )
        }
    }
}

// ---- dialogs ---------------------------------------------------------------------------------

@Composable
private fun NewDialog(
    model: DeckProfilesModel, dialog: ProfilesDialog.New, compact: Boolean, low: Boolean, close: () -> Unit, actions: DeckProfilesActions,
) {
    val make = {
        close()
        actions.create(dialog.name.trim().ifEmpty { dialog.suggested }, dialog.start, dialog.set)
    }
    val starts: @Composable (Modifier) -> Unit = {
        Labelled(stringResource(R.string.deck_profile_start), it) {
            GlassCard {
                Column(Modifier.padding(6.dp)) {
                    StartRow(stringResource(R.string.deck_profile_start_empty), dialog.start == ProfileStart.EMPTY, { dialog.start = ProfileStart.EMPTY })
                    model.profiles.find { it.isDefault }?.let { default ->
                        StartRow(
                            stringResource(R.string.deck_profile_start_copy, default.name), dialog.start == ProfileStart.COPY,
                            { dialog.start = ProfileStart.COPY }, end = buttons(default),
                        )
                    }
                    StartRow(
                        stringResource(R.string.deck_profile_start_set), dialog.start == ProfileStart.SET, { dialog.picking = true },
                        end = dialog.set?.takeIf { dialog.start == ProfileStart.SET }?.let { stringResource(it.shortRes) }, opens = true,
                    )
                }
            }
        }
    }
    NameFrame(
        stringResource(R.string.deck_profile_new), if (low) 720.dp else 520.dp, if (compact || low) 12.dp else 24.dp,
        stringResource(R.string.deck_profile_make), true, make, close,
    ) { typing, buttons ->
        val scroll = rememberScrollState()
        val body = Modifier.weight(1f, fill = false).scrollEdgeFade(scroll, 36.dp).verticalScroll(scroll)
        val name: @Composable (Modifier) -> Unit = {
            Labelled(if (typing) null else stringResource(R.string.deck_profile_name), it) {
                NameField(
                    dialog.name, { dialog.name = it }, stringResource(R.string.deck_profile_name_hint, dialog.suggested), onDone = make, end = buttons,
                )
            }
        }
        if (low) Row(body, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            name(Modifier.weight(1f))
            if (!typing) starts(Modifier.weight(1.4f))
        } else Column(body, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            name(Modifier)
            if (!typing) starts(Modifier)
        }
    }
}

/**
 * A dialog that asks for a name, with cancel and [done] below it. Above a phone's keyboard there is only room for the
 * field: then [content] is told so, and gets the buttons to put beside it.
 */
@Composable
private fun NameFrame(
    title: String, width: Dp, margin: Dp, done: String, enabled: Boolean, onDone: () -> Unit, close: () -> Unit,
    content: @Composable ColumnScope.(typing: Boolean, buttons: @Composable () -> Unit) -> Unit,
) = BoxWithConstraints(Modifier.imePadding(), contentAlignment = Alignment.Center) {
    val typing = maxHeight < 300.dp
    val buttons: @Composable () -> Unit = {
        GlassPill(stringResource(R.string.cancel), close, tone = ButtonTone.Ghost)
        GlassPill(done, onDone, tone = ButtonTone.Accent, enabled = enabled)
    }
    DialogFrame(if (typing) null else title, if (typing) 720.dp else width, margin = if (typing) 8.dp else margin) {
        content(typing, if (typing) buttons else ({ }))
        if (!typing) DialogActions { buttons() }
    }
}

/** The sets that the editor's panel offers as well. */
@Composable
private fun SetsDialog(dialog: ProfilesDialog.New) {
    DialogFrame(stringResource(R.string.deck_profile_start_set), width = 520.dp) {
        val scroll = rememberScrollState()
        GlassCard(Modifier.weight(1f, fill = false)) {
            Column(Modifier.scrollEdgeFade(scroll, 36.dp).verticalScroll(scroll).padding(6.dp)) {
                for (set in BundleType.entries) StartRow(stringResource(set.shortRes), dialog.start == ProfileStart.SET && dialog.set == set, {
                    dialog.set = set
                    dialog.start = ProfileStart.SET
                    dialog.picking = false
                })
            }
        }
        DialogActions { GlassPill(stringResource(R.string.applist_back), { dialog.picking = false }, tone = ButtonTone.Ghost) }
    }
}

@Composable
private fun Labelled(label: String?, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) = Column(modifier, Arrangement.spacedBy(8.dp)) {
    if (label != null) GlassText(label, GlassType.Small, color = GlassColors.T2)
    content()
}

@Composable
private fun StartRow(text: String, on: Boolean, onClick: () -> Unit, end: String? = null, opens: Boolean = false) = Row(
    Modifier
        .fillMaxWidth()
        .semantics { selected = on }
        .pressable(onClick, role = Role.RadioButton, shape = GlassShapes.Row, pressedScale = 0.98f)
        .clip(GlassShapes.Row)
        .background(Color.White.copy(alpha = if (on) 0.10f else 0f))
        .heightIn(min = 52.dp)
        .padding(horizontal = 16.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    GlassRadio(on)
    GlassText(text, GlassType.Row, Modifier.weight(1f))
    if (end != null) GlassText(end, GlassType.Small, maxLines = 1)
    if (opens) GlassIcon(R.drawable.gl_ic_chev, 16.dp, GlassColors.T3)
}

@Composable
private fun RenameDialog(profile: DeckProfile, field: FocusRequester, close: () -> Unit, actions: DeckProfilesActions) {
    var name by remember { mutableStateOf(profile.name) }
    val done = {
        val typed = name.trim()
        if (typed.isNotEmpty()) {
            close()
            if (typed != profile.name) actions.rename(profile, typed)
        }
    }
    // There is nothing else to do here, so by touch the keyboard opens at once too
    LaunchedEffect(Unit) { field.requestFocus() }
    NameFrame(
        stringResource(R.string.deck_profile_rename), 460.dp, 24.dp, stringResource(R.string.save), name.isNotBlank(), done, close,
    ) { _, buttons -> NameField(name, { name = it }, stringResource(R.string.deck_profile_name), Modifier.focusRequester(field), done, buttons) }
}

@Composable
private fun DeleteDialog(profile: DeckProfile, close: () -> Unit, actions: DeckProfilesActions) {
    DialogFrame(stringResource(R.string.deck_profile_delete_title)) {
        GlassText(stringResource(R.string.deck_profile_delete_message, profile.name), GlassType.Body)
        DialogActions {
            GlassPill(stringResource(R.string.cancel), close)
            GlassPill(stringResource(R.string.deck_profile_delete), { close(); actions.delete(profile) }, tone = ButtonTone.Danger)
        }
    }
}

/** One line, with [end] beside it; the cursor starts behind what is there. [hint] shows while it is empty. */
@Composable
private fun NameField(
    text: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, onDone: () -> Unit, end: @Composable () -> Unit,
) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    var value by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    var focused by remember { mutableStateOf(false) }
    val label = stringResource(R.string.deck_profile_name)
    GlassFieldBox(Modifier.weight(1f), focused) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.text.isEmpty()) GlassText(hint, GlassType.Row, color = GlassColors.T3, maxLines = 1)
            BasicTextField(
                value = value,
                onValueChange = { next ->
                    // Enter on a real keyboard
                    if (next.text.endsWith('\n')) onDone() else {
                        value = next.copy(next.text.replace('\n', ' '))
                        onChange(value.text)
                    }
                },
                singleLine = true, textStyle = GlassType.Row, cursorBrush = SolidColor(GlassColors.Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onDone() }),
                modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label },
            )
        }
    }
    end()
}
