package com.limelight.ui.glass

import android.app.Activity
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

/** Which consumer a [NightWallpaper] is drawing for (split refresh rate). */
internal enum class WallpaperRole { STATIC, VISIBLE, BACKDROP }

internal val LocalWallpaperRole = staticCompositionLocalOf { WallpaperRole.STATIC }
internal val LocalWallpaperClock = staticCompositionLocalOf<WallpaperClock?> { null }

/**
 * Coordinates the split wallpaper clock: visible wallpaper ticks at ~15 fps while the offscreen
 * glass `layerBackdrop` ticks every 4th step (~3.75 fps). Never uses a continuous `withFrameNanos`
 * loop and never pauses on touch, scroll, or open menus/dialogs.
 */
@Stable
internal class WallpaperClock {
    val visibleTime = mutableFloatStateOf(0f)
    val backdropTime = mutableFloatStateOf(0f)
    var idleTimedOut by mutableStateOf(false)
        private set
    var resumed by mutableStateOf(true)
    var animationsEnabled by mutableStateOf(true)
    private var tickState = WallpaperMotionTiming.TickState()
    private var lastInteractionMs = SystemClock.uptimeMillis()

    fun markInteraction() {
        lastInteractionMs = SystemClock.uptimeMillis()
        if (idleTimedOut) idleTimedOut = false
    }

    fun step(deltaMs: Long, nowMs: Long = SystemClock.uptimeMillis()) {
        val next = WallpaperMotionTiming.advance(tickState, deltaMs, nowMs - lastInteractionMs)
        tickState = next
        if (next.timedOut) {
            idleTimedOut = true
            return
        }
        visibleTime.floatValue = next.visibleTimeSec
        if (backdropTime.floatValue != next.backdropTimeSec) {
            backdropTime.floatValue = next.backdropTimeSec
        }
    }

    /** True when the dynamic shader/gradient layer should draw in flowing mode (vs static Stopped A). */
    val flowing: Boolean
        get() = WallpaperState.motionEnabled &&
            !WallpaperState.powerSave &&
            animationsEnabled &&
            !WallpaperState.streaming
}

@Composable
internal fun rememberWallpaperClock(animate: Boolean): WallpaperClock {
    val clock = remember { WallpaperClock() }
    val activity = LocalActivity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    fun refreshAnimations(act: Activity?) {
        clock.animationsEnabled = act == null || animationsOn(act)
    }

    DisposableEffect(lifecycle, activity, clock) {
        clock.resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        refreshAnimations(activity)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    clock.resumed = true
                    refreshAnimations(activity)
                    clock.markInteraction()
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    clock.resumed = false
                }
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        val resolver = activity?.contentResolver
        val scaleUri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val animObserver = if (resolver != null && scaleUri != null) {
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    refreshAnimations(activity)
                }
            }.also { resolver.registerContentObserver(scaleUri, false, it) }
        } else null
        onDispose {
            lifecycle.removeObserver(observer)
            if (resolver != null && animObserver != null) {
                resolver.unregisterContentObserver(animObserver)
            }
        }
    }

    WallpaperState.EnsureCustomLoaded()

    val active = animate && shouldAnimateWallpaper(
        preset = WallpaperState.preset,
        motionEnabled = WallpaperState.motionEnabled,
        powerSave = WallpaperState.powerSave,
        animationsEnabled = clock.animationsEnabled,
        resumed = clock.resumed,
        streaming = WallpaperState.streaming,
        idleTimedOut = clock.idleTimedOut,
        hasCustomImage = WallpaperState.hasCustomFile,
    )

    LaunchedEffect(active, clock) {
        if (!active) return@LaunchedEffect
        var lastMs = SystemClock.uptimeMillis()
        while (true) {
            delay(WallpaperMotionTiming.VISIBLE_INTERVAL_MS)
            val nowMs = SystemClock.uptimeMillis()
            clock.step(nowMs - lastMs, nowMs)
            lastMs = nowMs
        }
    }

    return clock
}

