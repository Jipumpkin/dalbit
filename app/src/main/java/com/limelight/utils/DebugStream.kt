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

    @JvmStatic
    fun pcDetails(): ComputerDetails = ComputerDetails().apply {
        uuid = PC_UUID
        name = "Debug PC"
        state = ComputerDetails.State.ONLINE
        pairState = PairingManager.PairState.PAIRED
    }

    @JvmStatic
    fun startIntent(activity: Activity): Intent = Intent(activity, Game::class.java).apply {
        putExtra(Game.EXTRA_DEBUG_STREAM, true)
        putExtra(Game.EXTRA_HOST, "127.0.0.1")
        putExtra(Game.EXTRA_APP_NAME, "Debug Stream")
        putExtra(Game.EXTRA_PC_NAME, "Debug PC")
        putExtra(Game.EXTRA_PC_UUID, PC_UUID)
        putExtra(Game.EXTRA_UNIQUEID, "0123456789ABCDEF")
        putExtra(Game.EXTRA_APP_ID, 1)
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
