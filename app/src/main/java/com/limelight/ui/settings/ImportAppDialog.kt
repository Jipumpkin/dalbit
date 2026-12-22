// 참고: 시안 ui-prototype/build/src/ImportApp.html. 앱 목록은 profiles/LayerMigration.CachedAppDirectory가 읽는다.
package com.limelight.ui.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.preferences.SettingsRegistry
import com.limelight.ui.glass.*

/** Below this the apps and what would be imported scroll as one. */
private const val RoomyHeight = 600

@Composable
internal fun ImportAppDialog(model: SettingsModel, dialog: SettingsDialog.ImportApp, close: () -> Unit) {
    val name = model.scopeName().orEmpty()
    // Read again with the settings: the network may change under the dialog, and what a preset decides with it
    val items = remember(model.settings) { dialog.sources.associateWith { model.settings.importable(it.target) } }
    val chosen = dialog.chosen
    val picked = items[chosen].orEmpty()
    DialogFrame(
        stringResource(R.string.settings_import), width = 680.dp,
        badge = { GlassBadge(stringResource(R.string.settings_import_to, name), BadgeTone.Accent) },
        icon = { GlassIcon(R.drawable.gl_ic_copy, 24.dp) },
    ) {
        if (dialog.sources.isEmpty()) {
            GlassText(stringResource(R.string.settings_import_none), GlassType.Body)
            DialogActions { GlassPill(stringResource(R.string.settings_import_close), close, large = true) }
            return@DialogFrame
        }
        val locked = remember(model.settings) { SettingsRegistry.all.any { model.settings.locked(it) } }
        GlassText(
            stringResource(R.string.settings_import_text, name) +
                if (locked) " " + stringResource(R.string.settings_import_presets) else "",
            GlassType.Small,
        )
        if (LocalConfiguration.current.screenHeightDp >= RoomyHeight) {
            GlassCard(Modifier.weight(1f, fill = false)) {
                Column(Modifier.scrollEdgeFade(dialog.scroll, 36.dp).verticalScroll(dialog.scroll).padding(6.dp)) { Sources(dialog, items) }
            }
            if (chosen != null) Preview(model, chosen, picked, Modifier)
        } else {
            val preview = remember { BringIntoViewRequester() }
            Column(
                Modifier.weight(1f, fill = false).scrollEdgeFade(dialog.scroll, 36.dp).verticalScroll(dialog.scroll),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassCard { Column(Modifier.padding(6.dp)) { Sources(dialog, items) } }
                if (chosen != null) Preview(model, chosen, picked, Modifier.bringIntoViewRequester(preview))
            }
            LaunchedEffect(chosen) { if (chosen != null) preview.bringIntoView() }
        }
        DialogActions {
            GlassPill(stringResource(R.string.cancel), close, large = true)
            GlassPill(
                if (chosen == null) stringResource(R.string.settings_import_do)
                else pluralStringResource(R.plurals.settings_import_do_count, picked.size, picked.size),
                { chosen?.let { model.importFrom(it.target) }; close() },
                tone = ButtonTone.Accent, large = true, enabled = picked.isNotEmpty(),
            )
        }
    }
}

@Composable
private fun ColumnScope.Sources(dialog: SettingsDialog.ImportApp, items: Map<ImportSource, List<ScopedSettings.Importable>>) {
    for ((source, list) in items) {
        val selected = source === dialog.chosen
        Row(
            Modifier
                .fillMaxWidth()
                .semantics { this.selected = selected }
                .pressable({ dialog.chosen = source }, role = Role.RadioButton, shape = GlassShapes.Row)
                .clip(GlassShapes.Row)
                .heightIn(min = 58.dp)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            GlassRadio(selected)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                GlassText(source.name, GlassType.Row, maxLines = 2)
                GlassText(source.pc, GlassType.Cap, maxLines = 1)
            }
            GlassText(
                pluralStringResource(R.plurals.settings_import_count, list.size, list.size),
                GlassType.Small, color = GlassColors.T3, maxLines = 1,
            )
        }
    }
}

/** What the import would change. */
@Composable
private fun Preview(model: SettingsModel, source: ImportSource, items: List<ScopedSettings.Importable>, modifier: Modifier) {
    val scroll = remember(source) { ScrollState(0) }
    val roomy = LocalConfiguration.current.screenHeightDp >= RoomyHeight
    GlassCard(modifier.fillMaxWidth(), fill = GlassColors.Accent.copy(alpha = 0.14f)) {
        Column(
            (if (roomy) Modifier.heightIn(max = 200.dp).scrollEdgeFade(scroll, 24.dp).verticalScroll(scroll) else Modifier)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlassText(stringResource(R.string.settings_import_items, source.name), GlassType.H3)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (item in items) {
                    val value = valueText(model.settings, item.spec, item.value, model.modes)
                    GlassBadge("${stringResource(item.spec.titleRes)} · $value", BadgeTone.Accent)
                }
            }
            val replaced = items.count { it.replaces }
            if (replaced > 0) GlassText(
                pluralStringResource(R.plurals.settings_import_replaces, replaced, replaced, model.scopeName().orEmpty()),
                GlassType.Small,
            )
        }
    }
}
