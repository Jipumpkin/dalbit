// 참고 없음: 시안 ui-prototype/y1/y1-3-wallpaper.html 및 ui-prototype/wall/값.md의 확정 스펙.
package com.limelight.ui.glass

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.preference.PreferenceManager
import com.limelight.LimeLog
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Built-in shell wallpapers plus a user-chosen photo. Unknown stored values fall back to [ECLIPSE]
 * so existing installs keep the default eclipse look seamlessly.
 */
enum class WallpaperPreset(val key: String, val animated: Boolean) {
    ECLIPSE("eclipse", animated = true),
    AURORA("aurora", animated = true),
    NEBULA("nebula", animated = true),
    OBSIDIAN("obsidian", animated = false),
    CUSTOM("custom", animated = false);

    companion object {
        @JvmStatic
        fun fromKey(key: String?): WallpaperPreset = entries.firstOrNull { it.key == key } ?: ECLIPSE
    }
}

/**
 * Timing constants for the split wallpaper refresh (visible ~15 fps, glass backdrop ~5 fps).
 * Driven by coroutine `delay`, never a continuous `withFrameNanos` loop.
 */
internal object WallpaperMotionTiming {
    const val CYCLE_SECONDS = 84f
    const val VISIBLE_INTERVAL_MS = 67L
    const val BACKDROP_EVERY_TICKS = 4
    const val IDLE_TIMEOUT_MS = 84_000L

    data class TickState(
        val visibleTimeSec: Float = 0f,
        val backdropTimeSec: Float = 0f,
        val tickCount: Int = 0,
        val elapsedMs: Long = 0L,
        val timedOut: Boolean = false,
    )

    fun advance(state: TickState, deltaMs: Long, idleElapsedMs: Long): TickState {
        if (idleElapsedMs >= IDLE_TIMEOUT_MS) return state.copy(timedOut = true)
        val elapsed = state.elapsedMs + deltaMs.coerceAtLeast(0L)
        val t = ((elapsed / 1000f) % CYCLE_SECONDS).let { if (it < 0f) it + CYCLE_SECONDS else it }
        val ticks = state.tickCount + 1
        val backdropT = if (ticks % BACKDROP_EVERY_TICKS == 0) t else state.backdropTimeSec
        return TickState(
            visibleTimeSec = t,
            backdropTimeSec = backdropT,
            tickCount = ticks,
            elapsedMs = elapsed,
            timedOut = false,
        )
    }
}

/**
 * Decides whether the wallpaper ticker should run.
 * Deliberately does NOT stop on touch, scroll, or open menus/dialogs (user decision, 2026-12-30).
 */
internal fun shouldAnimateWallpaper(
    preset: WallpaperPreset,
    motionEnabled: Boolean,
    powerSave: Boolean,
    animationsEnabled: Boolean,
    resumed: Boolean,
    streaming: Boolean,
    idleTimedOut: Boolean,
    hasCustomImage: Boolean = false,
): Boolean {
    val effective = if (preset == WallpaperPreset.CUSTOM && !hasCustomImage) WallpaperPreset.ECLIPSE else preset
    return effective.animated && motionEnabled && !powerSave && animationsEnabled && resumed && !streaming && !idleTimedOut
}

// ---- image downsampling ----------------------------------------------------------------------

internal const val WALLPAPER_MAX_LONG_SIDE = 2560
private const val MAX_DECODE_PIXELS = 8_000_000L

/** Largest power-of-2 sample size keeping decoded pixels bounded and sharp enough for scaling. */
internal fun computeSampleSize(width: Int, height: Int, maxLongSide: Int = WALLPAPER_MAX_LONG_SIDE): Int {
    if (width <= 0 || height <= 0) return 1
    var sample = 1
    val safeLong = maxLongSide.coerceAtLeast(64)
    while (max(width / sample, height / sample) >= safeLong * 2) {
        sample *= 2
    }
    while ((width.toLong() / sample) * (height.toLong() / sample) > MAX_DECODE_PIXELS) {
        sample *= 2
    }
    return sample
}

/** Aspect-preserving downscale target; never upscales smaller photos. */
internal fun computeScaledSize(width: Int, height: Int, maxLongSide: Int = WALLPAPER_MAX_LONG_SIDE): Pair<Int, Int> {
    if (width <= 0 || height <= 0) return 1 to 1
    val longest = max(width, height).toFloat()
    val scale = min(1f, maxLongSide.coerceAtLeast(1).toFloat() / longest)
    return max(1, (width * scale).roundToInt()) to max(1, (height * scale).roundToInt())
}

