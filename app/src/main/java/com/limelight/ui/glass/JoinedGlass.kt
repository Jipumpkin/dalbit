// No reference: nothing in Kyant's catalog or DELOS-STREAM joins buttons that touch. This is the GROUP shader of ui-prototype/press
// (make.py), which the user approved on 2026-12-28; how near two get before they join is measured from a recording of iOS 26
// (docs/ui/애플-글래스-분석.md 3.7). The lens, the light and the rim are those of the DropShader in DropGlass.kt.
package com.limelight.ui.glass

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader as AndroidRuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** From how near two buttons begin to join (user, 2026-12-28). */
private val Near = 7.dp
/** As many as one shader draws. With more each keeps its own glass. */
private const val Most = 4
/** The glass is on an element larger than the buttons by this much on all sides. */
private val Around = 40.dp

/** One button or glass bar of a [GlassJoin]. */
internal class Joined(
    val busy: () -> Boolean,
    val progress: () -> Float,
    val move: Density.(Size) -> PressMove,
    val finger: (Size) -> Offset,
    val light: () -> Float,
    val hover: () -> Float,
    private val isOut: () -> Boolean,
    val tint: () -> Pair<Color, Float>?,
    val morphing: () -> Boolean,
    val active: () -> Boolean,
) {
    /** Where it is in the group, as it was laid out. */
    var at by mutableStateOf(Rect.Zero)
    /** The menu it has turned into draws it. */
    val out: Boolean get() = isOut()
}

/** What one of them looks like just now. [finger]: where that is on it, from its corner. */
internal class JoinedLook(
    val at: Rect,
    val move: PressMove,
    val finger: Offset = Offset.Zero,
    val light: Float = 0f,
    val hover: Float = 0f,
    val tint: Color? = null,
    val tintAlpha: Float = 0.75f,
    val near: Float? = null,
)

private fun Density.look(one: Joined): JoinedLook {
    val tinted = one.tint()
    return JoinedLook(
        one.at,
        one.move(this, one.at.size),
        one.finger(one.at.size),
        one.light(),
        one.hover(),
        tinted?.first,
        tinted?.second ?: 0.75f,
        near = (one.progress() * 3f).coerceIn(0f, 1f),
    )
}

/**
 * Plain or tinted glass buttons (and bars) in a 1D row or 2D group. While one of them is pressed the glass of all is one surface, and
 * where two are close they join. The rest of the time each draws its own.
 */
@Stable
internal class GlassJoin {
    val all = mutableStateListOf<Joined>()
    var here: LayoutCoordinates? = null
    /** Something hides one of them. */
    var off: () -> Boolean = { false }
    /** Members currently participating (e.g. an inactive retracted side button is excluded). */
    val live: List<Joined> get() = all.filter { it.active() }
    /** Deterministic order for both 1D rows and 2D groups (top-to-bottom, then left-to-right). */
    val row: List<Joined> get() = live.sortedWith(compareBy({ it.at.top }, { it.at.left }))
    /** How far they may join. They do not at rest, however close they are. */
    val near: Float get() = ((live.maxOfOrNull { if (it.out) 0f else it.progress() } ?: 0f) * 3f).coerceIn(0f, 1f)
    /** This draws them all. Read while drawing. */
    val on: Boolean get() {
        val members = live
        if (members.size !in 2..Most) return false
        val hidden = off()
        var morphing = false
        var busy = false
        for (one in members) {
            if (one.morphing()) morphing = true
            if (!one.out && one.busy()) busy = true
        }
        return !hidden && !morphing && busy
    }