/**
 * The shell screens' wallpaper: supports 4 built-in presets (3 flowing: eclipse, aurora, nebula;
 * 1 static: obsidian) and a user photo with an automatic/adjustable black readability scrim.
 * Draws using cached brushes and Compose's dithered paints so gradients stay free of banding.
 */
@Composable
fun NightWallpaper(modifier: Modifier = Modifier, animate: Boolean = true) {
    val preset = WallpaperState.effectivePreset
    val scrim = WallpaperState.effectiveScrimPercent
    val customImage = if (preset == WallpaperPreset.CUSTOM) WallpaperState.customImage else null
    val role = if (animate) LocalWallpaperRole.current else WallpaperRole.STATIC
    val clock = if (animate) LocalWallpaperClock.current else null

    if (role == WallpaperRole.STATIC) {
        WallpaperState.EnsureCustomLoaded()
    }

    WallpaperSurface(
        preset = preset,
        customImage = customImage,
        scrimPercent = scrim,
        role = role,
        clock = clock,
        modifier = modifier,
    )
}

/** Preview box used in Settings → Display so thumbnails and live banner match the real wallpaper. */
@Composable
internal fun WallpaperPreview(
    preset: WallpaperPreset,
    customImage: ImageBitmap?,
    scrimPercent: Int,
    modifier: Modifier = Modifier,
) {
    WallpaperSurface(
        preset = preset,
        customImage = customImage,
        scrimPercent = scrimPercent,
        role = WallpaperRole.STATIC,
        clock = null,
        modifier = modifier,
    )
}

@Composable
private fun WallpaperSurface(
    preset: WallpaperPreset,
    customImage: ImageBitmap?,
    scrimPercent: Int,
    role: WallpaperRole,
    clock: WallpaperClock?,
    modifier: Modifier = Modifier,
) {
    Spacer(
        modifier.fillMaxSize().drawWithCache {
            val activePreset = if (preset == WallpaperPreset.CUSTOM && customImage == null) WallpaperPreset.ECLIPSE else preset
            val eclipseCache = if (activePreset == WallpaperPreset.ECLIPSE) EclipseCache(size, density) else null
            val auroraCache = if (activePreset == WallpaperPreset.AURORA) AuroraCache(size) else null
            val nebulaCache = if (activePreset == WallpaperPreset.NEBULA) NebulaCache(size) else null
            val obsidianCache = if (activePreset == WallpaperPreset.OBSIDIAN) ObsidianCache(size) else null
            val scrimColor = if (scrimPercent > 0) Color.Black.copy(alpha = scrimPercent / 100f) else Color.Transparent

            onDrawBehind {
                val flowing = activePreset.animated && role != WallpaperRole.STATIC && clock != null && clock.flowing
                val timeSec = when {
                    !flowing || clock == null -> 0f
                    role == WallpaperRole.BACKDROP -> clock.backdropTime.floatValue
                    else -> clock.visibleTime.floatValue
                }
                when (activePreset) {
                    WallpaperPreset.ECLIPSE -> eclipseCache?.draw(this, timeSec, flowing)
                    WallpaperPreset.AURORA -> auroraCache?.draw(this, timeSec, flowing)
                    WallpaperPreset.NEBULA -> nebulaCache?.draw(this, timeSec, flowing)
                    WallpaperPreset.OBSIDIAN -> obsidianCache?.draw(this)
                    WallpaperPreset.CUSTOM -> {
                        if (customImage != null) {
                            drawCroppedBitmap(customImage)
                            if (scrimColor.alpha > 0f) drawGrained(scrimColor)
                        } else {
                            eclipseCache?.draw(this, 0f, false)
                        }
                    }
                }
            }
        }
    )
}

