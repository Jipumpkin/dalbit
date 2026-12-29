// No reference: nothing in Kyant's catalog or DELOS-STREAM joins buttons that touch. This is the GROUP shader of ui-prototype/press
// (make.py), which the user approved on 2026-12-28; how near two get before they join is measured from a recording of iOS 26
// (docs/ui/애플-글래스-분석.md 3.7). The lens, the light and the rim are those of the DropShader in DropGlass.kt.
package com.limelight.ui.glass

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.RuntimeShader
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.runtimeShaderEffect
import com.kyant.backdrop.effects.vibrancy
import com.limelight.ui.glass.liquid.GlassShadow
import com.limelight.ui.glass.liquid.InteractiveHighlight
import com.limelight.ui.glass.liquid.LocalPressSwell
import com.limelight.ui.glass.liquid.PressFeel
import com.limelight.ui.glass.liquid.PressMove
import com.limelight.ui.glass.liquid.RimLook
import com.limelight.ui.glass.liquid.SharedOutlines
import com.limelight.ui.glass.liquid.UISensor
import com.limelight.ui.glass.liquid.pressMove
import com.limelight.ui.glass.liquid.rememberGlassShadow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** From how near two buttons begin to join (user, 2026-12-28). */
private val Near = 7.dp
/** As many as one shader draws. With more each keeps its own glass. */
private const val Most = 4
/** The glass is on an element larger than the buttons by this much on all sides. */
private val Around = 40.dp

/** One button of a [GlassJoin]. */
internal class Joined(val press: InteractiveHighlight, private val menu: PopupButton?) {
    /** Where it is in the group, as it was laid out. */
    var at by mutableStateOf(Rect.Zero)
    /** The menu it has turned into draws it. */
    val out: Boolean get() = menu?.menu?.visible == true
}

/** What one of them looks like just now. [finger]: where that is on it, from its corner. */
internal class JoinedLook(val at: Rect, val move: PressMove, val finger: Offset = Offset.Zero, val light: Float = 0f, val hover: Float = 0f)

private fun Density.look(one: Joined) =
    JoinedLook(one.at, pressMove(one.press, one.at.size), one.press.finger(one.at.size), one.press.light, one.press.hover)

/**
 * Plain glass buttons side by side. While one of them is pressed the glass of all is one surface, and where two are close they join. The
 * rest of the time each draws its own.
 */
@Stable
internal class GlassJoin {
    val all = mutableStateListOf<Joined>()
    var here: LayoutCoordinates? = null
    /** Something hides one of them. */
    var off: () -> Boolean = { false }
    /** From left to right. */
    val row: List<Joined> get() = all.sortedBy { it.at.left }
    /** How far they may join. They do not at rest, however close they are. */
    val near: Float get() = ((all.maxOfOrNull { if (it.out) 0f else it.press.pressProgress } ?: 0f) * 3f).coerceIn(0f, 1f)
    /** This draws them all. Read while drawing. */
    val on: Boolean get() = all.size in 2..Most && !off() && all.any { !it.out && it.press.busy }

    /** On the outside of a button. */
    @Composable
    fun place(press: InteractiveHighlight, menu: PopupButton?): Modifier {
        val joined = remember(press, menu) { Joined(press, menu) }
        DisposableEffect(this, joined) {
            all += joined
            press.elsewhere = { on }
            onDispose {
                all -= joined
                press.elsewhere = { false }
            }
        }
        return remember(joined) {
            Modifier.onPlaced { at -> here?.takeIf { it.isAttached }?.let { joined.at = it.localBoundingBoxOf(at, clipBounds = false) } }
        }
    }
}

internal val LocalGlassJoin = staticCompositionLocalOf<GlassJoin?> { null }

/** A row of buttons that join when one is pressed. [off]: while this is true they do not, for one of them is hidden. */
@Composable
internal fun JoinedRow(modifier: Modifier = Modifier, gap: Dp = 12.dp, off: () -> Boolean = { false }, content: @Composable RowScope.() -> Unit) {
    val hidden by rememberUpdatedState(off)
    val join = remember { GlassJoin().also { it.off = { hidden() } } }
    val joins = GlassSupport.shader && LocalGlassBackdrop.current != null && !LocalOnGlass.current
    Box(modifier.onPlaced { join.here = it }) {
        if (joins) Box(
            Modifier
                .matchParentSize()
                .layout { it, limits ->
                    val out = Around.roundToPx()
                    val glass = it.measure(Constraints.fixed(limits.maxWidth + out * 2, limits.maxHeight + out * 2))
                    layout(limits.maxWidth, limits.maxHeight) { glass.place(-out, -out) }
                }
                .joinedGlass(join),
        )
        CompositionLocalProvider(LocalGlassJoin provides join.takeIf { joins }, LocalPressSwell provides PressFeel.beside(gap)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap), content = content)
        }
    }
}