    /** On the outside of a standard [InteractiveHighlight]-backed button. */
    @Composable
    fun place(
        press: InteractiveHighlight,
        menu: PopupButton?,
        tint: () -> Pair<Color, Float>? = { null },
        morphing: () -> Boolean = { false },
        active: () -> Boolean = { true },
    ): Modifier {
        val currentTint by rememberUpdatedState(tint)
        val currentMorphing by rememberUpdatedState(morphing)
        val currentActive by rememberUpdatedState(active)
        val joined = remember(press, menu) {
            Joined(
                busy = { press.busy },
                progress = { press.pressProgress },
                move = { size -> pressMove(press, size) },
                finger = { size -> press.finger(size) },
                light = { press.light },
                hover = { press.hover },
                isOut = { menu?.menu?.visible == true },
                tint = { currentTint() },
                morphing = { currentMorphing() },
                active = { currentActive() },
            )
        }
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

    /** On the outside of a custom transform-backed glass element (e.g. [CapsuleBar]), which reads [on] itself for `elsewhere`. */
    @Composable
    fun placeCustom(
        busy: () -> Boolean,
        progress: () -> Float,
        move: Density.(Size) -> PressMove,
        finger: (Size) -> Offset = { Offset.Zero },
        light: () -> Float = { 0f },
        hover: () -> Float = { 0f },
        out: () -> Boolean = { false },
        tint: () -> Pair<Color, Float>? = { null },
        morphing: () -> Boolean = { false },
        active: () -> Boolean = { true },
    ): Modifier {
        val currentBusy by rememberUpdatedState(busy)
        val currentProgress by rememberUpdatedState(progress)
        val currentMove by rememberUpdatedState(move)
        val currentFinger by rememberUpdatedState(finger)
        val currentLight by rememberUpdatedState(light)
        val currentHover by rememberUpdatedState(hover)
        val currentOut by rememberUpdatedState(out)
        val currentTint by rememberUpdatedState(tint)
        val currentMorphing by rememberUpdatedState(morphing)
        val currentActive by rememberUpdatedState(active)
        val joined = remember {
            Joined(
                busy = { currentBusy() },
                progress = { currentProgress() },
                move = { size -> currentMove(size) },
                finger = { size -> currentFinger(size) },
                light = { currentLight() },
                hover = { currentHover() },
                isOut = { currentOut() },
                tint = { currentTint() },
                morphing = { currentMorphing() },
                active = { currentActive() },
            )
        }
        DisposableEffect(this, joined) {
            all += joined
            onDispose { all -= joined }
        }
        return remember(joined) {
            Modifier.onPlaced { at -> here?.takeIf { it.isAttached }?.let { joined.at = it.localBoundingBoxOf(at, clipBounds = false) } }
        }
    }
}

internal val LocalGlassJoin = staticCompositionLocalOf<GlassJoin?> { null }

/** A 2D container of buttons that join into one glass surface when one is pressed. [off]: while this is true they do not, for one of them is hidden. */
@Composable
internal fun JoinedGroup(
    modifier: Modifier = Modifier,
    gap: Dp = 12.dp,
    off: () -> Boolean = { false },
    content: @Composable BoxScope.() -> Unit,
) {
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
            content()
        }
    }
}

/** A row of buttons that join when one is pressed. [off]: while this is true they do not, for one of them is hidden. */
@Composable
internal fun JoinedRow(
    modifier: Modifier = Modifier,
    gap: Dp = 12.dp,
    off: () -> Boolean = { false },
    content: @Composable RowScope.() -> Unit,
) = JoinedGroup(modifier, gap, off) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap), content = content)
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
                .drawBehind { if (join.on) shadows(join, shadows) }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { RectangleShape },
                    effects = {
                        // At rest nothing here follows the light
                        if (!join.on) return@drawBackdrop
                        vibrancy()
                        val fullBlurPx = GlassKind.Plain.haze.dp.toPx()
                        // The edge of the picture is far outside the glass
                        padding = 0f
                        if (DepthBlurValues.canUseDepthBlur(GlassKind.Plain, fullBlurPx) && Build.VERSION.SDK_INT >= 33) {
                            joinDepthBlurEffect(join, fullBlurPx, light)
                        } else {
                            blur(fullBlurPx)
                            joinEffect(join, light)
                        }
                    },
                    highlight = null,
                    shadow = null,
                    onDrawBackdrop = { drawBackdrop -> if (join.on) drawBackdrop() },
                    onDrawSurface = {
                        // An effect that only gets new numbers does not ask for a frame
                        join.on
                        for (one in join.all) {
                            one.at
                            one.out
                            one.active()
                            one.morphing()
                            one.busy()
                            one.progress()
                            one.light()
                            one.hover()
                            one.move(this, one.at.size)
                            one.tint()
                        }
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
        val move = one.move(this, at.size)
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
    val move = one.move(this, at.size)
    inset(at.left, at.top, size.width - at.right, size.height - at.bottom) {
        translate(move.x, move.y) { scale(move.scaleX, move.scaleY) { block() } }
    }
}

