package com.limelight.utils

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.Surface
import androidx.preference.PreferenceManager
import com.limelight.BuildConfig
import com.limelight.Game
import com.limelight.binding.video.PerfSample
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.PairingManager
import com.limelight.ui.glass.GlassLook
import com.limelight.ui.glass.GlassSupport
import com.limelight.ui.tint.DockValues
import kotlin.math.roundToInt

/**
 * A pretend PC for UI work without a host: its card opens a stream that walks the loading
 * stages, draws a test picture and brings up the Control Deck, with nothing sent anywhere.
 *
 * Turned on or off from adb, but not in the app that is given out ([allowed]): any other app could do it too.
 * `am start -n <package>/com.limelight.PcView --ez dalbit_debug_pc true`
 * With `--ei dalbit_debug_running <app id>` an app already runs on it, and with
 * `--es dalbit_debug_status good` (or `poor`) the status panel shows a pretend device and network.
 * `--es dalbit_debug_state unknown` (or `offline`, `unpaired`, `online`) is what the PC list knows of it, and with
 * `--ez dalbit_debug_full true` its card has all the buttons of a real PC, which do nothing. With `--activity-single-top` both
 * also change a list that is up, as does `--es dalbit_debug_pcs 1,3,4`: which pretend PCs there are. 1 is the one meant above, the
 * others only stand in the list.
 * `--ei dalbit_debug_notice 6000` says something over the stream every 6 seconds, by itself as in a game.
 * With `--ei dalbit_debug_motion 1` the test picture moves, as a game does; 2 is that picture standing still. `--es dalbit_debug_video <file>` plays a video
 * there instead, which is drawn by a decoder as a real stream is.
 * `--es dalbit_debug_dock shine=55,bend=40` tries other numbers for the glass of the quick menu ([DockValues]).
 * `--ei dalbit_debug_glass 0` draws the screens as Android 11 and older do, 1 as Android 12, 2 as this device can.
 */
object DebugStream {
    const val EXTRA_ENABLE = "dalbit_debug_pc"
    const val PC_UUID = "dalbit-debug-pc"
    private const val PREF = "dalbit_debug_pc"

    private val allowed = BuildConfig.BUILD_TYPE != "kr" && BuildConfig.BUILD_TYPE != "release"

