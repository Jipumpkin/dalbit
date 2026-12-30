// 참고 없음: 시안 ui-prototype/y1/y1-3-wallpaper.html의 설정 → 화면 표시 배경화면 카드.
package com.limelight.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.RoundedRectangle
import com.limelight.LimeLog
import com.limelight.R
import com.limelight.ui.glass.BadgeTone
import com.limelight.ui.glass.ButtonTone
import com.limelight.ui.glass.ChangingBadge
import com.limelight.ui.glass.GlassCard
import com.limelight.ui.glass.GlassColors
import com.limelight.ui.glass.GlassIcon
import com.limelight.ui.glass.GlassPill
import com.limelight.ui.glass.GlassShapes
import com.limelight.ui.glass.GlassSlider
import com.limelight.ui.glass.GlassText
import com.limelight.ui.glass.GlassToggle
import com.limelight.ui.glass.GlassType
import com.limelight.ui.glass.WALLPAPER_MAX_SCRIM
import com.limelight.ui.glass.WallpaperPreset
import com.limelight.ui.glass.WallpaperPreview
import com.limelight.ui.glass.WallpaperState
import com.limelight.ui.glass.pressable
import com.limelight.ui.glass.rememberTouchBack
import com.limelight.ui.status.Notice
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val PreviewShape = RoundedRectangle(20.dp)
private val ThumbShape = RoundedRectangle(14.dp)
private val SubSectionShape = RoundedRectangle(16.dp)

private object OpenImage : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).addCategory(Intent.CATEGORY_OPENABLE)
}