private fun BackdropEffectScope.joinEffect(join: GlassJoin, light: UISensor?) = runtimeShaderEffect("Join", JoinShader, "content") {
    show(join.row.filter { !it.out }.map { look(it) }, join.near, light?.gravityAngle ?: 45f, this@joinEffect)
}

@RequiresApi(33)
private fun BackdropEffectScope.joinDepthBlurEffect(join: GlassJoin, fullBlurPx: Float, light: UISensor?) {
    val all = join.row.filter { !it.out }.map { look(it) }
    val near = join.near
    val bent = joinRefractEffect(renderEffect, all, near, this)
    JoinDepthShaders.mask.setJoinSdfUniforms(all, near, this)
    JoinDepthShaders.mask.setFloatUniform("depth", DepthBlurValues.EDGE_DP.dp.toPx(), DepthBlurValues.CURVE)
    renderEffect = depthBlurWithMask(bent, fullBlurPx, JoinDepthShaders.mask)
    runtimeShaderEffect("JoinSurface", JoinSurfaceShader, "content") {
        showSurface(all, near, light?.gravityAngle ?: 45f, this@joinDepthBlurEffect)
    }
}

@RequiresApi(33)
private fun joinRefractEffect(source: RenderEffect?, all: List<JoinedLook>, near: Float, density: Density): RenderEffect? {
    if (source == null) return null
    JoinDepthShaders.refract.setJoinSdfUniforms(all, near, density)
    with(density) {
        JoinDepthShaders.refract.setFloatUniform("lens", GlassKind.Plain.lensHeightDp.dp.toPx(), GlassKind.Plain.lensAmountDp.dp.toPx())
    }
    val warp = AndroidRenderEffect.createRuntimeShaderEffect(JoinDepthShaders.refract, "content")
    return AndroidRenderEffect.createChainEffect(warp, source.asAndroidRenderEffect()).asComposeRenderEffect()
}

@RequiresApi(33)
private object JoinDepthShaders {
    val refract by lazy(LazyThreadSafetyMode.NONE) { AndroidRuntimeShader(JoinRefractShader) }
    val mask by lazy(LazyThreadSafetyMode.NONE) { AndroidRuntimeShader(JoinDepthMaskShader) }
}

private inline fun writeJoinSdf(
    all: List<JoinedLook>,
    near: Float,
    density: Density,
    f1: (String, Float) -> Unit,
    f2: (String, Float, Float) -> Unit,
    f4: (String, Float, Float, Float, Float) -> Unit,
    fa: (String, FloatArray) -> Unit,
) = with(density) {
    val at = FloatArray(Most * 4)
    val curve = FloatArray(Most * 4)
    val press = FloatArray(Most * 4) { if (it % 4 < 2) 0f else 1f }
    all.forEachIndexed { i, one ->
        val size = one.at.size
        val middle = one.at.center + corner()
        val move = one.move
        val shape = SquircleCurve(size.width, size.height, size.minDimension / 2f)
        val base = i * 4
        at[base] = middle.x; at[base + 1] = middle.y; at[base + 2] = size.width / 2f; at[base + 3] = size.height / 2f
        curve[base] = shape.reachX; curve[base + 1] = shape.reachY; curve[base + 2] = shape.power; curve[base + 3] = HoverFeel.Light * one.hover
        press[base] = move.x; press[base + 1] = move.y; press[base + 2] = move.scaleX; press[base + 3] = move.scaleY
    }
    f1("count", all.size.toFloat())
    fa("at", at)
    fa("curve", curve)
    fa("press", press)
    val nearPx = Near.toPx()
    val p = FloatArray(6)
    for (i in all.indices) {
        val a = all[i]
        val cxA = a.at.center.x + a.move.x
        val cyA = a.at.center.y + a.move.y
        val hxA = a.at.width * a.move.scaleX / 2f
        val hyA = a.at.height * a.move.scaleY / 2f
        val nearA = nearOf(a, near)
        for (j in i + 1 until all.size) {
            val b = all[j]
            val cxB = b.at.center.x + b.move.x
            val cyB = b.at.center.y + b.move.y
            val hxB = b.at.width * b.move.scaleX / 2f
            val hyB = b.at.height * b.move.scaleY / 2f
            val dx = (abs(cxA - cxB) - hxA - hxB).coerceAtLeast(0f)
            val dy = (abs(cyA - cyB) - hyA - hyB).coerceAtLeast(0f)
            val gapPx = hypot(dx, dy)
            val pairActive = maxOf(nearA, nearOf(b, near))
            val u = ((nearPx - gapPx) / (nearPx * 0.45f).coerceAtLeast(1f)).coerceIn(0f, 1f)
            val close = u * u * (3f - 2f * u)
            val idx = when (i) {
                0 -> j - 1
                1 -> j + 1
                else -> 5
            }
            // Three times that, for the curve that joins them is flat at its ends
            p[idx] = 3f * nearPx * pairActive * close
        }
    }
    f4("pairA", p[0], p[1], p[2], p[3])
    f2("pairB", p[4], p[5])
}