private fun DrawScope.drawCroppedBitmap(image: ImageBitmap) {
    val dstW = size.width.roundToInt().coerceAtLeast(1)
    val dstH = size.height.roundToInt().coerceAtLeast(1)
    val srcW = image.width
    val srcH = image.height
    if (srcW <= 0 || srcH <= 0) return
    val scale = maxOf(dstW.toFloat() / srcW, dstH.toFloat() / srcH)
    val visibleW = (dstW / scale).roundToInt().coerceIn(1, srcW)
    val visibleH = (dstH / scale).roundToInt().coerceIn(1, srcH)
    val offsetX = ((srcW - visibleW) / 2).coerceAtLeast(0)
    val offsetY = ((srcH - visibleH) / 2).coerceAtLeast(0)
    drawImage(
        image = image,
        srcOffset = IntOffset(offsetX, offsetY),
        srcSize = IntSize(visibleW, visibleH),
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(dstW, dstH),
        filterQuality = FilterQuality.Medium,
    )
}

private fun white(alpha: Float) = Color.White.copy(alpha = alpha)

/** Where the moon is on a screen. On a wide one its top is always 26% down, on an upright one it is mostly below the middle. */
internal class Eclipse(screen: Size) {
    internal val upright = screen.height > screen.width
    val radius = screen.maxDimension * if (upright) 0.47f else 0.51f
    val center =
        if (upright) Offset(screen.width * 0.86f, screen.height * 0.80f) else Offset(screen.width * 0.80f, screen.height * 0.26f + radius)
}

/** Exact flowing-light parameters from `ui-prototype/wall/moon.js` and `값.md`. */
internal data class EclipseFlowState(
    val angleRad: Float,
    val spotAlpha: Float,
    val glowAlpha: Float,
    val haloGain: Float,
    val rimGain: Float,
)

internal fun eclipseFlow(screen: Size, timeSec: Float, flowing: Boolean): EclipseFlowState {
    if (!flowing) {
        return EclipseFlowState(
            angleRad = if (screen.height > screen.width) -2.30f else -2.06f,
            spotAlpha = 0f,
            glowAlpha = 0f,
            haloGain = 1f,
            rimGain = 1f,
        )
    }
    val baseAngle = if (screen.height > screen.width) -2.30f else -2.06f
    val phase = 2.0 * PI * (timeSec / WallpaperMotionTiming.CYCLE_SECONDS)
    return EclipseFlowState(
        angleRad = baseAngle + 0.66f * sin(phase).toFloat(),
        spotAlpha = 0.62f,
        glowAlpha = 0.075f,
        haloGain = 0.80f,
        rimGain = 0.48f,
    )
}

private class EclipseCache(private val screen: Size, density: Float) {
    private val moon = Eclipse(screen)
    private val at = moon.center
    private val r = moon.radius
    private val moonClip = Path().apply {
        addOval(Rect(at.x - r, at.y - r, at.x + r, at.y + r))
    }

    private val glowStill = glowBrush(1f)
    private val glowFlow = glowBrush(0.80f)
    private val body = Brush.linearGradient(
        0f to Color(0xFF26262A), 0.35f to Color(0xFF161618), 1f to Color(0xFF0A0A0B),
        start = at + Offset(-0.4f, -1f) * r, end = at + Offset(0.3f, 0.4f) * r,
    )
    private val rimStill = rimBrush(1f)
    private val rimFlow = rimBrush(0.48f)

    // Pre-built at origin so each tick only translates with zero brush allocation.
    private val bloomRadius = r * 0.62f
    private val bloomBrush = Brush.radialGradient(
        0f to white(0.075f),
        0.25f to white(0.075f * 0.5625f),
        0.50f to white(0.075f * 0.25f),
        0.75f to white(0.075f * 0.0625f),
        1f to white(0f),
        center = Offset.Zero,
        radius = bloomRadius,
    )

