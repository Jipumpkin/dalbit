// 참고: 시안 ui-prototype/build/src/SetSearch.html. 결과 줄은 SettingRows.kt의 것을 그대로 쓴다.
package com.limelight.ui.settings

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.limelight.R
import com.limelight.preferences.SettingGroup
import com.limelight.preferences.SettingSpec
import com.limelight.preferences.SettingsRegistry
import com.limelight.ui.glass.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// ---- matching --------------------------------------------------------------------------------

/**
 * Text to search in or for. Spaces and case do not count, and Hangul is compared by the letters it
 * is typed with, so "프렝" on the way to "프레임" already finds it and nothing blinks while typing.
 */
internal class Searchable(text: String) {
    private val letters = StringBuilder()
    /** The character each letter comes from. */
    private val from = ArrayList<Int>()

    init {
        text.forEachIndexed { i, char ->
            for (letter in lettersOf(char)) {
                letters.append(letter)
                from += i
            }
        }
    }

    /** The characters that match [query], from the start of one on; null when there are none. */
    fun find(query: Searchable): IntRange? {
        if (query.letters.isEmpty()) return null
        val wanted = query.letters.toString()
        var at = letters.indexOf(wanted)
        while (at >= 0) {
            if (at == 0 || from[at - 1] != from[at]) return from[at]..from[at + wanted.length - 1]
            at = letters.indexOf(wanted, at + 1)
        }
        return null
    }

    private companion object {
        val INITIALS = "ㄱ ㄲ ㄴ ㄷ ㄸ ㄹ ㅁ ㅂ ㅃ ㅅ ㅆ ㅇ ㅈ ㅉ ㅊ ㅋ ㅌ ㅍ ㅎ".split(' ')
        val VOWELS = "ㅏ ㅐ ㅑ ㅒ ㅓ ㅔ ㅕ ㅖ ㅗ ㅗㅏ ㅗㅐ ㅗㅣ ㅛ ㅜ ㅜㅓ ㅜㅔ ㅜㅣ ㅠ ㅡ ㅡㅣ ㅣ".split(' ')
        val FINALS = listOf("") +
            "ㄱ ㄲ ㄱㅅ ㄴ ㄴㅈ ㄴㅎ ㄷ ㄹ ㄹㄱ ㄹㅁ ㄹㅂ ㄹㅅ ㄹㅌ ㄹㅍ ㄹㅎ ㅁ ㅂ ㅂㅅ ㅅ ㅆ ㅇ ㅈ ㅊ ㅋ ㅌ ㅍ ㅎ".split(' ')

        fun lettersOf(char: Char): String = when {
            char.isWhitespace() -> ""
            char in '가'..'힣' -> (char - '가').let { INITIALS[it / 588] + VOWELS[it % 588 / 28] + FINALS[it % 28] }
            else -> char.lowercaseChar().toString()
        }
    }
}

/** A setting with the text it is found by. */
internal class SearchEntry(
    val spec: SettingSpec, val title: String, val summary: String, val options: List<String>, group: String,
) {
    private val inTitle = Searchable(title)
    private val inSummary = Searchable(summary)
    private val inOptions = options.map(::Searchable)
    private val inGroup = Searchable(group)

    /** All of [query] in the title, or each of its words somewhere. The category alone is not enough: it would list all of it. */
    fun match(query: String): SearchHit? {
        inTitle.find(Searchable(query))?.let { return SearchHit(this, it, null) }
        val words = query.split(' ').filter { it.isNotBlank() }.map(::Searchable)
        if (words.isEmpty()) return null
        var mark: IntRange? = null
        var option: String? = null
        var own = false
        for (word in words) {
            val title = inTitle.find(word)
            val choice = if (title != null || inSummary.find(word) != null) -1 else inOptions.indexOfFirst { it.find(word) != null }
            when {
                title != null -> { mark = mark ?: title; own = true }
                choice >= 0 -> { option = option ?: options[choice]; own = true }
                inSummary.find(word) != null -> own = true
                inGroup.find(word) == null -> return null
            }
        }
        return if (own) SearchHit(this, mark, option) else null
    }
}

/** [mark]: what to highlight in the title. [option]: the choice that matched, when nothing the row shows did. */
internal class SearchHit(val entry: SearchEntry, val mark: IntRange?, val option: String?) {
    val spec get() = entry.spec
}