private fun nearOf(one: JoinedLook, near: Float): Float =
    one.near ?: if (one.move.x != 0f || one.move.y != 0f || one.move.scaleX != 1f || one.move.scaleY != 1f) near else 0f

@RequiresApi(33)
internal fun AndroidRuntimeShader.setJoinSdfUniforms(all: List<JoinedLook>, near: Float, density: Density) =
    writeJoinSdf(all, near, density, ::setFloatUniform, ::setFloatUniform, ::setFloatUniform, ::setFloatUniform)

internal fun RuntimeShader.setJoinSdfUniforms(all: List<JoinedLook>, near: Float, density: Density) =
    writeJoinSdf(all, near, density, ::setFloatUniform, ::setFloatUniform, ::setFloatUniform, ::setFloatUniform)

/** @param near how far they may join, from 0 to 1. @param light where it comes from, in degrees */
internal fun RuntimeShader.show(all: List<JoinedLook>, near: Float, light: Float, density: Density) = with(density) {
    showSurface(all, near, light, density)
    setFloatUniform("lens", GlassKind.Plain.lensHeightDp.dp.toPx(), GlassKind.Plain.lensAmountDp.dp.toPx())
}

/** Uniforms for [JoinSurfaceShader] (refraction already ran in [JoinRefractShader]). */
internal fun RuntimeShader.showSurface(all: List<JoinedLook>, near: Float, light: Float, density: Density) = with(density) {
    setJoinSdfUniforms(all, near, density)
    val finger = FloatArray(Most * 4)
    val paint = FloatArray(Most * 4)
    val isTint = FloatArray(Most)
    all.forEachIndexed { i, one ->
        val size = one.at.size
        val touch = one.finger - Offset(size.width, size.height) / 2f
        val color = if (one.tint != null) GlassLook.dye(one.tint, one.tintAlpha) else GlassKind.Plain.paint
        val base = i * 4
        finger[base] = touch.x; finger[base + 1] = touch.y; finger[base + 2] = maxOf(1f, PressFeel.Reach * size.minDimension); finger[base + 3] = one.light
        paint[base] = color.red; paint[base + 1] = color.green; paint[base + 2] = color.blue; paint[base + 3] = color.alpha
        isTint[i] = if (one.tint != null) 1f else 0f
    }
    setFloatUniform("finger", finger)
    setFloatUniform("paint", paint)
    setFloatUniform("isTint", isTint[0], isTint[1], isTint[2], isTint[3])
    setFloatUniform("glow", PressFeel.Glow, PressFeel.Finger)
    val angle = light * (PI / 180f).toFloat()
    setFloatUniform("light", cos(angle), sin(angle), GlassLook.bold)
    setFloatUniform("line", RimLook.lightWide(density), RimLook.light, RimLook.InnerWide.toPx(), RimLook.Inner)
    setFloatUniform("dark", RimLook.DarkWide.toPx(), RimLook.Dark)
}

