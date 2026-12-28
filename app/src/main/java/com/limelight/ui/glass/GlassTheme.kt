package com.limelight.ui.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle

/**
 * Design values of the liquid glass redesign, one for one with the prototype kit
 * (ui-prototype/build/base.css). Backgrounds stay neutral grey; colour is only for emphasis and status.
 */
object GlassColors {
    val Accent = Color(0xFF0A84FF)
    val Accent2 = Color(0xFF64AFFF)
    val Ok = Color(0xFF30D158)
    val Warn = Color(0xFFFF9F0A)
    val Danger = Color(0xFFFF453A)
    val DangerText = Color(0xFFFF8A84)
    val WarnText = Color(0xFFFFC46B)
    val OkText = Color(0xFF6BE08A)
    val AccentText = Color(0xFF9FD0FF)
    val Teal = Color(0xFF40C8E0)
    val TealText = Color(0xFF7FDDEB)

    val T1 = Color.White
    val T2 = Color.White.copy(alpha = 0.74f)
    val T3 = Color.White.copy(alpha = 0.60f)
    val Line = Color.White.copy(alpha = 0.14f)

    /** The app's ground behind wallpapers. */
    val Ground = Color(0xFF0B0B0C)
    val Fill = Color.White.copy(alpha = 0.07f)
    val Fill2 = Color.White.copy(alpha = 0.12f)
    /** Under an item dragged over others, which must not show through. */
    val Lifted = Color(0xFF252529)

    /** Glass surface fills (over the blurred backdrop). */
    val GlassPlain = Color.White.copy(alpha = 0.10f)
    val GlassPanel = Color(0x5C1C1C1E)
    val GlassStrong = Color(0x85242426)

    /** In-stream tint (no blur: the video can't be sampled). */
    val Tint = Color(0xD11E1E1E)
}

object GlassType {
    /** Korean breaks between words, not inside them (from Android 13), as in the windows over the stream. */
    private val Words = TextStyle(lineBreak = LineBreak(LineBreak.Strategy.Simple, LineBreak.Strictness.Default, LineBreak.WordBreak.Phrase))

    val H1 = Words.copy(fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp, color = GlassColors.T1)
    val H2 = Words.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GlassColors.T1)
    val H3 = Words.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = GlassColors.T1)
    val Body = Words.copy(fontSize = 15.sp, lineHeight = 22.5.sp, color = GlassColors.T2)
    val Label = Words.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = GlassColors.T1)
    val Row = Words.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium, color = GlassColors.T1)
    val Small = Words.copy(fontSize = 13.sp, color = GlassColors.T3)
    val Cap = Words.copy(fontSize = 12.sp, color = GlassColors.T3)
    val Sect = Words.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.66f))
}

/**
 * The concentric corner of something [gap] inside this one: outer radius - gap, never below 0.
 * The shape itself stops at half the shorter side, so a low row ends up fully round.
 */
fun RoundedRectangle.inner(gap: Dp): RoundedRectangle =
    RoundedRectangle((cornerRadius - gap).coerceAtLeast(0.dp), style)

/** [shape] with [gap] around it, for what is drawn inside the bounds of something larger. */
internal class InsetShape(private val gap: Dp, private val shape: Shape) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val d = with(density) { gap.toPx() }
        val inside = Size((size.width - 2 * d).coerceAtLeast(0f), (size.height - 2 * d).coerceAtLeast(0f))
        return Outline.Generic(Path().apply {
            addOutline(shape.createOutline(inside, layoutDirection, density))
            translate(Offset(d, d))
        })
    }
}

/** Squircle (continuous) corners for everything, capsules too. What is as wide as high is a circle. */
object GlassShapes {
    val Pill = Capsule(RoundedCornerStyle.Continuous)

    /**
     * Never to be seen: only for what cuts text off inside glass that something else draws. A round end is a little outside a
     * continuous one, and the GPU cuts along it without a mask while it changes its size.
     */
    internal val Cut = Capsule(RoundedCornerStyle.Circular)
    val Field = RoundedRectangle(18.dp)
    val Row = RoundedRectangle(22.dp)
    val Tile = RoundedRectangle(24.dp)
    val Card = RoundedRectangle(26.dp)
    val Panel = RoundedRectangle(36.dp)
    val Menu = RoundedRectangle(38.dp)
    val Dialog = RoundedRectangle(44.dp)

    /** Padding of a menu; its rows are concentric with it. */
    val MenuInset = 8.dp
    val MenuItem = Menu.inner(MenuInset)

    /** Default padding of a dialog card. */
    val DialogInset = 26.dp

    /** A highlight capsule sits this far inside its outer capsule (checked against iOS). */
    val CapsuleInset = 4.dp
}

/**
 * For text in a bar whose height is fixed: it grows with the system's text size, but only up to [most] times.
 * Rows, buttons and dialogs do not need this, they grow along.
 */
@Composable
internal fun LimitTextScale(most: Float = BarTextScale, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides if (density.fontScale <= most) density else Density(density.density, most), content = content,
    )
}

/** The largest at which 13sp fits the 28dp of the status line and 15sp the 44dp of a capsule. */
internal const val BarTextScale = 1.4f

/** The backdrop glass surfaces sample: set by [GlassScreen] around the screen's wallpaper. */
val LocalGlassBackdrop = staticCompositionLocalOf<Backdrop?> { null }

@Composable
internal fun ProvideGlassBackdrop(backdrop: Backdrop, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop, content = content)
}