/** By category as the screen has them, but one with a match in a title comes first; so do such rows. */
internal fun List<SearchHit>.byGroup(): List<Pair<SettingGroup, List<SearchHit>>> =
    groupBy { it.spec.group }.toList()
        .sortedWith(compareBy({ (_, hits) -> hits.none { it.mark != null } }, { (group, _) -> group }))
        .map { (group, hits) -> group to hits.sortedBy { it.mark == null } }

/** Everything this device has a row for, whatever the scope. */
internal fun searchEntries(context: Context, model: SettingsModel): List<SearchEntry> =
    SettingsRegistry.all.filter { model.available(it) }.map { spec ->
        SearchEntry(
            spec, context.getString(spec.titleRes),
            if (spec.summaryRes != 0) context.getString(spec.summaryRes) else "",
            if (spec.entriesRes != 0) choices(context, model.settings, spec, model.modes).map { it.name } else emptyList(),
            context.getString(spec.group.titleRes),
        )
    }

internal class SearchResults(val here: List<SearchHit>, val onlyGlobal: Int)

/** Not read here but by what shows them: with another scope the whole screen would be made again. */
@Composable
internal fun rememberSearchResults(model: SettingsModel, query: String): State<SearchResults> {
    val context = LocalContext.current
    val entries = remember(LocalConfiguration.current, model.modes) { lazy { Snapshot.withoutReadObservation { searchEntries(context, model) } } }
    // Half of what it takes to make the screen, for something that is seldom opened: not before the screen is there, and beside it
    LaunchedEffect(entries) {
        delay(800)
        withContext(Dispatchers.Default) { entries.value }
    }
    return remember(entries, query) {
        derivedStateOf {
            val (here, elsewhere) = entries.value.mapNotNull { it.match(query) }.partition { model.settings.offers(it.spec) }
            SearchResults(here, elsewhere.size)
        }
    }
}

// ---- screen ----------------------------------------------------------------------------------

/** "PC: Jipmupkin", or "Global". */
@Composable
private fun SettingsModel.scopeText(): String {
    val name = scopeName() ?: return stringResource(R.string.settings_scope_global)
    return stringResource(
        R.string.settings_scope_named,
        stringResource(if (scope == Scope.APP) R.string.settings_scope_app else R.string.settings_scope_pc), name,
    )
}

@Composable
private fun ResultCount(model: SettingsModel, count: Int, modifier: Modifier = Modifier) = GlassText(
    pluralStringResource(R.plurals.settings_search_count, count, count, model.scopeText()),
    GlassType.Small, modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = GlassColors.T2, maxLines = 1,
)

/** The field in the top bar's [BarSearch]; [out] is how far it is open. [query] is still there while it closes. */
@Composable
internal fun SettingSearchBar(
    model: SettingsModel, query: String, found: State<SearchResults>, compact: Boolean, field: FocusRequester, out: () -> Float,
) {
    val results by found
    val open = model.query != null
    val label = stringResource(R.string.settings_search)
    val keyboard = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    // Not again after a dialog or a turn of the device, when there is something to look at
    LaunchedEffect(open) { if (open && query.isEmpty()) field.requestFocus() }
    // Narrow at first, as the button it comes from: only the icon has room
    val wide = Modifier.graphicsLayer { alpha = part(out(), 0.3f, 0.8f) }
    Box(Modifier.fillMaxSize().glass(GlassShapes.Pill)) {
        Box(Modifier.matchParentSize().then(wide).border(
            if (focused) 2.dp else 1.dp,
            if (focused) GlassColors.Accent else Color.White.copy(alpha = 0.14f), GlassShapes.Pill,
        ))
        Row(Modifier.fillMaxSize().padding(start = 17.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassIcon(R.drawable.gl_ic_search, 18.dp, modifier = Modifier.graphicsLayer {
                alpha = lerp(1f, GlassColors.T2.alpha, out())
                // The button's is 20dp
                scaleX = lerp(20f / 18f, 1f, out())
                scaleY = scaleX
            })
            Row(
                Modifier.weight(1f).fillMaxHeight().then(wide).padding(start = 13.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) GlassText(label, GlassType.Row, Modifier.clearAndSetSemantics {}, color = GlassColors.T3, maxLines = 1)
                    BasicTextField(
                        value = query, onValueChange = oneLine({ keyboard?.hide() }) { if (model.query != null) model.query = it },
                        singleLine = true, textStyle = GlassType.Row, cursorBrush = SolidColor(GlassColors.Accent),
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(field)
                            // The on-screen keyboard goes as soon as the field begins to
                            .focusProperties { if (!open) canFocus = false }
                            .onFocusChanged { focused = it.isFocused }
                            .semantics { contentDescription = label },
                    )
                }
                if (query.isNotBlank() && !compact) ResultCount(model, results.here.size)
                if (query.isNotEmpty()) {
                    GlassIconButton(
                        R.drawable.gl_ic_x, stringResource(R.string.settings_search_clear), { model.query = ""; field.requestFocus() },
                        size = 44.dp, tone = ButtonTone.Fill2, iconSize = 16.dp,
                    )
                } else Spacer(Modifier.width(12.dp))
            }
        }
    }
}

