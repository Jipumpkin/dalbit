// No reference: Kyant's catalog has no such setting. The look is the prototype ui-prototype/clarity ("칠과 흐림을 함께"), after Apple's of 2026.
package com.limelight.ui.glass

import android.app.UiModeManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.util.lerp
import androidx.preference.PreferenceManager
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * How clear the glass and the tints of the whole app are: the setting [PREF], and Android's own one for more contrast. Every fill,
 * blur and rim of glass goes through here on its way to being drawn. In the middle ([DEFAULT]) all of it is exactly as the kit has it.
 *
 * What is drawn has to read these while it draws: then it is drawn anew when they change, and only then.
 */
object GlassLook {
    /** 0: painted, 100: as clear as white text over it allows. Only in the main settings: it belongs to the device. */
    const val PREF = "seekbar_glass_clarity"
    const val DEFAULT = 50

    private var stored by mutableIntStateOf(DEFAULT)
    /** What a finger on the slider tries out. It is not stored, and null when there is none. */
    var tried: Int? by mutableStateOf(null)
    /** How much more contrast Android asks for, up to 1. Rims get wide and bright, and glass nearly black. */
    var bold by mutableFloatStateOf(0f)
        private set

    /** From -1, painted, over 0, the kit's, to 1. More contrast paints it whatever the setting says. */
    private val goal: Float get() = lerp(((tried ?: stored) - DEFAULT) / DEFAULT.toFloat(), -1f, bold)
    /** On its way there. */
    var clear by mutableFloatStateOf(0f)
        private set

    /** How far it is on the way to being painted. */
    private val painted: Float get() = (-clear).coerceIn(0f, 1f)
    /** Steeper curve on the 0% side so reducing clarity feels noticeably heavier and more opaque. */
    private val weight: Float get() = painted.pow(0.75f)

    /** Kept: the settings hold it weakly. */
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key -> if (key == null || key == PREF) read(prefs) }

    @JvmStatic
    fun start(context: Context) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        read(prefs)
        prefs.registerOnSharedPreferenceChangeListener(listener)
        if (Build.VERSION.SDK_INT >= 34) context.getSystemService(UiModeManager::class.java)?.let { ui ->
            bold = ui.contrast.coerceIn(0f, 1f)
            ui.addContrastChangeListener(context.mainExecutor) { bold = it.coerceIn(0f, 1f) }
        }
        clear = goal
    }

    private fun read(prefs: SharedPreferences) {
        stored = prefs.getInt(PREF, DEFAULT).coerceIn(0, 100)
    }

    /** Goes to what is asked for. In every [GlassScreen]: the stream has none, and takes what there is when it begins. */
    @Composable
    internal fun Follow() {
        val to = goal
        LaunchedEffect(to) { if (clear != to) animate(clear, to, animationSpec = QuickSpring) { now, _ -> clear = now } }
        // The screen below was stopped all the while, and would not notice that this one left on the way
        DisposableEffect(Unit) { onDispose { clear = goal } }
    }

    @VisibleForTesting
    internal fun set(clear: Float, bold: Float = 0f) {
        this.clear = clear
        this.bold = bold
    }

    // ---- glass ----

    /**
     * A [fill] over what is behind the glass. Painted it is [solid].
     * @param thinner how much of it goes at the clearest
     */
    fun paint(fill: Color, solid: Color, thinner: Float = 0.5f): Color {
        val clear = clear
        return when {
            clear == 0f -> fill
            clear > 0f -> fill.copy(alpha = fill.alpha * (1f - thinner * clear))
            else -> mixed(fill, bold(solid), weight)
        }
    }

    /**
     * The colour of a coloured button. Tinted buttons use a narrower clarity range (`thinner = 0.14f`)
     * so they stay bright across transparency settings, while a faint one stays faint (its text has the same colour).
     */
    fun dye(tint: Color, alpha: Float): Color {
        val fill = tint.copy(alpha = alpha)
        if (clear >= 0f) return paint(fill, fill, thinner = 0.14f)
        val solid = if (alpha >= 0.5f) lerp(tint, Color.Black, 0.25f * bold) else fill.compositeOver(bold(GlassKind.Plain.solid))
        return mixed(fill, solid, weight)
    }

    /** Where there is no blur. Glass that is not opaque there has a plain wallpaper behind it, and [thins] if nothing else can be there. */
    fun flat(fallback: Color, solid: Color, thins: Boolean): Color = when {
        clear < 0f -> paint(fallback, solid)
        thins -> paint(fallback, fallback, thinner = 0.38f)
        else -> fallback
    }

    /** A blur of [dp], of which [thinner] goes at the clearest. What is painted over needs none. */
    fun haze(dp: Float, thinner: Float = 0.78f): Float {
        val clear = clear
        return if (clear <= -1f) 0f else if (clear < 0f) dp * (1f - clear) else dp * (1f - thinner * clear)
    }

    /** How dark glass makes what is behind it. With less of a fill over it that has to do more for the text (as Apple's clear glass). */
    fun dim(dark: Float, clearest: Float): Float = lerp(dark, clearest, clear.coerceIn(0f, 1f))

    /** The colour of text that what is behind the glass comes close to as that gets clearer. */
    fun ink(color: Color, clearest: Color): Color = lerp(color, clearest, clear.coerceIn(0f, 1f))

    /** The share of a sharper picture in a blurred one ([MenuMix]). */
    fun share(share: Float, clearest: Float): Float =
        if (clear >= 0f) lerp(share, clearest, clear.coerceAtMost(1f)) else share * (1f - 2f * painted).coerceAtLeast(0f)

    /** Glass that is painted for more contrast is nearly black, or white under black text. */
    private fun bold(solid: Color) = lerp(solid, if (solid.luminance() > 0.5f) Color.White else NearBlack, bold)

    private val NearBlack = Color(0xFF0C0C0D)

    // ---- the tints over the stream, which are not blurred ----

    /** What there is of a [fill] over the picture. An opaque one stays so. At the clearest the dock leaves white text 4.5:1 over white. */
    @JvmStatic
    fun tint(fill: Int): Int {
        val a = (fill ushr 24) / 255f
        val clear = clear
        if (clear == 0f && bold == 0f) return fill
        val alpha = if (clear > 0f) a.pow(1f + 0.48f * clear) else lerp(a, 1f, weight)
        return (alpha * 255).roundToInt() shl 24 or (fill and 0xFFFFFF)
    }

    /** How much there is of a gradient along an edge of the stream, which has text on it. */
    fun shade(alpha: Float): Float = (alpha * if (clear > 0f) 1f - 0.35f * clear else 1f + 0.25f * painted).coerceAtMost(1f)

    /** The line around something without blur, and its width in dp. */
    fun line(color: Color): Color = lerp(color, Color.White.copy(alpha = 0.85f), bold)
    fun lineWide(dp: Float): Float = lerp(dp, 1.5f, bold)
}

/** From [a] to [b], mixed as they are seen: a see-through colour counts as much as there is of it. */
internal fun mixed(a: Color, b: Color, t: Float): Color {
    val alpha = lerp(a.alpha, b.alpha, t)
    if (alpha <= 0f) return b.copy(alpha = 0f)
    fun mix(x: Float, y: Float) = (lerp(x * a.alpha, y * b.alpha, t) / alpha).coerceIn(0f, 1f)
    return Color(mix(a.red, b.red), mix(a.green, b.green), mix(a.blue, b.blue), alpha)
}
