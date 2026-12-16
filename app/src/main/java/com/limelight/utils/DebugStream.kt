package com.limelight.utils

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.Surface
import androidx.preference.PreferenceManager
import com.limelight.Game
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.PairingManager

/**
 * A pretend PC for UI work without a host: its card opens a stream that walks the loading
 * stages, draws a test picture and brings up the Control Deck, with nothing sent anywhere.
 *
 * Turned on or off from adb:
 * `am start -n <package>/com.limelight.PcView --ez dalbit_debug_pc true`
 */
object DebugStream {
    const val EXTRA_ENABLE = "dalbit_debug_pc"
    const val PC_UUID = "dalbit-debug-pc"
    private const val PREF = "dalbit_debug_pc"

    @JvmStatic
    fun isEnabled(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PREF, false)

    /** Reads the adb switch from PcView's intent; true when it changed the setting. */
    @JvmStatic
    fun applyIntent(context: Context, intent: Intent?): Boolean {
        if (intent == null || !intent.hasExtra(EXTRA_ENABLE)) return false
        val on = intent.getBooleanExtra(EXTRA_ENABLE, false)
        PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(PREF, on).apply()
        intent.removeExtra(EXTRA_ENABLE)
        return true
    }

    @JvmStatic
    fun isDebugPc(details: ComputerDetails?): Boolean = details?.uuid == PC_UUID

    /** A private address that stands in for the Debug PC where one is needed (the Profile pill's dot). */
    const val LAN_ADDRESS = "192.168.0.2"

    @JvmStatic
    fun pcDetails(): ComputerDetails = ComputerDetails().apply {
        uuid = PC_UUID
        name = "Debug PC"
        state = ComputerDetails.State.ONLINE
        pairState = PairingManager.PairState.PAIRED
    }

    @JvmStatic
    fun isDebugPc(uuid: String?): Boolean = uuid == PC_UUID

    @JvmStatic
    fun startIntent(activity: Activity, appName: String, appId: Int): Intent =
        Intent(activity, Game::class.java).apply {
            putExtra(Game.EXTRA_DEBUG_STREAM, true)
            putExtra(Game.EXTRA_HOST, "127.0.0.1")
            putExtra(Game.EXTRA_APP_NAME, appName)
            putExtra(Game.EXTRA_PC_NAME, "Debug PC")
            putExtra(Game.EXTRA_PC_UUID, PC_UUID)
            putExtra(Game.EXTRA_UNIQUEID, "0123456789ABCDEF")
            putExtra(Game.EXTRA_APP_ID, appId)
            // The settings preset linked to the pretend app, like a real start
            val preset = com.limelight.profiles.ProfilesManager.getInstance().presetForApp(PC_UUID, null, appId, appName)
            putExtra(Game.EXTRA_SETTINGS_PRESET, preset?.uuid?.toString() ?: "")
        }

    /** The pretend apps: two with cover art (one portrait game, one desktop), one without. */
    private class App(val id: Int, val title: String, val colors: IntArray?)

    private val APPS = listOf(
        App(1, "Debug Game", intArrayOf(Color.rgb(255, 122, 69), Color.rgb(156, 39, 92), Color.rgb(32, 18, 58))),
        App(2, "Debug Desktop", intArrayOf(Color.rgb(64, 160, 255), Color.rgb(28, 70, 140), Color.rgb(12, 22, 40))),
        App(3, "No Art App", null),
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
        var y = h * 0.78f
        for (word in words) { c.drawText(word, 40f, y, p); y += 74f }
        return bmp
    }

    /** The loading stages as a real connection reports them, a beat apart. */
    @JvmField
    val STAGES = arrayOf(
        "name resolution", "RTSP handshake", "control stream initialization",
        "video stream initialization", "input stream initialization", "control stream establishment",
        "video stream establishment"
    )

    /** A stand-in picture: a dark gradient with a grid, so overlays read as they would on a game. */
    @JvmStatic
    fun drawTestPicture(surface: Surface?) {
        if (surface == null || !surface.isValid) return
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