private const val JoinSdfCommon = SquircleShader + """
uniform float count;
uniform float4 at[4];
uniform float4 curve[4];
uniform float4 press[4];
uniform float4 pairA;
uniform float2 pairB;

float pairNeck(int a, int b) {
    if (a == 0) return (b == 1) ? pairA.x : (b == 2) ? pairA.y : pairA.z;
    if (a == 1) return (b == 2) ? pairA.w : pairB.x;
    return pairB.y;
}

struct JoinHit {
    float outside;
    float2 rim;
    float2 to;
};

struct JoinShape {
    float2 p;
    float d;
    float2 n;
    float2 to;
};

JoinShape joinShapeAt(float2 coord, float4 atI, float3 curveI, float4 pressI) {
    float2 p = (coord - atI.xy - pressI.xy) / pressI.zw;
    float3 edge = edgeOfSquircle(abs(p) - atI.zw, curveI);
    float2 n = float2(p.x < 0.0 ? -edge.x : edge.x, p.y < 0.0 ? -edge.y : edge.y) / pressI.zw;
    float l = length(n);
    JoinShape sh;
    sh.p = p;
    sh.d = edge.z / l;
    sh.n = n / l;
    sh.to = sh.n + p / (length(p) + 1e-4);
    return sh;
}

float2 joinFactor(float outside, float d, float k) {
    float t = k > 0.0 ? max(k - abs(outside - d), 0.0) / k : 0.0;
    float mine = d < outside ? 1.0 - 0.5 * t * t : 0.5 * t * t;
    return float2(t, mine);
}

float joinSmoothMin(float outside, float d, float t, float k) {
    return k > 0.0 ? min(outside, d) - t * t * t * k / 6.0 : min(outside, d);
}

JoinHit evalJoinSdf(float2 coord) {
    float outside = 1e4;
    float minD = 1e4;
    int best = 0;
    float2 rim = float2(0.0);
    float2 to = float2(0.0);
    for (int i = 0; i < 4; i++) {
        if (float(i) < count) {
            JoinShape sh = joinShapeAt(coord, at[i], curve[i].xyz, press[i]);
            if (i == 0) {
                rim = sh.n;
                to = sh.to;
                outside = sh.d;
                minD = sh.d;
                best = 0;
            } else {
                float k = pairNeck(best, i);
                float2 tm = joinFactor(outside, sh.d, k);
                rim = mix(rim, sh.n, tm.y);
                to = mix(to, sh.to, tm.y);
                outside = joinSmoothMin(outside, sh.d, tm.x, k);
                if (sh.d < minD) {
                    minD = sh.d;
                    best = i;
                }
            }
        }
    }
    // Between two of them it gets deeper more slowly than it gets further
    float slope = length(rim);
    outside /= clamp(slope, 0.2, 1.0);
    rim /= max(slope, 1e-4);
    JoinHit hit;
    hit.outside = outside;
    hit.rim = rim;
    hit.to = to;
    return hit;
}
"""

private const val JoinPaintCommon = JoinSdfCommon + HueShader + """
uniform float4 finger[4];
uniform float4 paint[4];
uniform float4 isTint;
uniform float2 glow;
uniform float3 light;
uniform float4 line;
uniform float2 dark;

struct JoinSample {
    float outside;
    float2 rim;
    float2 to;
    float4 acc;
    float tintMix;
    float lit;
};

JoinSample evalJoin(float2 coord) {
    float outside = 1e4;
    float minD = 1e4;
    int best = 0;
    // The slope of that, and which way the glass bends
    float2 rim = float2(0.0);
    float2 to = float2(0.0);
    float4 acc = float4(0.0);
    float tintMix = 0.0;
    float lit = 0.0;
    for (int i = 0; i < 4; i++) {
        if (float(i) < count) {
            JoinShape sh = joinShapeAt(coord, at[i], curve[i].xyz, press[i]);
            float shine = curve[i].w;
            if (finger[i].w > 0.0) shine += finger[i].w * (glow.x + glow.y * (1.0 - smoothstep(0.0, finger[i].z, distance(sh.p, finger[i].xy))));
            lit = max(lit, shine * clamp(0.5 - sh.d, 0.0, 1.0));
            float mt = (i == 0) ? isTint.x : (i == 1) ? isTint.y : (i == 2) ? isTint.z : isTint.w;
            float4 pcol = float4(paint[i].rgb * paint[i].a, paint[i].a);
            if (i == 0) {
                acc = pcol;
                tintMix = mt;
                rim = sh.n;
                to = sh.to;
                outside = sh.d;
                minD = sh.d;
                best = 0;
            } else {
                float k = pairNeck(best, i);
                float2 tm = joinFactor(outside, sh.d, k);
                acc = mix(acc, pcol, tm.y);
                tintMix = mix(tintMix, mt, tm.y);
                rim = mix(rim, sh.n, tm.y);
                to = mix(to, sh.to, tm.y);
                outside = joinSmoothMin(outside, sh.d, tm.x, k);
                if (sh.d < minD) {
                    minD = sh.d;
                    best = i;
                }
            }
        }
    }
    // Between two of them it gets deeper more slowly than it gets further
    float slope = length(rim);
    outside /= clamp(slope, 0.2, 1.0);
    rim /= max(slope, 1e-4);
    JoinSample s;
    s.outside = outside;
    s.rim = rim;
    s.to = to;
    s.acc = acc;
    s.tintMix = tintMix;
    s.lit = lit;
    return s;
}

half4 shadeJoin(float3 c, JoinSample s, float cover, float ring) {
    float3 colRgb = s.acc.a > 1e-4 ? s.acc.rgb / s.acc.a : float3(0.0);
    float3 base = mix(c, hue(colRgb, c), s.tintMix);
    c = mix(base, colRgb, s.acc.a) + s.lit;
    float edge = mix(0.05 + 0.95 * pow(abs(dot(s.rim, light.xy)), 1.5), 0.6, light.z);
    c += edge * (line.y * clamp(s.outside + line.x + 0.5, 0.0, 1.0) + line.w * clamp(s.outside + line.z + 0.5, 0.0, 1.0));
    return half4(half3(min(c, 1.0) * cover), cover + (1.0 - cover) * ring);
}
"""