    private val outerWidth = 2.4f * density
    private val innerWidth = 3.6f * density
    private val outerRadius = (r - outerWidth * 0.5f).coerceAtLeast(1f)
    private val innerRadius = (r - outerWidth - innerWidth * 0.5f).coerceAtLeast(1f)
    private val spotOuterBrush = sweepSpotBrush(at, peakAlpha = 0.62f)
    private val spotInnerBrush = sweepSpotBrush(at, peakAlpha = 0.62f * 0.16f)
    private val outerStroke = Stroke(width = outerWidth)
    private val innerStroke = Stroke(width = innerWidth)

    private fun glowBrush(gain: Float) = Brush.radialGradient(
        0f to Color(0xFF3A3A3F).copy(alpha = gain),
        0.52f to Color(0xFF3A3A3F).copy(alpha = gain),
        0.60f to Color(0xFF303034).copy(alpha = 0.94f * gain),
        0.72f to Color(0xFF262629).copy(alpha = 0.74f * gain),
        0.86f to Color(0xFF1B1B1D).copy(alpha = 0.38f * gain),
        1f to GlassColors.Ground.copy(alpha = 0f),
        center = at + Offset(-0.10f, -0.16f) * r,
        radius = r * 1.75f,
    )

    private fun rimBrush(gain: Float) = Brush.radialGradient(
        0f to white(0f),
        0.955f to white(0f),
        0.980f to white(0.045f * gain),
        0.991f to white(0.12f * gain),
        0.9955f to white(0.70f * gain),
        1f to white(0.96f * gain),
        center = at + Offset(0.004f, 0.009f) * r,
        radius = r * 1.012f,
    )

    private fun sweepSpotBrush(center: Offset, peakAlpha: Float): Brush {
        val wide = 0.30f
        fun alphaAt(fraction: Float): Float {
            val d = if (fraction <= 0.5f) fraction else 1f - fraction
            val rad = (d * 2.0 * PI).toFloat()
            val ratio = rad / wide
            return (peakAlpha * exp(-(ratio * ratio).toDouble()).toFloat()).let { if (it < 0.002f) 0f else it }
        }
        val stops = floatArrayOf(
            0f, 0.025f, 0.05f, 0.08f, 0.12f, 0.18f, 0.25f, 0.5f,
            0.75f, 0.82f, 0.88f, 0.92f, 0.95f, 0.975f, 1f,
        ).map { frac -> frac to white(alphaAt(frac)) }.toTypedArray()
        return Brush.sweepGradient(colorStops = stops, center = center)
    }

    fun draw(scope: DrawScope, timeSec: Float, flowing: Boolean) = with(scope) {
        drawRect(GlassColors.Ground)
        if (!flowing) {
            drawRect(glowStill)
            drawCircle(body, r, at)
            drawCircle(rimStill, r, at)
            return
        }
        val state = eclipseFlow(screen, timeSec, flowing = true)
        drawRect(glowFlow)
        val sx = at.x + cos(state.angleRad) * r
        val sy = at.y + sin(state.angleRad) * r
        // Bloom sits behind the moon body, matching prototype glass.js line 36.
        withTransform({ translate(sx, sy) }) {
            drawCircle(bloomBrush, radius = bloomRadius, center = Offset.Zero)
        }
        drawCircle(body, r, at)
        drawCircle(rimFlow, r, at)
        val angleDeg = state.angleRad * (180f / PI.toFloat())
        clipPath(moonClip) {
            withTransform({ rotate(degrees = angleDeg, pivot = at) }) {
                drawCircle(spotOuterBrush, radius = outerRadius, center = at, style = outerStroke)
                drawCircle(spotInnerBrush, radius = innerRadius, center = at, style = innerStroke)
            }
        }
    }
}

private class AuroraCache(private val screen: Size) {
    private val base = Brush.linearGradient(
        0f to Color(0xFF070F1D), 0.5f to Color(0xFF0B1E2E), 1f to Color(0xFF091119),
        start = Offset.Zero, end = Offset(screen.width, screen.height),
    )
    private val m = screen.maxDimension
    private val r1 = m * 0.52f
    private val r2 = m * 0.56f
    private val r3 = m * 0.42f
    private val orb1 = originGlow(Color(0xFF2A9DBC), 0.42f, r1)
    private val orb2 = originGlow(Color(0xFF2266D6), 0.34f, r2)
    private val orb3 = originGlow(Color(0xFF3E5CE0), 0.14f, r3)

