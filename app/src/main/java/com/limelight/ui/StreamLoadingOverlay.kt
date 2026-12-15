package com.limelight.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import com.limelight.R
import com.limelight.grid.assets.DiskAssetLoader
import java.util.Locale
import java.util.Random

/**
 * Full-screen stream loading screen, after Moonlight V+'s FullscreenProgressOverlay:
 * the game's box art blurred behind a moon that fills as the connection stages pass,
 * the stage text under it and a tip at the bottom. Replaces the old spinner dialog.
 */
class StreamLoadingOverlay(private val activity: Activity) {
    private val root: ViewGroup = activity.findViewById(android.R.id.content)
    private val view: View = LayoutInflater.from(activity).inflate(R.layout.stream_loading_overlay, root, false)
    private val moon: MoonwaxLoaderView = view.findViewById(R.id.loadingMoon)
    private val title: TextView = view.findViewById(R.id.loadingTitle)
    private val message: TextView = view.findViewById(R.id.loadingMessage)
    private val tip: TextView = view.findViewById(R.id.loadingTip)
    private val posterBlur: ImageView = view.findViewById(R.id.loadingPosterBlur)
    private val note: TextView = view.findViewById(R.id.loadingNote)
    private var showing = false

    fun show(titleText: String, messageText: String, pcUuid: String?, appId: Int) {
        if (activity.isFinishing || showing) return
        showing = true
        title.text = titleText
        message.text = messageText
        val tips = activity.resources.getStringArray(R.array.stream_loading_tips)
        tip.text = tips[Random().nextInt(tips.size)]
        note.text = ""
        note.visibility = View.GONE
        // Above the floating button (elevation 9999dp)
        view.elevation = 10000f * activity.resources.displayMetrics.density
        if (view.parent == null) root.addView(view)
        view.alpha = 1f
        view.visibility = View.VISIBLE
        moon.refreshAccentColor()
        moon.resetForShow()
        playEntryAnimation()
        loadPoster(pcUuid, appId)
    }

    fun isShowing() = showing

    /** Adds a line to the note under the stage text. */
    fun addNote(text: String) {
        if (!showing) return
        note.text = if (note.visibility == View.VISIBLE && note.text.isNotEmpty()) "${note.text}\n$text" else text
        note.visibility = View.VISIBLE
    }

    fun setMessage(text: String) = activity.runOnUiThread { setMessageNow(text) }

    private fun setMessageNow(text: String) {
        if (!showing || message.text == text) return
        message.animate().cancel()
        message.text = text
        message.alpha = 0.45f
        message.animate().alpha(1f).setStartDelay(0).setDuration(180).start()
    }

    /** moonlight-common-c stage names move the moon forward (never back). */
    fun setStage(stage: String) = activity.runOnUiThread { setStageNow(stage) }

    private fun setStageNow(stage: String) {
        if (!showing) return
        val name = stage.lowercase(Locale.ROOT)
        val index = when {
            name.contains("platform") || name.contains("name resolution") ||
                name.contains("audio stream initialization") -> 1
            name.contains("rtsp") || name.contains("control stream initialization") -> 2
            name.contains("video stream initialization") || name.contains("input stream initialization") ||
                name.contains("control stream establishment") -> 3
            name.contains("stream establishment") || name.contains("microphone stream initialization") -> 4
            else -> 0
        }
        moon.markStage(index)
    }

    fun markReady() = activity.runOnUiThread { if (showing) moon.markReady() }

    fun dismiss() = activity.runOnUiThread { dismissNow() }

    private fun dismissNow() {
        if (!showing) return
        showing = false
        view.animate().cancel()
        // The loading screen fades to black, then the black fades away to show the stream
        val black = View(activity).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            alpha = 0f
            isClickable = false
            // Above the loading screen (its elevation), or the fade happens out of sight
            elevation = view.elevation + 1f
            outlineProvider = null
        }
        root.addView(black, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT))
        black.animate().alpha(1f).setDuration(BLACK_IN_MS)
            .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
            .withEndAction {
                view.visibility = View.GONE
                posterBlur.setImageDrawable(null)
                root.removeView(view)
                black.animate().alpha(0f).setStartDelay(BLACK_HOLD_MS).setDuration(BLACK_OUT_MS)
                    .setInterpolator(android.view.animation.DecelerateInterpolator())
                    .withEndAction { root.removeView(black) }
                    .start()
            }.start()
    }

    private fun playEntryAnimation() {
        val density = activity.resources.displayMetrics.density
        moon.alpha = 0f; moon.scaleX = 0.94f; moon.scaleY = 0.94f
        moon.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(520)
            .setInterpolator(DecelerateInterpolator(1.6f)).start()
        for ((v, delay) in listOf(title to 110L, message to 180L, note to 260L)) {
            v.alpha = 0f
            v.translationY = 8f * density
            v.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(420)
                .setInterpolator(DecelerateInterpolator()).start()
        }
        tip.alpha = 0f
        tip.animate().alpha(1f).setStartDelay(460).setDuration(520).start()
    }

    private fun loadPoster(pcUuid: String?, appId: Int) {
        if (pcUuid == null) return
        val file = DiskAssetLoader(activity).getFile(pcUuid, appId)
        if (!file.exists()) return
        Thread({
            val bitmap: Bitmap? = try {
                BitmapFactory.decodeFile(file.absolutePath)
            } catch (t: Throwable) {
                null
            }
            if (bitmap != null) {
                activity.runOnUiThread { if (showing) applyPoster(bitmap) }
            }
        }, "LoadingPoster").start()
    }

    private fun applyPoster(bitmap: Bitmap) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            posterBlur.setImageBitmap(bitmap)
            posterBlur.setRenderEffect(RenderEffect.createBlurEffect(60f, 60f, Shader.TileMode.CLAMP))
        } else {
            // No blur API: a tiny copy scaled up reads as a soft backdrop
            posterBlur.setImageBitmap(Bitmap.createScaledBitmap(bitmap, 24, 32, true))
        }
        // Box art is portrait: only the blurred copy, cropped to the full landscape width.
        // A sharp copy in the middle drew a narrow column and its title text ran into ours.
        posterBlur.imageAlpha = 150
        posterBlur.alpha = 0f
        posterBlur.animate().alpha(1f).setDuration(320).start()
    }

    companion object {
        private const val BLACK_IN_MS = 450L
        private const val BLACK_HOLD_MS = 120L
        private const val BLACK_OUT_MS = 700L
        /** moonlight-common-c's stage names ("video stream establishment", ...) in plain words. */
        @JvmStatic
        fun stageLabel(context: android.content.Context, stage: String): String {
            val name = stage.lowercase(Locale.ROOT)
            val res = when {
                name.contains("platform") -> R.string.conn_stage_platform
                name.contains("name resolution") -> R.string.conn_stage_name_resolution
                name.contains("rtsp") -> R.string.conn_stage_rtsp
                name.contains("microphone") -> R.string.conn_stage_microphone
                name.contains("control stream") -> R.string.conn_stage_control
                name.contains("video stream") -> R.string.conn_stage_video
                name.contains("audio stream") -> R.string.conn_stage_audio
                name.contains("input stream") -> R.string.conn_stage_input
                else -> 0
            }
            return if (res != 0) context.getString(res)
                else context.getString(R.string.conn_starting) + " " + stage
        }
    }
}