/**
 * For each button, `at`: its middle and half its size; `curve`: a [SquircleCurve] and the light of a mouse pointer; `press`: how far it
 * has moved and how much larger it is; `finger`: where that is from its middle, how far its light reaches and how much there is; `paint`:
 * its RGBA colour (plain glass or dyed tint); `isTint`: 1 for tinted buttons (which apply Hue blending before mixing), 0 for plain. The
 * light ends where the button does: what joins it to the next one stays dark.
 */
internal const val JoinShader = JoinPaintCommon + """
uniform shader content;
uniform float2 lens;

half4 main(float2 coord) {
    JoinSample s = evalJoin(coord);
    float ring = dark.y * clamp(0.5 + dark.x - s.outside, 0.0, 1.0);
    float cover = clamp(0.5 - s.outside, 0.0, 1.0);
    if (cover <= 0.0) return half4(0.0, 0.0, 0.0, ring);

    float k = clamp(1.0 + s.outside / lens.x, 0.0, 1.0);
    float bend = (1.0 - sqrt(max(1.0 - k * k, 0.0))) * lens.y;
    float3 c = content.eval(coord - bend * s.to / max(length(s.to), 1e-3)).rgb;
    return shadeJoin(c, s, cover, ring);
}"""

/** Lens refraction pass separated from [JoinShader] so depth blur runs on refracted pixels while keeping alpha opaque outside. */
internal const val JoinRefractShader = JoinSdfCommon + """
uniform shader content;
uniform float2 lens;

half4 main(float2 coord) {
    JoinHit hit = evalJoinSdf(coord);
    float inside = min(hit.outside, 0.0);
    float2 src = coord;
    if (lens.x > 0.0 && -inside < lens.x) {
        float k = clamp(1.0 + inside / lens.x, 0.0, 1.0);
        float bend = (1.0 - sqrt(max(1.0 - k * k, 0.0))) * lens.y;
        src -= bend * hit.to / max(length(hit.to), 1e-3);
    }
    return content.eval(src);
}"""

/** Alpha mask for [depthBlurWithMask] matching [DepthMaskShader] on the merged 2D metaball SDF. */
internal const val JoinDepthMaskShader = JoinSdfCommon + """
uniform shader content;
uniform float2 depth;

half4 main(float2 coord) {
    JoinHit hit = evalJoinSdf(coord);
    float inside = -hit.outside;
    if (inside >= depth.x) return content.eval(coord);
    if (inside <= 0.0) return half4(0.0);
    float t = inside / max(depth.x, 0.5);
    float s = t * t * (3.0 - 2.0 * t);
    if (s <= 0.0) return half4(0.0);
    float m = pow(s, depth.y);
    return content.eval(coord) * half(m);
}"""

/** Surface pass matching [JoinShader] without re-running lens refraction (already applied by [JoinRefractShader]). */
internal const val JoinSurfaceShader = JoinPaintCommon + """
uniform shader content;

half4 main(float2 coord) {
    JoinSample s = evalJoin(coord);
    float ring = dark.y * clamp(0.5 + dark.x - s.outside, 0.0, 1.0);
    float cover = clamp(0.5 - s.outside, 0.0, 1.0);
    if (cover <= 0.0) return half4(0.0, 0.0, 0.0, ring);

    return shadeJoin(content.eval(coord).rgb, s, cover, ring);
}"""