@Composable
private fun Modifier.joinedGlass(join: GlassJoin): Modifier {
    val backdrop = LocalGlassBackdrop.current!!
    val light = LocalGlassLight.current
    val shadows = List(Most) { rememberGlassShadow(GlassShapes.Pill, Whole, lined = false) }
    // Each lies on the glass before it as well, until the two join
    val apart = remember(join) { { 1f - join.near } }
    val over = List(Most) { rememberGlassShadow(GlassShapes.Pill, apart, lined = false) }
    // Made anew only when something in it changes: the library draws a surface again for every new modifier
    return then(
        remember(backdrop, light, join) {
            Modifier
                .drawWithContent {
                    if (!join.on) return@drawWithContent
                    drawContent()
                    if (join.near < 1f) shadowsOver(join, over)
                }
                .drawBehind { shadows(join, shadows) }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { RectangleShape },
                    effects = {
                        // At rest nothing here follows the light
                        if (!join.on) return@drawBackdrop
                        vibrancy()
                        blur(GlassKind.Plain.haze.dp.toPx())
                        // The edge of the picture is far outside the glass
                        padding = 0f
                        joinEffect(join, light)
                    },
                    highlight = null,
                    shadow = null,
                    onDrawSurface = {
                        // An effect that only gets new numbers does not ask for a frame
                        for (one in join.all) { one.at; one.out; one.press.busy; pressMove(one.press, one.at.size) }
                        light?.gravityAngle
                        watchLook()
                    },
                )
        },
    )
}

private val Whole = { 1f }

private fun DrawScope.shadows(join: GlassJoin, shadows: List<GlassShadow>) = join.row.forEachIndexed { i, one ->
    if (!one.out) pressed(one) { shadows[i].under(this) }
}

/** What each button darkens of those before it, as when each draws its own glass. */
private fun DrawScope.shadowsOver(join: GlassJoin, shadows: List<GlassShadow>) {
    val before = Path()
    join.row.forEachIndexed { i, one ->
        if (one.out) return@forEachIndexed
        if (!before.isEmpty) clipPath(before) { pressed(one) { shadows[i].under(this) } }
        val at = one.at.translate(corner())
        val move = pressMove(one.press, at.size)
        val half = Offset(at.width * move.scaleX, at.height * move.scaleY) / 2f
        val middle = at.center + Offset(move.x, move.y)
        before.addPath(SharedOutlines.path(GlassShapes.Pill, at.size, layoutDirection, this).let { outline ->
            Path().apply {
                addPath(outline)
                transform(Matrix().apply { translate(middle.x - half.x, middle.y - half.y); scale(move.scaleX, move.scaleY) })
            }
        })
    }
}

/** Where the group begins on the element of its glass. */
private fun Density.corner() = Around.roundToPx().toFloat().let { Offset(it, it) }

private inline fun DrawScope.pressed(one: Joined, block: DrawScope.() -> Unit) {
    val at = one.at.translate(corner())
    val move = pressMove(one.press, at.size)
    inset(at.left, at.top, size.width - at.right, size.height - at.bottom) {
        translate(move.x, move.y) { scale(move.scaleX, move.scaleY) { block() } }
    }
}

private fun BackdropEffectScope.joinEffect(join: GlassJoin, light: UISensor?) = runtimeShaderEffect("Join", JoinShader, "content") {
    show(join.row.filter { !it.out }.map { look(it) }, join.near, light?.gravityAngle ?: 45f, this@joinEffect)
}