    fun draw(scope: DrawScope, timeSec: Float, flowing: Boolean) = with(scope) {
        val phase = if (flowing) 2.0 * PI * (timeSec / WallpaperMotionTiming.CYCLE_SECONDS) else 0.0
        val dx1 = (sin(phase) * screen.width * 0.10f).toFloat()
        val dy1 = (cos(phase * 1.0) * screen.height * 0.06f).toFloat()
        val dx2 = (-sin(phase) * screen.width * 0.09f).toFloat()
        val dy2 = (sin(phase * 2.0) * screen.height * 0.05f).toFloat()
        val dx3 = (cos(phase) * screen.width * 0.08f).toFloat()
        val dy3 = (-sin(phase) * screen.height * 0.05f).toFloat()

        drawRect(base)
        withTransform({ translate(screen.width * 0.28f + dx1, screen.height * 0.22f + dy1) }) {
            drawCircle(orb1, radius = r1, center = Offset.Zero)
        }
        withTransform({ translate(screen.width * 0.78f + dx2, screen.height * 0.65f + dy2) }) {
            drawCircle(orb2, radius = r2, center = Offset.Zero)
        }
        withTransform({ translate(screen.width * 0.60f + dx3, screen.height * 0.28f + dy3) }) {
            drawCircle(orb3, radius = r3, center = Offset.Zero)
        }
    }
}

private class NebulaCache(private val screen: Size) {
    private val ground = Color(0xFF111114)
    private val m = screen.maxDimension
    private val r1 = m * 0.56f
    private val r2 = m * 0.44f
    private val mist1 = originGlow(Color(0xFFDCDCE6), 0.22f, r1)
    private val mist2 = originGlow(Color(0xFF828694), 0.18f, r2)

    fun draw(scope: DrawScope, timeSec: Float, flowing: Boolean) = with(scope) {
        val phase = if (flowing) 2.0 * PI * (timeSec / WallpaperMotionTiming.CYCLE_SECONDS) else 0.0
        val dx1 = (sin(phase) * screen.width * 0.08f).toFloat()
        val dy1 = ((1.0 - cos(phase)) * screen.height * 0.04f).toFloat()
        val dx2 = (-sin(phase) * screen.width * 0.07f).toFloat()
        val dy2 = (sin(phase * 2.0) * screen.height * 0.04f).toFloat()

        drawRect(ground)
        withTransform({ translate(screen.width * 0.50f + dx1, screen.height * 0.08f + dy1) }) {
            drawCircle(mist1, radius = r1, center = Offset.Zero)
        }
        withTransform({ translate(screen.width * 0.16f + dx2, screen.height * 0.85f + dy2) }) {
            drawCircle(mist2, radius = r2, center = Offset.Zero)
        }
    }
}

private class ObsidianCache(private val screen: Size) {
    private val ground = Color(0xFF050506)
    private val glow = Brush.radialGradient(
        0f to Color(0xFF78829B).copy(alpha = 0.12f),
        1f to Color(0xFF050506).copy(alpha = 0f),
        center = Offset(screen.width * 0.86f, screen.height * 0.14f),
        radius = screen.maxDimension * 0.42f,
    )

    fun draw(scope: DrawScope) = with(scope) {
        drawRect(ground)
        drawRect(glow)
    }
}

private fun originGlow(color: Color, alpha: Float, radius: Float) = Brush.radialGradient(
    0f to color.copy(alpha = alpha),
    0.55f to color.copy(alpha = alpha * 0.35f),
    1f to color.copy(alpha = 0f),
    center = Offset.Zero,
    radius = radius,
)