    @JvmStatic
    fun isEnabled(context: Context): Boolean =
        allowed && PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PREF, false)

    /** The app that "runs" on it, 0 for none. */
    @JvmField
    var running = 0

    /** Null: online. */
    private var state: String? = null

    /** Which pretend PCs there are. */
    private var numbers = listOf(1)

    /** Optional per-PC state override (e.g. `1:online,2:offline`). */
    private var perStates: Map<Int, String> = emptyMap()

    /** Hide real paired PCs while DebugStream is enabled (capture mode). */
    @JvmField
    var only = false

    /** All the buttons of a real PC on its card. */
    @JvmField
    var full = false

    /** "good" or "poor": what the status panel shows instead of this device, null for the real values. */
    @Volatile
    var sample: String? = null

    /** A pretend time to the PC for [sample]. */
    fun latency(i: Int): Float = if (sample == "poor") floatArrayOf(31f, 36f, 29f, 52f, 38f, 33f, 61f, 35f, 30f, 44f)[i % 10]
        else floatArrayOf(4f, 4.2f, 5f, 4f, 3.4f, 4f, 4.1f, 6f, 4f, 4f)[i % 10]

    /** Reads the adb switches from PcView's intent; true when it turned the PC on or off. */
    @JvmStatic
    fun applyIntent(context: Context, intent: Intent?): Boolean {
        if (!allowed) return false
        if (intent != null && intent.hasExtra("dalbit_debug_running")) running = intent.getIntExtra("dalbit_debug_running", 0)
        if (intent != null && intent.hasExtra("dalbit_debug_status")) sample = intent.getStringExtra("dalbit_debug_status")
        if (intent != null && intent.hasExtra("dalbit_debug_state")) state = intent.getStringExtra("dalbit_debug_state")
        if (intent != null && intent.hasExtra("dalbit_debug_pcs")) {
            val raw = intent.getStringExtra("dalbit_debug_pcs").orEmpty()
            val nums = ArrayList<Int>()
            val states = LinkedHashMap<Int, String>()
            for (part in raw.split(',')) {
                val trimmed = part.trim()
                if (trimmed.isEmpty()) continue
                val segs = trimmed.split(':')
                val n = segs[0].trim().toIntOrNull() ?: continue
                nums.add(n)
                if (segs.size >= 2 && segs[1].isNotBlank()) states[n] = segs[1].trim()
            }
            if (nums.isNotEmpty()) numbers = nums
            perStates = states
        }
        if (intent != null && intent.hasExtra("dalbit_debug_only")) only = intent.getBooleanExtra("dalbit_debug_only", false)
        if (intent != null && intent.hasExtra("dalbit_debug_full")) full = intent.getBooleanExtra("dalbit_debug_full", false)
        if (intent != null && intent.hasExtra("dalbit_debug_glass")) GlassSupport.most = intent.getIntExtra("dalbit_debug_glass", 2)
        intent?.getStringExtra("dalbit_debug_dock")?.let(DockValues::set)
        if (intent != null && intent.hasExtra("dalbit_debug_motion")) motion = intent.getIntExtra("dalbit_debug_motion", 0)
        intent?.getStringExtra("dalbit_debug_video")?.let { file ->
            // The player can't read where adb puts files, but it can read ours
            video = java.io.File(context.cacheDir, "debug-video").also { java.io.File(file).copyTo(it, overwrite = true) }.path
        }
        if (intent != null && intent.hasExtra("dalbit_debug_image")) {
            val file = intent.getStringExtra("dalbit_debug_image").orEmpty()
            image = if (file.isNotEmpty()) {
                java.io.File(context.cacheDir, "debug-image").also { java.io.File(file).copyTo(it, overwrite = true) }.path
            } else null
        }
        if (intent != null && intent.hasExtra("dalbit_debug_notice")) notices = intent.getIntExtra("dalbit_debug_notice", 0)
        // 0 to 100, as the setting but not stored. Below 0: what is stored
        if (intent != null && intent.hasExtra("dalbit_debug_clear")) GlassLook.tried = intent.getIntExtra("dalbit_debug_clear", -1).takeIf { it >= 0 }
        if (intent == null || !intent.hasExtra(EXTRA_ENABLE)) return false
        val on = intent.getBooleanExtra(EXTRA_ENABLE, false)
        if (!on) {
            only = false
            image = null
            perStates = emptyMap()
        }
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(PREF, on).apply()
        intent.removeExtra(EXTRA_ENABLE)
        return true
    }

    @JvmStatic
    fun isDebugPc(details: ComputerDetails?): Boolean = isDebugPc(details?.uuid)

    /** A private address that stands in for the Debug PC where one is needed (the Profile pill's dot). */
    const val LAN_ADDRESS = "192.168.0.2"

    @JvmStatic
    fun pcs(): List<ComputerDetails> = numbers.map(::pcDetails)

    @JvmStatic
    fun pcDetails(): ComputerDetails = pcDetails(1)

    private fun pcDetails(number: Int): ComputerDetails = ComputerDetails().apply {
        val st = perStates[number] ?: this@DebugStream.state
        uuid = if (number == 1) PC_UUID else "$PC_UUID-$number"
        name = if (number == 1) "Debug PC" else "Debug PC $number"
        state = when (st) {
            "unknown" -> ComputerDetails.State.UNKNOWN
            "offline" -> ComputerDetails.State.OFFLINE
            else -> ComputerDetails.State.ONLINE
        }
        pairState = if (st == "unpaired") PairingManager.PairState.NOT_PAIRED else PairingManager.PairState.PAIRED
        runningGameId = if (number == 1) running else 0
    }

    @JvmStatic
    fun isDebugPc(uuid: String?): Boolean = uuid?.startsWith(PC_UUID) == true

    @JvmStatic
    fun perfSample(fps: Float, bitrateKbps: Int): PerfSample {
        val t = System.currentTimeMillis() / 1000.0
        val wave = (Math.sin(t * 0.7) * Math.cos(t * 0.31)).toFloat()
        return PerfSample("c2.debug.hevc.decoder.low_latency", "2560 × 1600", fps + wave * 2 - 2, fps + wave * 2 - 2,
            fps + wave * 3 - 3, if (wave > 0.8f) 0.4f else 0f, (9 + wave * 5).roundToInt(), 2, 2.1f + wave,
            floatArrayOf(1.9f, 6.4f, 3.2f), bitrateKbps / 1000f * (0.75f + wave * 0.2f), null)
    }

    @JvmStatic
    fun startIntent(context: Context, appName: String, appId: Int): Intent =
        Intent(context, Game::class.java).apply {
            putExtra(Game.EXTRA_DEBUG_STREAM, true)
            putExtra(Game.EXTRA_HOST, "127.0.0.1")
            putExtra(Game.EXTRA_APP_NAME, appName)
            putExtra(Game.EXTRA_PC_NAME, "Debug PC")
            putExtra(Game.EXTRA_PC_UUID, PC_UUID)
            putExtra(Game.EXTRA_UNIQUEID, "0123456789ABCDEF")
            putExtra(Game.EXTRA_APP_ID, appId)
            putStringArrayListExtra(Game.EXTRA_SERVER_COMMANDS, arrayListOf("Example command 1", "예시 명령 2", "Restart Explorer",
                "연결 끊김 보기", "연결 실패 보기"))
        }

    /** The pretend apps: enough to scroll the row, in varied colours (one bright), one without art. */
    private class App(val id: Int, val title: String, val colors: IntArray?)

    private fun rgb3(a: Int, b: Int, c: Int) = intArrayOf(a, b, c)

    private val APPS = listOf(
        App(1, "Debug Game", rgb3(Color.rgb(255, 122, 69), Color.rgb(156, 39, 92), Color.rgb(32, 18, 58))),
        App(2, "Debug Desktop", rgb3(Color.rgb(64, 160, 255), Color.rgb(28, 70, 140), Color.rgb(12, 22, 40))),
        App(3, "No Art App", null),
        App(4, "Teal Monitor", rgb3(Color.rgb(70, 220, 200), Color.rgb(20, 130, 130), Color.rgb(8, 48, 56))),
        App(5, "Bright Puzzle", rgb3(Color.rgb(255, 246, 200), Color.rgb(255, 214, 120), Color.rgb(240, 170, 90))),
        App(6, "Forest Run", rgb3(Color.rgb(140, 220, 90), Color.rgb(40, 120, 60), Color.rgb(12, 40, 20))),
        App(7, "Night Racer", rgb3(Color.rgb(160, 120, 255), Color.rgb(70, 40, 160), Color.rgb(16, 10, 50))),
        App(8, "Red Arena", rgb3(Color.rgb(255, 90, 90), Color.rgb(150, 20, 30), Color.rgb(40, 6, 10))),
        App(9, "Snow Field", rgb3(Color.rgb(250, 252, 255), Color.rgb(200, 220, 240), Color.rgb(140, 170, 200))),
        App(10, "Long Title Strategy Game Of The Year", rgb3(Color.rgb(230, 190, 90), Color.rgb(130, 90, 30), Color.rgb(40, 26, 8))),
        App(11, "Steam Big Picture", rgb3(Color.rgb(90, 140, 200), Color.rgb(30, 50, 90), Color.rgb(10, 16, 30))),
        App(12, "Media Player", rgb3(Color.rgb(255, 150, 200), Color.rgb(160, 50, 120), Color.rgb(40, 10, 36))),
    )

    /** Writes the app list and cover art where AppView and the loading screen look for them. */
    @JvmStatic
    fun ensureApps(context: Context) {
        try {
            val xml = StringBuilder("<root status_code=\"200\">")
            for (app in APPS) {
                xml.append("<App><AppTitle>").append(app.title).append("</AppTitle><ID>")
                    .append(app.id).append("</ID><IsHdrSupported>0</IsHdrSupported></App>")
            }
            xml.append("</root>")
            com.limelight.utils.CacheHelper.openCacheFileForOutput(context.cacheDir, "applist", PC_UUID).use {
                it.write(xml.toString().toByteArray())
            }
            val disk = com.limelight.grid.assets.DiskAssetLoader(context)
            for (app in APPS) {
                val file = disk.getFile(PC_UUID, app.id)
                val colors = app.colors
                if (colors == null) { file.delete(); continue }
                if (file.exists()) continue
                file.parentFile?.mkdirs()
                java.io.FileOutputStream(file).use { coverArt(app.title, colors).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /** Portrait box art like a game's: a bold gradient with the title low down. */
    private fun coverArt(title: String, colors: IntArray): android.graphics.Bitmap {
        val w = 600
        val h = 800
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, w * 0.4f, h.toFloat(), colors, null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null
        p.color = Color.argb(70, 255, 255, 255)
        c.drawCircle(w * 0.72f, h * 0.28f, w * 0.34f, p)
        p.color = Color.argb(45, 0, 0, 0)
        c.drawCircle(w * 0.2f, h * 0.55f, w * 0.26f, p)
        p.color = Color.WHITE
        p.typeface = android.graphics.Typeface.DEFAULT_BOLD
        p.textSize = 68f
        val words = title.uppercase().split(" ")
        var y = minOf(h * 0.78f, h - 48f - (words.size - 1) * 74f)
        for (word in words) { c.drawText(word, 40f, y, p); y += 74f }
        return bmp
    }

    /** Milliseconds from one notice to the next, 0 for none. */
    private var notices = 0

    /** Says something over [game], again and again until that is gone. */
    @JvmStatic
    fun sayNow(game: Game) {
        if (notices <= 0) return
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        main.postDelayed({
            if (!game.isFinishing && !game.isDestroyed) {
                com.limelight.ui.status.Notice.done(game, com.limelight.R.string.game_menu_upload_clipboard)
                sayNow(game)
            }
        }, notices.toLong())
    }

    /** The loading stages as a real connection reports them, a beat apart. */
    @JvmField
    val STAGES = arrayOf(
        "name resolution", "RTSP handshake", "control stream initialization",
        "video stream initialization", "input stream initialization", "control stream establishment",
        "video stream establishment"
    )

    private var video: String? = null
    private var image: String? = null
    private var player: android.media.MediaPlayer? = null

    private fun playVideo(surface: Surface, file: String) {
        if (movedOn === surface) return
        movedOn = surface
        player?.release()
        player = android.media.MediaPlayer().apply {
            try {
                java.io.FileInputStream(file).use { setDataSource(it.fd) }
                setSurface(surface)
                isLooping = true
                prepare()
                start()
            } catch (e: Exception) {
                com.limelight.LimeLog.warning("Debug video: $e")
            }
        }
    }

    /** 1: the test picture moves. 2: it stands still. */
    private var motion = 0
    private var movedOn: Surface? = null

    /** A night drive, more or less: small lights, a bright sign and dark blocks go by at 60 pictures a second until the surface is gone. */
    @androidx.annotation.RequiresApi(26)
    private fun moveTestPicture(surface: Surface) {
        if (movedOn === surface) return
        movedOn = surface
        kotlin.concurrent.thread(name = "DebugPicture") {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val colors = intArrayOf(Color.rgb(255, 200, 90), Color.rgb(90, 200, 255), Color.WHITE, Color.rgb(255, 80, 90), Color.rgb(120, 255, 150))
            while (movedOn === surface && surface.isValid) {
                val canvas = try { surface.lockHardwareCanvas() } catch (e: Exception) { break }
                val w = canvas.width.toFloat()
                val h = canvas.height.toFloat()
                val way = if (motion == 2) h else android.os.SystemClock.uptimeMillis() % 100_000 / 1000f * h * 0.25f
                canvas.drawColor(Color.rgb(20, 26, 44))
                for (i in 0 until 12) {
                    val x = (((i * 0.31f * h - way) % (w * 1.4f)) + w * 1.4f) % (w * 1.4f) - w * 0.2f
                    paint.color = if (i == 5) Color.rgb(250, 250, 240) else Color.rgb(34 + i * 6, 40 + i * 3, 70 - i * 2)
                    canvas.drawRect(x, h * (0.15f + i % 4 * 0.17f), x + h * 0.22f, h, paint)
                }
                for (i in 0 until 60) {
                    val x = (((i * 0.137f * h - way * (1.2f + i % 3 * 0.3f)) % (w * 1.1f)) + w * 1.1f) % (w * 1.1f)
                    paint.color = colors[i % colors.size]
                    canvas.drawCircle(x, h * (0.1f + (i * 37 % 85) / 100f), h * (0.004f + i % 4 * 0.004f), paint)
                }
                try { surface.unlockCanvasAndPost(canvas) } catch (e: Exception) { break }
                if (motion == 2) break
            }
            if (movedOn === surface) movedOn = null
        }
    }

    /** A stand-in picture: a dark gradient with a grid, so overlays read as they would on a game. */
    @JvmStatic
    fun drawTestPicture(surface: Surface?) {
        if (surface == null || !surface.isValid) return
        image?.let { path ->
            val bmp = android.graphics.BitmapFactory.decodeFile(path)
            if (bmp != null) {
                val canvas: Canvas = try { surface.lockCanvas(null) } catch (e: Exception) { bmp.recycle(); return }
                try {
                    val cw = canvas.width.toFloat()
                    val ch = canvas.height.toFloat()
                    val bw = bmp.width.toFloat()
                    val bh = bmp.height.toFloat()
                    val scale = maxOf(cw / bw, ch / bh)
                    val sw = bw * scale
                    val sh = bh * scale
                    val left = (cw - sw) * 0.5f
                    val top = (ch - sh) * 0.5f
                    val dst = android.graphics.RectF(left, top, left + sw, top + sh)
                    canvas.drawColor(Color.BLACK)
                    canvas.drawBitmap(bmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                } finally {
                    surface.unlockCanvasAndPost(canvas)
                    bmp.recycle()
                }
                return
            }
        }
        video?.let { return playVideo(surface, it) }
        if (motion > 0 && android.os.Build.VERSION.SDK_INT >= 26) return moveTestPicture(surface)
        val canvas: Canvas = try { surface.lockCanvas(null) } catch (e: Exception) { return }
        try {
            val w = canvas.width.toFloat()
            val h = canvas.height.toFloat()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 0f, w, h,
                intArrayOf(Color.rgb(28, 52, 78), Color.rgb(64, 40, 70), Color.rgb(24, 70, 52)),
                null, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
            paint.color = Color.argb(40, 255, 255, 255)
            paint.strokeWidth = 2f
            val step = h / 9f
            var x = 0f
            while (x < w) { canvas.drawLine(x, 0f, x, h, paint); x += step }
            var y = 0f
            while (y < h) { canvas.drawLine(0f, y, w, y, paint); y += step }
            paint.color = Color.argb(160, 255, 255, 255)
            paint.textSize = h / 14f
            paint.textAlign = Paint.Align.CENTER
            canvas.drawText("DEBUG STREAM", w / 2f, h / 2f, paint)
            paint.textSize = h / 30f
            canvas.drawText("${canvas.width} x ${canvas.height}", w / 2f, h / 2f + h / 16f, paint)
        } finally {
            surface.unlockCanvasAndPost(canvas)
        }
    }
}
