package com.limelight.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * No round corners: a straight side with an arc put to it. Everything in Dalbit is a squircle, capsules too (user, 2026-12-26). This
 * reads the sources, so a new one fails here before anybody has to see it on a screen.
 *
 * If it fails: draw it with `squircle`, `SquirclePath` or `SquircleDrawable` (views and XML) or a shape of `GlassShapes` (Compose).
 * docs/ui/글래스-규칙.md 7 tells which. Only if it is a circle, a drawing in an icon, a bar of a chart, no more than 4dp, or can never be
 * seen, it goes into [KnownOnes], with the reason.
 */
class RoundCornersTest {
    private class Known(val file: String, val what: String, val times: Int, val why: String)
    private class Found(val file: String, val line: Int, val text: String)

    @Test fun `there are no round corners but the known ones`() {
        val unknown = found.filter { f -> KnownOnes.none { it.file == f.file.substringAfterLast('/') && it.what in f.text } }
        assertEquals("보통 둥근 모서리다. 스퀴클로 바꾼다(docs/ui/글래스-규칙.md 7절)", "", unknown.joinToString("\n") { "${it.file}:${it.line} ${it.text}" })
    }

    /** So that another one cannot hide behind a known one, and none stays in the list after it is gone. */
    @Test fun `the known ones are as many as the list says`() {
        val wrong = KnownOnes.mapNotNull { e ->
            val times = found.count { it.file.substringAfterLast('/') == e.file && e.what in it.text }
            if (times == e.times) null else "${e.file} \"${e.what}\": ${e.times} → $times (${e.why})"
        }
        assertEquals("예외 목록의 수가 다르다", "", wrong.joinToString("\n"))
    }

    /** One that can get wider is a capsule with round ends: that is `GlassShapes.Pill`. */
    @Test fun `a circle has a size of its own`() {
        val loose = sources("kt").flatMap { file ->
            val lines = code(file).lines()
            lines.indices.filter { i ->
                Regex("""\bCircleShape\b""") in lines[i] && !lines[i].startsWith("import ") &&
                    (maxOf(0, i - 6)..i).none { Regex("""\.size\(""") in lines[it] }
            }.map { "${file.path}:${it + 1} ${lines[it].trim()}" }
        }
        assertEquals("늘어나면 GlassShapes.Pill을 쓴다", "", loose.joinToString("\n"))
    }

    private companion object {
        val KnownOnes = listOf(
            // Circles
            Known("Squircle.kt", "path.addRoundRect(", 1, "a circle, which the GPU knows without a mask"),
            Known("GlassEdge.kt", "canvas.drawRoundRect(middle", 1, "the rim of a circle; all else has a squircle"),
            // Never to be seen as an edge
            Known("Squircle.kt", "setRoundRect(at", 1, "the shadow of a view up to Android 9, where an outline that is not convex cannot be given"),
            Known("GlassEdge.kt", "drawContext.canvas.drawRoundRect(out", 1, "a shadow: all blur"),
            Known("PillLens.kt", "canvas.drawRoundRect(", 2, "a shadow, all blur, and what is cut out of it under the lens"),
            Known("GlassTheme.kt", "val Cut = Capsule(RoundedCornerStyle.Circular)", 1, "only cuts text off, outside the edge of the glass"),
            Known("MenuGlass.kt", "Outline.Rounded(RoundRect(at, CornerRadius(r)))", 1, "only cuts text off, outside the edge of the glass"),
            // Takes along what the library gives for a circle
            Known("WindowGlass.kt", "Outline.Rounded(outline.roundRect.translate(", 1, "moves the circle that the library made"),
            // Drawings
            Known("CrownSurfaceRenderer.kt", "iconPaint", 13, "icons on the game buttons"),
            Known("Battery.kt", "drawRoundRect(", 5, "the battery icon"),
            Known("DalbitLoaderView.kt", "canvas.drawRoundRect(scratch", 2, "the pixels of the logo"),
            Known("PerfOverlayView.kt", "path.addRoundRect(", 1, "the bars of the chart"),
            Known("WheelPad.kt", "path.arcTo(", 2, "a piece of a ring"),
            // No more than 4dp: .16 pixels of difference on a tablet
            Known("Element.kt", "canvas.drawRoundRect(rect, 4f * density", 1, "4dp, the frame of the chosen button"),
            Known("CrownThumbnailView.kt", "canvas.drawRoundRect(", 2, "3dp and 4dp, in place of a picture"),
            Known("GlassComponents.kt", "CornerRadius(4.dp.toPx())", 1, "4dp, behind a word that was searched for"),
            Known("GlassComponents.kt", "drawRoundRect(", 1, "the same"),
            Known("pref_seekbar_track.xml", "@dimen/corner_radius_extra_small", 3, "4dp"),
            Known("keyboard_opacity_preset_bg.xml", "@dimen/keyboard_popover_item_radius", 2, "1dp"),
            // The old list of apps, which no screen shows any more
            Known("app_grid_item.xml", "app:cardCornerRadius", 1, "never on a screen"),
            Known("app_grid_item_small.xml", "app:cardCornerRadius", 1, "never on a screen"),
        )

        val InCode = Regex(
            """drawRoundRect|addRoundRect|setRoundRect|\bRoundRect\(|\bRoundRectShape\b|\bCornerRadius\(|RoundedCornerShape|\bRoundedCornerStyle\.Circular\b""" +
                """|\bOutline\.Rounded\(|\bCornerPathEffect\b|\bShapeAppearanceModel\b|\bsetCornerRadi(us|i)\b|(?<!\()(?<!va[lr] )\bcornerRadi(us|i)\s*=(?!=)""" +
                """|\barcTo\(|\bquad(ratic)?(Bezier)?To\(|\brQuadTo\("""
        )
        val InXml = Regex("""<corners\b|\b\w*[cC]ornerRadius\b|\bshapeAppearance\w*""")

        val src = listOf("src", "app/src").map(::File).first { File(it, "main/java").isDirectory }

        /** Of all that can end up in the app. */
        fun sources(vararg kinds: String) = src.listFiles()!!.filter { it.isDirectory && it.name != "test" && it.name != "androidTest" }
            .flatMap { root -> root.walkTopDown().filter { it.isFile && it.extension in kinds } }

        /** Without what is written about it, on the same lines. */
        fun code(file: File): String {
            val comment = if (file.extension == "xml") Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
            // A string is looked at first: there can be an address in it
            else Regex("\"(?:\\\\.|[^\"\\\\\n])*\"|//[^\n]*|/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL)
            return comment.replace(file.readText()) { m -> if (m.value.startsWith("\"")) m.value else m.value.filter { it == '\n' } }
        }

        val found by lazy {
            sources("kt", "java", "xml").flatMap { file ->
                val pattern = if (file.extension == "xml") InXml else InCode
                code(file).lines().withIndex().filter { (_, l) -> !l.startsWith("import ") && pattern in l }
                    .map { (i, l) -> Found(file.invariantSeparatorsPath, i + 1, l.trim()) }
            }
        }
    }
}