/**
 * Wallpaper chooser card inside Settings → Display (global scope only): live miniature preview,
 * 4 built-in presets + custom photo picker (SAF OpenDocument), reset to default, inline motion
 * toggle for built-in presets (disabled on static-only preset), and inline readability scrim
 * slider with auto-dim reset when a custom photo is active.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WallpaperSectionCard(activity: ComponentActivity, compact: Boolean) {
    val scope = rememberCoroutineScope()
    val preset = WallpaperState.effectivePreset
    val motionEnabled = WallpaperState.motionEnabled
    val hasCustom = WallpaperState.hasCustomFile
    val customImage = WallpaperState.customImage
    val autoScrim = WallpaperState.autoScrim
    val scrimOverride = WallpaperState.scrimOverride
    val scrimPercent = WallpaperState.effectiveScrimPercent
    val canReset = WallpaperState.canResetToDefault
    var importing by remember { mutableStateOf(false) }

    WallpaperState.EnsureCustomLoaded()

    val picker = rememberLauncherForActivityResult(OpenImage) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            val result = WallpaperState.importCustomWallpaper(activity, uri)
            importing = false
            result.onSuccess { analysis ->
                Notice.done(activity, activity.getString(R.string.wallpaper_import_done, analysis.autoScrimPercent))
            }.onFailure {
                Notice.failed(activity, R.string.wallpaper_import_failed, it.message)
            }
        }
    }

    fun launchPicker() {
        try {
            picker.launch(arrayOf("image/*"))
        } catch (e: ActivityNotFoundException) {
            LimeLog.warning("Wallpaper: no image picker: $e")
            Notice.failed(activity, R.string.wallpaper_no_picker)
        }
    }

    DisposableEffect(Unit) {
        onDispose { WallpaperState.triedScrim = null }
    }

    GlassCard(Modifier.fillMaxWidth(), fill = Color.White.copy(alpha = 0.06f), shape = ListItemShape, clip = false) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassIcon(R.drawable.gl_ic_display2, 20.dp)
                GlassText(stringResource(R.string.title_wallpaper_section), GlassType.H3, maxLines = 1)
                val (badgeRes, tone) = when {
                    preset == WallpaperPreset.CUSTOM -> R.string.wallpaper_badge_photo to BadgeTone.Accent
                    preset.animated && motionEnabled && !WallpaperState.powerSave ->
                        R.string.wallpaper_badge_dynamic to BadgeTone.Ok
                    else -> R.string.wallpaper_badge_static to BadgeTone.Neutral
                }
                ChangingBadge(stringResource(badgeRes), tone)
            }

            // Live miniature preview with sample glass-free top title + pill so contrast reads immediately.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(if (compact) 136.dp else 156.dp)
                    .clip(PreviewShape)
                    .border(1.dp, Color.White.copy(alpha = 0.16f), PreviewShape),
            ) {
                WallpaperPreview(
                    preset = preset,
                    customImage = if (preset == WallpaperPreset.CUSTOM) customImage else null,
                    scrimPercent = scrimPercent,
                    modifier = Modifier.fillMaxSize(),
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    GlassText(
                        stringResource(R.string.wallpaper_preview_title),
                        GlassType.H2.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                    )
                    Box(
                        Modifier
                            .clip(GlassShapes.Pill)
                            .background(Color(0x881C1C20))
                            .border(0.75.dp, Color.White.copy(alpha = 0.22f), GlassShapes.Pill)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        GlassText(stringResource(R.string.wallpaper_preview_pill), GlassType.Cap.copy(fontSize = 11.5.sp), color = Color.White)
                    }
                }
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .clip(RoundedRectangle(12.dp))
                        .background(Color(0x701C1C20))
                        .border(0.75.dp, Color.White.copy(alpha = 0.18f), RoundedRectangle(12.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    GlassText(presetLabel(preset), GlassType.Small.copy(fontSize = 12.sp), color = Color.White.copy(alpha = 0.92f))
                }
            }

            // Preset selector row (wraps cleanly on compact/narrow screens).
            val items = listOf(
                WallpaperPreset.ECLIPSE,
                WallpaperPreset.AURORA,
                WallpaperPreset.NEBULA,
                WallpaperPreset.OBSIDIAN,
                WallpaperPreset.CUSTOM,
            )
            if (compact) {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items.forEach { item ->
                        PresetThumb(
                            item = item,
                            selected = preset == item,
                            hasCustom = hasCustom,
                            customImage = customImage,
                            scrimPercent = if (item == WallpaperPreset.CUSTOM) scrimPercent else 0,
                            modifier = Modifier.widthIn(min = 104.dp),
                        ) {
                            if (item == WallpaperPreset.CUSTOM && !hasCustom) launchPicker()
                            else WallpaperState.selectPreset(activity, item)
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items.forEach { item ->
                        PresetThumb(
                            item = item,
                            selected = preset == item,
                            hasCustom = hasCustom,
                            customImage = customImage,
                            scrimPercent = if (item == WallpaperPreset.CUSTOM) scrimPercent else 0,
                            modifier = Modifier.weight(1f),
                        ) {
                            if (item == WallpaperPreset.CUSTOM && !hasCustom) launchPicker()
                            else WallpaperState.selectPreset(activity, item)
                        }
                    }
                }
            }

            // Photo picker & reset actions.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassPill(
                    stringResource(R.string.wallpaper_pick_photo),
                    { if (!importing) launchPicker() },
                    tone = ButtonTone.Fill2,
                    busy = importing,
                )
                if (canReset) {
                    GlassPill(
                        stringResource(R.string.wallpaper_reset_default),
                        {
                            WallpaperState.resetToDefault(activity)
                            Notice.done(activity, R.string.wallpaper_reset_done)
                        },
                        tone = ButtonTone.Ghost,
                    )
                }
            }

            // Readability dimming slider (option A) for custom photos; motion toggle for built-in presets.
            if (preset == WallpaperPreset.CUSTOM && hasCustom) {
                ScrimSliderSection(activity, autoScrim, scrimOverride, scrimPercent)
            } else {
                MotionToggleSection(
                    activity = activity,
                    checked = motionEnabled,
                    enabled = preset.animated,
                )
            }
        }
    }
}

@Composable
private fun PresetThumb(
    item: WallpaperPreset,
    selected: Boolean,
    hasCustom: Boolean,
    customImage: androidx.compose.ui.graphics.ImageBitmap?,
    scrimPercent: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val name = presetLabel(item)
    val borderColor = if (selected) GlassColors.Accent else Color.White.copy(alpha = 0.14f)
    val borderWidth = if (selected) 2.dp else 1.dp
    Box(
        modifier
            .height(62.dp)
            .semantics { this.selected = selected }
            .pressable(onClick, role = Role.RadioButton, label = name, shape = ThumbShape)
            .clip(ThumbShape)
            .border(borderWidth, borderColor, ThumbShape),
    ) {
        if (item == WallpaperPreset.CUSTOM && !hasCustom) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center,
            ) {
                GlassText("+ $name", GlassType.Cap.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold), color = GlassColors.T2, maxLines = 1)
            }
        } else {
            WallpaperPreview(
                preset = item,
                customImage = if (item == WallpaperPreset.CUSTOM) customImage else null,
                scrimPercent = scrimPercent,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.45f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.65f),
                        )
                    ),
            )
            GlassText(
                name,
                GlassType.Cap.copy(fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp, vertical = 6.dp),
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MotionToggleSection(
    activity: ComponentActivity,
    checked: Boolean,
    enabled: Boolean,
) {
    val touch = rememberTouchBack()
    val title = stringResource(R.string.title_wallpaper_motion)
    val toggle: () -> Unit = {
        if (enabled) {
            val next = !checked
            touch.switched(next)
            WallpaperState.setMotionEnabled(activity, next)
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (enabled) Modifier.pressable(toggle, shape = SubSectionShape) else Modifier)
            .background(Color.White.copy(alpha = 0.05f), SubSectionShape)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .then(if (enabled) Modifier else Modifier.alpha(0.45f)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            GlassText(title, GlassType.Label, maxLines = 1)
            GlassText(stringResource(R.string.summary_wallpaper_motion), GlassType.Cap, color = GlassColors.T3)
        }
        GlassToggle(
            checked = checked,
            onChange = { next -> if (enabled) WallpaperState.setMotionEnabled(activity, next) },
            label = title,
            enabled = enabled,
        )
    }
}

@Composable
private fun ScrimSliderSection(
    activity: ComponentActivity,
    autoScrim: Int,
    scrimOverride: Int,
    scrimPercent: Int,
) {
    val isAuto = scrimOverride < 0
    var fraction by remember(scrimOverride, autoScrim) {
        mutableFloatStateOf((scrimPercent / WALLPAPER_MAX_SCRIM.toFloat()).coerceIn(0f, 1f))
    }
    var draggingValue by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(draggingValue) {
        val pending = draggingValue ?: return@LaunchedEffect
        delay(80)
        WallpaperState.setScrimOverride(activity, pending)
        WallpaperState.triedScrim = null
        draggingValue = null
    }

    val shownPct = draggingValue ?: scrimPercent
    Column(
        Modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = 0.05f), SubSectionShape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassText(stringResource(R.string.wallpaper_scrim_title), GlassType.Label, maxLines = 1)
            ChangingBadge(
                if (isAuto && draggingValue == null) stringResource(R.string.wallpaper_scrim_auto, shownPct)
                else stringResource(R.string.wallpaper_scrim_manual, shownPct),
                if (isAuto && draggingValue == null) BadgeTone.Ok else BadgeTone.Neutral,
            )
            Spacer(Modifier.weight(1f))
            if (!isAuto || draggingValue != null) {
                GlassPill(
                    stringResource(R.string.wallpaper_scrim_use_auto),
                    {
                        draggingValue = null
                        WallpaperState.triedScrim = null
                        WallpaperState.setScrimOverride(activity, -1)
                        fraction = (autoScrim / WALLPAPER_MAX_SCRIM.toFloat()).coerceIn(0f, 1f)
                    },
                    tone = ButtonTone.Ghost,
                )
            }
        }
        GlassSlider(
            value = fraction,
            onChange = { raw ->
                fraction = raw.coerceIn(0f, 1f)
                val snapped = ((fraction * WALLPAPER_MAX_SCRIM) / 2f).roundToInt() * 2
                WallpaperState.triedScrim = snapped
                draggingValue = snapped
            },
            rest = (autoScrim / WALLPAPER_MAX_SCRIM.toFloat()).coerceIn(0f, 1f),
        )
        GlassText(stringResource(R.string.wallpaper_scrim_hint), GlassType.Cap, color = GlassColors.T3)
    }
}

@Composable
private fun presetLabel(preset: WallpaperPreset): String = stringResource(
    when (preset) {
        WallpaperPreset.ECLIPSE -> R.string.wallpaper_preset_eclipse
        WallpaperPreset.AURORA -> R.string.wallpaper_preset_aurora
        WallpaperPreset.NEBULA -> R.string.wallpaper_preset_nebula
        WallpaperPreset.OBSIDIAN -> R.string.wallpaper_preset_obsidian
        WallpaperPreset.CUSTOM -> R.string.wallpaper_preset_custom
    }
)