/** Takes the place of the categories and the settings. */
@Composable
internal fun SettingSearchResults(
    model: SettingsModel, actions: SettingActions, found: State<SearchResults>, modifier: Modifier, compact: Boolean,
    field: FocusRequester, openDialog: (SettingsDialog) -> Unit,
) {
    val results by found
    val query = model.query.orEmpty()
    val input = LocalInputModeManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    GlassPanel(modifier, kind = GlassKind.Strong) {
        if (query.isBlank()) return@GlassPanel Note(stringResource(R.string.settings_search_hint, model.scopeText()))
        // From the top again when the text changes
        val list = rememberSaveable(query, saver = LazyListState.Saver) { LazyListState() }
        // Reading the results: make room for them
        LaunchedEffect(list.isScrollInProgress) {
            if (list.isScrollInProgress && input.inputMode == InputMode.Touch) keyboard?.hide()
        }
        Box(Modifier.fillMaxSize()) {
            FocusScrollInsets(ListEdgeRoom, ListEdgeRoom) { LazyColumn(
                Modifier.fillMaxSize(),
                state = list,
                contentPadding = PaddingValues(ListInset),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (compact) item("count") { ResultCount(model, results.here.size, Modifier.padding(start = 8.dp)) }
                if (results.here.isEmpty()) item("none") {
                    GlassText(
                        stringResource(R.string.settings_search_none, query.trim(), model.scopeText()),
                        GlassType.Body, Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                    )
                }
                for ((group, hits) in results.here.byGroup()) {
                    item("group ${group.name}") { GroupHeader(group) }
                    items(hits, key = { it.spec.key }) { hit ->
                        OpeningSettingItem(
                            model, actions, hit.spec, compact, openDialog, mark = hit.mark,
                            note = hit.option?.let { stringResource(R.string.settings_search_option, it) } ?: hit.entry.summary.ifEmpty { null },
                        )
                    }
                }
                if (results.onlyGlobal > 0) item("global") {
                    Row(
                        Modifier.fillMaxWidth().clip(ListItemShape).background(Color.White.copy(alpha = 0.06f))
                            .padding(start = 20.dp, top = 12.dp, end = 16.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        GlassText(
                            pluralStringResource(R.plurals.settings_search_global, results.onlyGlobal, results.onlyGlobal),
                            GlassType.Small, Modifier.weight(1f), color = GlassColors.T2,
                        )
                        GlassPill(stringResource(R.string.settings_search_global_show), {
                            // The button goes with the scope: keep the keyboard's place
                            if (input.inputMode == InputMode.Keyboard) field.requestFocus()
                            model.openGlobal()
                        })
                    }
                }
            } }
            ListEdges(list, EdgeLook.Panel, EdgeLook.Panel, GlassKind.Strong.flat)
        }
    }
}

@Composable
private fun GroupHeader(group: SettingGroup) {
    Row(
        Modifier.padding(start = 8.dp, top = 8.dp).semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GlassIcon(group.icon, 16.dp, tint = GlassColors.T2)
        GlassText(stringResource(group.titleRes), GlassType.Sect)
    }
}

@Composable
private fun Note(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        GlassText(text, GlassType.Body.copy(textAlign = TextAlign.Center), color = GlassColors.T2)
    }
}