/** @param near how far they may join, from 0 to 1. @param light where it comes from, in degrees */
internal fun RuntimeShader.show(all: List<JoinedLook>, near: Float, light: Float, density: Density) = with(density) {
    val at = FloatArray(Most * 4)
    val curve = FloatArray(Most * 4)
    val press = FloatArray(Most * 4) { if (it % 4 < 2) 0f else 1f }
    val finger = FloatArray(Most * 4)
    all.forEachIndexed { i, one ->
        val size = one.at.size
        val middle = one.at.center + corner()
        val move = one.move
        val shape = SquircleCurve(size.width, size.height, size.minDimension / 2f)
        val touch = one.finger - Offset(size.width, size.height) / 2f
        fun FloatArray.put(a: Float, b: Float, c: Float, d: Float) { this[i * 4] = a; this[i * 4 + 1] = b; this[i * 4 + 2] = c; this[i * 4 + 3] = d }
        at.put(middle.x, middle.y, size.width / 2f, size.height / 2f)
        curve.put(shape.reachX, shape.reachY, shape.power, HoverFeel.Light * one.hover)
        press.put(move.x, move.y, move.scaleX, move.scaleY)
        finger.put(touch.x, touch.y, maxOf(1f, PressFeel.Reach * size.minDimension), one.light)
    }
    setFloatUniform("count", all.size.toFloat())
    setFloatUniform("at", at)
    setFloatUniform("curve", curve)
    setFloatUniform("press", press)
    setFloatUniform("finger", finger)
    // Three times that, for the curve that joins them is flat at its ends
    setFloatUniform("neck", 3 * Near.toPx() * near)
    setFloatUniform("glow", PressFeel.Glow, PressFeel.Finger)
    setFloatUniform("lens", GlassKind.Plain.lensHeightDp.dp.toPx(), GlassKind.Plain.lensAmountDp.dp.toPx())
    setColorUniform("fill", GlassKind.Plain.paint)
    val angle = light * (PI / 180f).toFloat()
    setFloatUniform("light", cos(angle), sin(angle), GlassLook.bold)
    setFloatUniform("line", RimLook.lightWide(density), RimLook.light, RimLook.InnerWide.toPx(), RimLook.Inner)
    setFloatUniform("dark", RimLook.DarkWide.toPx(), RimLook.Dark)
}

/**
 * For each button, `at`: its middle and half its size; `curve`: a [SquircleCurve] and the light of a mouse pointer; `press`: how far it
 * has moved and how much larger it is; `finger`: where that is from its middle, how far its light reaches and how much there is. The light
 * ends where the button does: what joins it to the next one stays dark.
 */
internal const val JoinShader = SquircleShader + """
uniform shader content;
uniform float count;
uniform float4 at[4];
uniform float4 curve[4];
uniform float4 press[4];
uniform float4 finger[4];
uniform float neck;
uniform float2 glow;
uniform float2 lens;
layout(color) uniform half4 fill;
uniform float3 light;
uniform float4 line;
uniform float2 dark;

half4 main(float2 coord) {
    float outside = 1e4;
    // The slope of that, and which way the glass bends
    float2 rim = float2(0.0);
    float2 to = float2(0.0);
    float lit = 0.0;
    for (int i = 0; i < 4; i++) {
        if (float(i) < count) {
            float2 p = (coord - at[i].xy - press[i].xy) / press[i].zw;
            float3 edge = edgeOfSquircle(abs(p) - at[i].zw, curve[i].xyz);
            float2 n = float2(p.x < 0.0 ? -edge.x : edge.x, p.y < 0.0 ? -edge.y : edge.y) / press[i].zw;
            float l = length(n);
            float d = edge.z / l;
            n /= l;
            float shine = curve[i].w;
            if (finger[i].w > 0.0) shine += finger[i].w * (glow.x + glow.y * (1.0 - smoothstep(0.0, finger[i].z, distance(p, finger[i].xy))));
            lit = max(lit, shine * clamp(0.5 - d, 0.0, 1.0));
            float t = neck > 0.0 ? max(neck - abs(outside - d), 0.0) / neck : 0.0;
            float mine = d < outside ? 1.0 - 0.5 * t * t : 0.5 * t * t;
            rim = mix(rim, n, mine);
            to = mix(to, n + p / (length(p) + 1e-4), mine);
            outside = min(outside, d) - t * t * t * neck / 6.0;
        }
    }
    // Between two of them it gets deeper more slowly than it gets further
    float slope = length(rim);
    outside /= clamp(slope, 0.2, 1.0);
    rim /= max(slope, 1e-4);
    float ring = dark.y * clamp(0.5 + dark.x - outside, 0.0, 1.0);
    float cover = clamp(0.5 - outside, 0.0, 1.0);
    if (cover <= 0.0) return half4(0.0, 0.0, 0.0, ring);

    float k = clamp(1.0 + outside / lens.x, 0.0, 1.0);
    float bend = (1.0 - sqrt(max(1.0 - k * k, 0.0))) * lens.y;
    float3 c = content.eval(coord - bend * to / max(length(to), 1e-3)).rgb;
    c = mix(c, float3(fill.rgb), float(fill.a)) + lit;
    float edge = mix(0.05 + 0.95 * pow(abs(dot(rim, light.xy)), 1.5), 0.6, light.z);
    c += edge * (line.y * clamp(outside + line.x + 0.5, 0.0, 1.0) + line.w * clamp(outside + line.z + 0.5, 0.0, 1.0));
    return half4(half3(min(c, 1.0) * cover), cover + (1.0 - cover) * ring);
}"""
