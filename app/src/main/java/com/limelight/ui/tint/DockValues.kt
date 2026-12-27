// The numbers of the prototype ui-prototype/squircle, which the user chose ("새 추천", 2026-12-26). Where they come from: docs/ui/애플-글래스-분석.md, 4.9.
package com.limelight.ui.tint

import androidx.annotation.VisibleForTesting
import com.limelight.ui.glass.GlassLook
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * How the glass of the menus and notices over the stream looks from Android 13 on. All of it is here, with the names and in the units of the line "코드 값" that the
 * prototype copies: a number from there goes in as it is. What that has and is not here (mirror, fringe, inner, spread) was chosen to be 0
 * and is not built; clear is the setting [GlassLook.PREF].
 *
 * On a device one can try others without a build, until the app ends:
 * `am start -n <package>/com.limelight.PcView --es dalbit_debug_dock bend=40,shine=55` (or `off`, or `best` for these).
 */
internal object DockValues {
    /** The switch: without it the glass is as before, dimmed evenly and with the rim of the buttons, and the stream is not copied twice as sharp for it. */
    private const val ON = true

    private val best = mapOf(
        // The line of light at the edge: in dp how far in it is half as bright, in % how bright it is above and below, and at the sides
        "rim" to 1f, "shine" to 70f, "side" to 20f,
        // % of the colour behind it that the line takes on, and how much of the line there is over the black beside the stream
        "tint" to 40f, "band" to 100f,
        // How far in the picture is bent, and how far that reaches for it at the edge, in dp. In small pieces both are less
        "depth" to 21f, "bend" to 34f,
        // % of a sharper picture in what is bent
        "clarity" to 30f,
        // % of the paint that keeps the colours and darkens what is bright, instead of an even one. For the pane; pills keep theirs
        "fill" to 100f,
        // % of the rim that the buttons have
        "edge" to 0f,
    )
    private val off = mapOf("shine" to 0f, "bend" to 0f, "fill" to 0f, "edge" to 100f)
    private var now = if (ON) best else best + off

    val rim get() = now.getValue("rim")
    val shine get() = now.getValue("shine") / 100
    val side get() = now.getValue("side") / 100
    val tint get() = now.getValue("tint") / 100
    val band get() = now.getValue("band") / 100
    val depth get() = now.getValue("depth")
    val bend get() = now.getValue("bend")
    val clarity get() = now.getValue("clarity") / 100
    val fill get() = now.getValue("fill") / 100
    val edge get() = now.getValue("edge") / 100

    /** Whether the sharper picture is used at all. */
    val fine get() = bend > 0f && depth > 0f && clarity > 0f

    /** For adb and tests. Those not in [text] are as chosen. */
    fun set(text: String) {
        now = when (text) {
            "best" -> best
            "off" -> best + off
            else -> best + text.split(',').mapNotNull { one ->
                val (name, value) = one.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
                value.trim().toFloatOrNull()?.takeIf { name.trim() in best }?.let { name.trim() to it }
            }
        }
    }

    /**
     * The paint that keeps the colours: a picture as bright as y becomes slope * y / (1 + (slope / top - 1) * y) bright, so white is [top], and
     * the darker it is the more there is of the grey [floor]. White words can be read on all of it, and nothing dark gets lighter than
     * under the even paint. Painted (below 0 of [GlassLook.clear]) it turns into that one colour, as all glass does.
     * [deep]: for fainter and smaller words, and those on a card, which is lighter (ui-prototype/t1).
     */
    class Tone(clear: Float, deep: Boolean = false) {
        private val up = clear.coerceIn(0f, 1f)
        val slope = if (deep) 0.44f + (0.47f - 0.44f) * up else 0.50f + (0.54f - 0.50f) * up
        val top = if (deep) 0.29f + (0.31f - 0.29f) * up else 0.38f + (0.43f - 0.38f) * up
        val floor = 0.026f + (0.008f - 0.026f) * up
        val painted = (-clear).coerceIn(0f, 1f)

        /** What the shader makes of a colour. */
        @VisibleForTesting
        fun of(r: Float, g: Float, b: Float): FloatArray {
            val y = sqrt(0.2126f * r * r + 0.7152f * g * g + 0.0722f * b * b)
            val t = slope * y / (1 + (slope / top - 1) * y)
            return floatArrayOf(r, g, b).also {
                for (i in it.indices) it[i] = min(1f, it[i] * t / y.coerceAtLeast(1e-4f) + floor * (1 - t / top)) * (1 - painted) + SOLID * painted
            }
        }
    }

    /** The grey it is painted with: that of the menu without a picture. */
    const val SOLID = 30 / 255f

    /** How bright the line is this far in, of 1 at the edge. */
    @VisibleForTesting
    fun line(dp: Float): Float {
        val t = dp / rim
        val s = ((t - 1.2f) / (2.2f - 1.2f)).coerceIn(0f, 1f)
        return 2f.pow(-t.pow(1.4f)) * (1 - s * s * (3 - 2 * s))
    }
}