// ---- readability & auto scrim (option A) -----------------------------------------------------

internal const val WALLPAPER_MIN_CONTRAST = 4.5
private const val TARGET_CONTRAST = 4.65
internal const val WALLPAPER_MAX_SCRIM = 80
private const val SCRIM_STEP = 2

internal fun srgbToLinear(channel: Int): Double {
    val s = channel.coerceIn(0, 255) / 255.0
    return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
}

internal fun relativeLuminance(argb: Int): Double {
    val r = (argb shr 16) and 0xFF
    val g = (argb shr 8) and 0xFF
    val b = argb and 0xFF
    return 0.2126 * srgbToLinear(r) + 0.7152 * srgbToLinear(g) + 0.0722 * srgbToLinear(b)
}

internal fun contrastRatio(l1: Double, l2: Double): Double {
    val hi = max(l1, l2)
    val lo = min(l1, l2)
    return (hi + 0.05) / (lo + 0.05)
}

/** Matches Android Canvas sRGB alpha compositing of a black scrim over [argb]. */
internal fun compositeBlackScrim(argb: Int, scrimPercent: Int): Int {
    val keep = 1.0 - (scrimPercent.coerceIn(0, 100) / 100.0)
    val r = (((argb shr 16) and 0xFF) * keep).roundToInt().coerceIn(0, 255)
    val g = (((argb shr 8) and 0xFF) * keep).roundToInt().coerceIn(0, 255)
    val b = ((argb and 0xFF) * keep).roundToInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

internal fun colorSaturation(argb: Int): Double {
    val r = ((argb shr 16) and 0xFF) / 255.0
    val g = ((argb shr 8) and 0xFF) / 255.0
    val b = (argb and 0xFF) / 255.0
    val hi = max(r, max(g, b))
    val lo = min(r, min(g, b))
    return if (hi <= 0.0) 0.0 else (hi - lo) / hi
}

data class WallpaperAnalysis(
    val averageLuminance: Double,
    val brightP95Luminance: Double,
    val topBarP95Luminance: Double,
    val averageSaturation: Double,
    val autoScrimPercent: Int,
)

/**
 * Computes the lightest black scrim (0..80%) that keeps white text (including the glass-free top bar
 * title) at or above [WALLPAPER_MIN_CONTRAST] over bright regions (95th percentile) of the photo.
 */
internal fun analyzeWallpaperPixels(
    pixels: IntArray,
    width: Int,
    height: Int,
    topBarFraction: Float = 0.22f,
): WallpaperAnalysis {
    if (pixels.isEmpty() || width <= 0 || height <= 0) {
        return WallpaperAnalysis(0.0, 0.0, 0.0, 0.0, 0)
    }
    val topRows = max(1, (height * topBarFraction).roundToInt()).coerceAtMost(height)
    val allEntries = ArrayList<Pair<Double, Int>>(min(pixels.size, 4096))
    val topEntries = ArrayList<Pair<Double, Int>>(min(width * topRows, 1024))
    val stepX = max(1, width / 64)
    val stepY = max(1, height / 64)
    var lumSum = 0.0
    var satSum = 0.0
    var count = 0
    var y = 0
    while (y < height) {
        val rowOffset = y * width
        var x = 0
        while (x < width) {
            val idx = rowOffset + x
            if (idx < pixels.size) {
                val px = pixels[idx]
                val lum = relativeLuminance(px)
                lumSum += lum
                satSum += colorSaturation(px)
                count++
                allEntries += lum to px
                if (y < topRows) topEntries += lum to px
            }
            x += stepX
        }
        y += stepY
    }
    if (topEntries.isEmpty()) topEntries += allEntries
    allEntries.sortBy { it.first }
    topEntries.sortBy { it.first }
    val p95All = allEntries[((allEntries.size - 1) * 0.95).roundToInt()]
    val p95Top = topEntries[((topEntries.size - 1) * 0.95).roundToInt()]
    val avgLum = if (count > 0) lumSum / count else 0.0
    val avgSat = if (count > 0) satSum / count else 0.0

    var chosen = 0
    while (chosen <= WALLPAPER_MAX_SCRIM) {
        val allContrast = contrastRatio(1.0, relativeLuminance(compositeBlackScrim(p95All.second, chosen)))
        val topContrast = contrastRatio(1.0, relativeLuminance(compositeBlackScrim(p95Top.second, chosen)))
        if (allContrast >= TARGET_CONTRAST && topContrast >= TARGET_CONTRAST) break
        chosen += SCRIM_STEP
    }
    if (avgSat >= 0.45 && max(p95All.first, p95Top.first) >= 0.14) {
        chosen += 4
    }
    chosen = chosen.coerceIn(0, WALLPAPER_MAX_SCRIM)
    return WallpaperAnalysis(
        averageLuminance = avgLum,
        brightP95Luminance = p95All.first,
        topBarP95Luminance = p95Top.first,
        averageSaturation = avgSat,
        autoScrimPercent = chosen,
    )
}

// ---- observable device-global state & photo I/O ---------------------------------------------

/**
 * Device-global wallpaper settings and cached custom photo bitmap.
 * Mirrors [GlassLook]: reads SharedPreferences once at startup, listens for live changes, and
 * falls back cleanly to [WallpaperPreset.ECLIPSE] when no wallpaper keys are stored yet.
 */
object WallpaperState {
    const val PREF_PRESET = "wallpaper_preset"
    const val PREF_MOTION = "wallpaper_motion"
    const val PREF_SCRIM_OVERRIDE = "wallpaper_scrim_override"
    const val PREF_AUTO_SCRIM = "wallpaper_auto_scrim"
    const val PREF_CUSTOM_STAMP = "wallpaper_custom_stamp"
    private const val DIR_NAME = "wallpaper"
    private const val FILE_NAME = "custom.jpg"
    private const val TEMP_NAME = "custom.jpg.tmp"

    var preset by mutableStateOf(WallpaperPreset.ECLIPSE)
        private set
    var motionEnabled by mutableStateOf(true)
        private set
    var scrimOverride by mutableIntStateOf(-1)
        private set
    var autoScrim by mutableIntStateOf(0)
        private set
    var customStamp by mutableLongStateOf(0L)
        private set
    var hasCustomFile by mutableStateOf(false)
        private set
    var powerSave by mutableStateOf(false)
        private set
    var streaming by mutableStateOf(false)
        private set
    /** Live slider preview value (0..80), not stored until released/saved. */
    var triedScrim: Int? by mutableStateOf(null)

    var customImage: ImageBitmap? by mutableStateOf(null)
        private set
    private var loadedStamp = -1L
    private var loadingStamp = -1L
    private var streamCount = 0
    private var receiverRegistered = false
    private var appContext: Context? = null

    val effectivePreset: WallpaperPreset
        get() = if (preset == WallpaperPreset.CUSTOM && !hasCustomFile) WallpaperPreset.ECLIPSE else preset

    val effectiveScrimPercent: Int
        get() = if (effectivePreset == WallpaperPreset.CUSTOM) {
            (triedScrim ?: scrimOverride.takeIf { it >= 0 } ?: autoScrim).coerceIn(0, WALLPAPER_MAX_SCRIM)
        } else 0

    val canResetToDefault: Boolean
        get() = preset != WallpaperPreset.ECLIPSE || hasCustomFile || scrimOverride >= 0

    /** Kept as field: SharedPreferences holds listeners weakly. */
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == null || key == PREF_PRESET || key == PREF_MOTION || key == PREF_SCRIM_OVERRIDE ||
            key == PREF_AUTO_SCRIM || key == PREF_CUSTOM_STAMP
        ) {
            read(prefs)
        }
    }

    private val powerSaveReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (intent?.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) {
                updatePowerSave(context)
            }
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    @JvmStatic
    fun start(context: Context) {
        val app = context.applicationContext
        appContext = app
        val prefs = PreferenceManager.getDefaultSharedPreferences(app)
        read(prefs)
        prefs.registerOnSharedPreferenceChangeListener(listener)
        updatePowerSave(app)
        if (!receiverRegistered) {
            val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                app.registerReceiver(powerSaveReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                app.registerReceiver(powerSaveReceiver, filter)
            }
            receiverRegistered = true
        }
    }

    @JvmStatic
    fun onStreamStart() {
        streamCount++
        streaming = streamCount > 0
    }

    @JvmStatic
    fun onStreamStop() {
        streamCount = (streamCount - 1).coerceAtLeast(0)
        streaming = streamCount > 0
    }

    fun customFile(context: Context): File = File(File(context.filesDir, DIR_NAME), FILE_NAME)

    private fun read(prefs: SharedPreferences) {
        preset = WallpaperPreset.fromKey(prefs.getString(PREF_PRESET, WallpaperPreset.ECLIPSE.key))
        motionEnabled = prefs.getBoolean(PREF_MOTION, true)
        scrimOverride = prefs.getInt(PREF_SCRIM_OVERRIDE, -1).let { if (it < 0) -1 else it.coerceIn(0, WALLPAPER_MAX_SCRIM) }
        autoScrim = prefs.getInt(PREF_AUTO_SCRIM, 0).coerceIn(0, WALLPAPER_MAX_SCRIM)
        customStamp = prefs.getLong(PREF_CUSTOM_STAMP, 0L)
        val ctx = appContext
        if (ctx != null) {
            hasCustomFile = customFile(ctx).let { it.isFile && it.length() > 0L }
            if (!hasCustomFile || preset != WallpaperPreset.CUSTOM) {
                releaseImageIfUnused()
            }
        }
    }

    private fun releaseImageIfUnused() {
        if (preset != WallpaperPreset.CUSTOM || !hasCustomFile) {
            customImage = null
            loadedStamp = -1L
            loadingStamp = -1L
        }
    }

    private fun updatePowerSave(context: Context) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        powerSave = pm?.isPowerSaveMode == true
    }

    fun selectPreset(context: Context, next: WallpaperPreset) {
        if (next == WallpaperPreset.CUSTOM && !customFile(context).let { it.isFile && it.length() > 0L }) return
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().putString(PREF_PRESET, next.key).apply()
        preset = next
        hasCustomFile = customFile(context).let { it.isFile && it.length() > 0L }
        releaseImageIfUnused()
    }

    fun setMotionEnabled(context: Context, enabled: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(PREF_MOTION, enabled).apply()
        motionEnabled = enabled
    }

    fun setScrimOverride(context: Context, percent: Int) {
        val stored = if (percent < 0) -1 else percent.coerceIn(0, WALLPAPER_MAX_SCRIM)
        PreferenceManager.getDefaultSharedPreferences(context).edit().putInt(PREF_SCRIM_OVERRIDE, stored).apply()
        scrimOverride = stored
    }

    fun resetToDefault(context: Context) {
        val file = customFile(context)
        if (file.exists()) file.delete()
        val temp = File(file.parentFile, TEMP_NAME)
        if (temp.exists()) temp.delete()
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putString(PREF_PRESET, WallpaperPreset.ECLIPSE.key)
            .putInt(PREF_SCRIM_OVERRIDE, -1)
            .putInt(PREF_AUTO_SCRIM, 0)
            .putLong(PREF_CUSTOM_STAMP, 0L)
            .apply()
        triedScrim = null
        preset = WallpaperPreset.ECLIPSE
        scrimOverride = -1
        autoScrim = 0
        customStamp = 0L
        hasCustomFile = false
        releaseImageIfUnused()
    }

    /** Ensures the saved custom bitmap is decoded off the main thread once per [customStamp]. */
    @Composable
    fun EnsureCustomLoaded() {
        val context = LocalContext.current
        val need = preset == WallpaperPreset.CUSTOM && hasCustomFile && loadedStamp != customStamp && loadingStamp != customStamp
        val stamp = customStamp
        LaunchedEffect(need, stamp) {
            if (!need) return@LaunchedEffect
            loadingStamp = stamp
            val bitmap = withContext(Dispatchers.IO) { decodeCustomFile(customFile(context)) }
            if (loadingStamp == stamp) {
                loadingStamp = -1L
                if (bitmap != null) {
                    customImage = bitmap.asImageBitmap()
                    loadedStamp = stamp
                } else {
                    hasCustomFile = false
                    customImage = null
                    loadedStamp = -1L
                }
            }
        }
    }

    /**
     * Copies a SAF-selected photo into app internal storage, safely downsampled and EXIF-rotated,
     * and computes the automatic readability scrim once. Never leaves a corrupt partial file.
     */
    suspend fun importCustomWallpaper(context: Context, uri: Uri): Result<WallpaperAnalysis> =
        withContext(Dispatchers.IO) {
            runCatching {
                val decoded = decodeDownsampledFromUri(context, uri)
                    ?: throw IOException("Could not decode selected image")
                val analysis = analyzeBitmap(decoded)
                val dest = customFile(context)
                val dir = dest.parentFile ?: throw IOException("Missing wallpaper dir")
                if (!dir.exists() && !dir.mkdirs()) throw IOException("Could not create wallpaper dir")
                val tmp = File(dir, TEMP_NAME)
                try {
                    FileOutputStream(tmp).use { out ->
                        if (!decoded.compress(Bitmap.CompressFormat.JPEG, 88, out)) {
                            throw IOException("Could not encode wallpaper")
                        }
                    }
                    if (!tmp.renameTo(dest)) {
                        tmp.copyTo(dest, overwrite = true)
                        tmp.delete()
                    }
                } catch (e: Throwable) {
                    if (tmp.exists()) tmp.delete()
                    decoded.recycle()
                    throw e
                }
                val stamp = System.currentTimeMillis().coerceAtLeast(1L)
                val image = decoded.asImageBitmap()
                withContext(Dispatchers.Main) {
                    PreferenceManager.getDefaultSharedPreferences(context).edit()
                        .putString(PREF_PRESET, WallpaperPreset.CUSTOM.key)
                        .putInt(PREF_AUTO_SCRIM, analysis.autoScrimPercent)
                        .putInt(PREF_SCRIM_OVERRIDE, -1)
                        .putLong(PREF_CUSTOM_STAMP, stamp)
                        .apply()
                    triedScrim = null
                    autoScrim = analysis.autoScrimPercent
                    scrimOverride = -1
                    customStamp = stamp
                    hasCustomFile = true
                    customImage = image
                    loadedStamp = stamp
                    loadingStamp = -1L
                    preset = WallpaperPreset.CUSTOM
                }
                analysis
            }.onFailure {
                LimeLog.warning("Wallpaper import failed: $it")
            }
        }

    internal fun analyzeBitmap(bitmap: Bitmap): WallpaperAnalysis {
        val (tw, th) = computeScaledSize(bitmap.width, bitmap.height, maxLongSide = 128)
        val thumb = if (bitmap.width == tw && bitmap.height == th) bitmap else Bitmap.createScaledBitmap(bitmap, tw, th, true)
        val pixels = IntArray(tw * th)
        return try {
            thumb.getPixels(pixels, 0, tw, 0, 0, tw, th)
            analyzeWallpaperPixels(pixels, tw, th)
        } finally {
            if (thumb !== bitmap) thumb.recycle()
        }
    }

    private fun decodeCustomFile(file: File): Bitmap? {
        if (!file.isFile || file.length() <= 0L) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = BitmapFactory.decodeFile(file.path, opts) ?: return null
            scaleDownIfNeeded(raw, 0)
        } catch (e: OutOfMemoryError) {
            LimeLog.warning("Wallpaper decode OOM: $e")
            null
        } catch (e: Exception) {
            LimeLog.warning("Wallpaper decode failed: $e")
            null
        }
    }

    private fun decodeDownsampledFromUri(context: Context, uri: Uri): Bitmap? {
        val dir = File(context.cacheDir, DIR_NAME).apply { mkdirs() }
        val staged = File(dir, "import_src.tmp")
        return try {
            val copied = copyUriBounded(context, uri, staged, maxBytes = 40L * 1024L * 1024L)
            if (!copied) {
                LimeLog.warning("Wallpaper import: could not read stream for $uri")
                return null
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(staged.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                LimeLog.warning("Wallpaper import: invalid image bounds (${bounds.outWidth}x${bounds.outHeight}) for $uri")
                return null
            }
            val orientation = try {
                ExifInterface(staged.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } catch (_: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = BitmapFactory.decodeFile(staged.path, opts) ?: run {
                LimeLog.warning("Wallpaper import: decodeFile returned null (${bounds.outWidth}x${bounds.outHeight}, sample=${opts.inSampleSize})")
                return null
            }
            scaleDownIfNeeded(raw, orientation)
        } finally {
            if (staged.exists()) staged.delete()
        }
    }

    private fun copyUriBounded(context: Context, uri: Uri, dest: File, maxBytes: Long): Boolean {
        val input = context.contentResolver.openInputStream(uri) ?: return false
        return input.use { src ->
            FileOutputStream(dest).use { out ->
                val buf = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = src.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) throw IOException("Image file exceeds 40 MB limit")
                    out.write(buf, 0, read)
                }
                total > 0L
            }
        }
    }

    private fun scaleDownIfNeeded(raw: Bitmap, exifOrientation: Int): Bitmap {
        val matrix = Matrix()
        when (exifOrientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
        }
        val rotated = exifOrientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            exifOrientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            exifOrientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            exifOrientation == ExifInterface.ORIENTATION_TRANSVERSE
        val orientedW = if (rotated) raw.height else raw.width
        val orientedH = if (rotated) raw.width else raw.height
        val (targetW, targetH) = computeScaledSize(orientedW, orientedH)
        val scale = min(targetW.toFloat() / orientedW.coerceAtLeast(1), targetH.toFloat() / orientedH.coerceAtLeast(1))
        val needsTransform = !matrix.isIdentity || scale < 0.999f
        if (!needsTransform) return raw
        if (scale < 0.999f) matrix.postScale(scale, scale)
        val out = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (out !== raw) raw.recycle()
        return out
    }
}
