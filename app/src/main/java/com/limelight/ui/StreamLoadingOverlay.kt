package com.limelight.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import com.limelight.R
import com.limelight.grid.assets.DiskAssetLoader
import com.limelight.ui.tint.TintDrawable
import java.util.Locale
import java.util.Random
import kotlin.math.min

/**
 * Full-screen stream loading screen. The game's box art, grey and blurred, fills it; a see-through
 * panel slides in from the left with the pixel-D mark (filling as the connection stages pass), the connection info
 * and a tip. Near the end of the connection (its last stage) the D completes, the panel turns
 * black and widens over the whole screen behind a soft edge, so the screen is already black
 * when the stream is up ([dismissIntoStream]); then the black fades away to the stream.
 */
class StreamLoadingOverlay(private val activity: Activity) {
    private val root: ViewGroup = activity.findViewById(android.R.id.content)
    private val view: View = LayoutInflater.from(activity).inflate(R.layout.stream_loading_overlay, root, false)
    private val moon: DalbitLoaderView = view.findViewById(R.id.loadingMoon)
    private val title: TextView = view.findViewById(R.id.loadingTitle)
    private val message: TextView = view.findViewById(R.id.loadingMessage)
    private val tip: TextView = view.findViewById(R.id.loadingTip)
    private val posterBlur: ImageView = view.findViewById(R.id.loadingPosterBlur)
    private val note: TextView = view.findViewById(R.id.loadingNote)
    private val panelBg: LoadingPanelGround = view.findViewById(R.id.loadingPanelBg)
    private val panelCover: SoftEdgeCover = view.findViewById(R.id.loadingPanelCover)
    private val dim: View = view.findViewById(R.id.loadingDim)
    private val panel: View = view.findViewById(R.id.loadingPanel)
    private val info: View = view.findViewById(R.id.loadingInfo)
    private val density = activity.resources.displayMetrics.density
    private var panelWidth = 0
    private var showing = false
    private var finaleStarted = false
    private var covered = false
    private var streamReady = false

    /** Called once the screen is fully black (before the stream shows), e.g. to undo layout tricks. */
    var onScreenBlack: Runnable? = null
    /** Called once all of it is gone and the stream can be seen. */
    var onGone: Runnable? = null
    private val coverColor get() = activity.getColor(R.color.loading_cover)

    private fun screenBlack() {
        val r = onScreenBlack ?: return
        onScreenBlack = null
        r.run()
    }

    /** Space the camera cutout takes at the left; the panel's contents keep clear of it. */
    private var cutoutLeft = 0
    private val panelPadStart by lazy { panel.paddingStart }

    private val tipFits = View.OnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
        val over = bottom - (panel.height - panel.paddingBottom)
        if (over > 0 && tip.lineCount > 0) {
            val lines = min(tip.lineCount, tip.maxLines) - (over + tip.lineHeight - 1) / tip.lineHeight
            tip.post { if (lines > 0) tip.maxLines = lines else tip.visibility = View.INVISIBLE }
        }
    }

    fun show(titleText: String, messageText: String, pcUuid: String?, appId: Int) {
        if (activity.isFinishing || showing) return
        showing = true
        finaleStarted = false
        covered = false
        streamReady = false
        title.text = titleText
        message.text = messageText
        // Large text on a phone may leave the tip fewer lines than it has, or none
        tip.maxLines = TIP_LINES
        tip.visibility = View.VISIBLE
        tip.addOnLayoutChangeListener(tipFits)
        val tips = activity.resources.getStringArray(R.array.stream_loading_tips)
        tip.text = tips[Random().nextInt(tips.size)]
        note.text = ""
        note.visibility = View.GONE
        // Above the floating button (elevation 9999dp)
        view.elevation = 10000f * activity.resources.displayMetrics.density
        if (view.parent == null) root.addView(view)
        // The loading screen spans the whole display, the cutout area too (Game lays out under
        // it while loading); only the panel's contents step aside
        view.setOnApplyWindowInsetsListener { _, insets ->
            val left = if (android.os.Build.VERSION.SDK_INT >= 28)
                insets.displayCutout?.safeInsetLeft ?: 0 else 0
            if (left != cutoutLeft) {
                cutoutLeft = left
                panel.setPaddingRelative(panelPadStart + left, panel.paddingTop, panel.paddingEnd, panel.paddingBottom)
                if (!finaleStarted) sizePanel()
            }
            insets
        }
        view.requestApplyInsets()
        info.background = TintDrawable.card(activity, 26f)
        view.alpha = 1f
        view.visibility = View.VISIBLE
        sizePanel()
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
        // The last stage: finish the mark and cover the screen while the stream comes up
        if (index >= 4) startFinale()
    }

    fun markReady() = activity.runOnUiThread { if (showing) moon.markReady() }

    fun dismiss() = activity.runOnUiThread { dismissNow() }

    /** The stream is up: once the screen is black, the black fades away to the stream. */
    fun dismissIntoStream() = activity.runOnUiThread {
        if (!showing) return@runOnUiThread
        streamReady = true
        if (covered) revealStream() else startFinale()
    }

    private fun startFinale() {
        if (finaleStarted || !showing) return
        finaleStarted = true
        moon.playFinale { coverWithPanel() }
    }

    private fun revealStream() {
        if (!showing) return
        showing = false
        posterBlur.setImageDrawable(null)
        view.animate().cancel()
        view.animate().alpha(0f).setStartDelay(REVEAL_HOLD_MS).setDuration(REVEAL_MS)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                view.visibility = View.GONE
                root.removeView(view)
                onGone?.run()
            }.start()
    }

    /** The panel turns black, then widens over the screen; the black fades to the stream. */
    private fun coverWithPanel() {
        if (!showing) return
        if (panelWidth <= 0 || root.width <= 0) {
            covered = true
            screenBlack()
            if (streamReady) dismissNow()
            return
        }
        for (v in listOf(info, tip)) {
            v.animate().cancel()
            v.animate().alpha(0f).setStartDelay(0).setDuration(220).start()
        }
        panelBg.coverColor = coverColor
        val ground = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = BLACKEN_MS
            addUpdateListener {
                panelBg.solid = it.animatedFraction
                // The D goes into the cover colour with the panel
                moon.setDarken(it.animatedFraction)
            }
        }
        ground.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                if (!showing) return
                // The black panel becomes one shape that widens; its right edge starts sharp and
                // softens as it moves. The solid part runs past the screen so the soft edge leaves too.
                val featherMax = activity.resources.getDimensionPixelSize(R.dimen.loading_panel_edge).toFloat()
                val start = panelWidth.toFloat()
                val reach = root.width + featherMax
                panelCover.color = coverColor
                panelCover.solidWidth = start
                panelCover.feather = 0f
                panelCover.visibility = View.VISIBLE
                panelBg.visibility = View.INVISIBLE
                val ease = android.view.animation.PathInterpolator(0.65f, 0f, 0.35f, 1f)
                val widen = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = EXPAND_MS
                    addUpdateListener {
                        val t = it.animatedValue as Float
                        panelCover.solidWidth = start + (reach - start) * ease.getInterpolation(t)
                        // The edge softens over the first part of the move
                        val s = (t / FEATHER_IN).coerceAtMost(1f)
                        panelCover.feather = featherMax * s * s * (3f - 2f * s)
                    }
                }
                widen.addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (!showing) return
                        covered = true
                        screenBlack()
                        // Black until the stream is up
                        if (streamReady) revealStream()
                    }
                })
                widen.start()
            }
        })
        ground.start()
    }

    /** About a third of the screen, within reason; the whole width on a narrow screen. */
    private fun sizePanel() {
        val screen = if (root.width > 0) root.width else activity.resources.displayMetrics.widthPixels
        val res = activity.resources
        panelWidth = ((screen * 0.34f).toInt()
            .coerceIn(res.getDimensionPixelSize(R.dimen.loading_panel_min),
                res.getDimensionPixelSize(R.dimen.loading_panel_max)) + cutoutLeft)
            .coerceAtMost(screen)
        panel.layoutParams = panel.layoutParams.apply { width = panelWidth }
        panelBg.layoutParams = panelBg.layoutParams.apply { width = panelWidth + panelBg.shadowWidth }
        panelBg.solid = 0f
        panelBg.visibility = View.VISIBLE
        panelCover.visibility = View.GONE
    }

    private fun dismissNow() {
        if (!showing) return
        showing = false
        view.animate().cancel()
        fadeThroughBlack()
    }

    /** The loading screen fades to black, then the black fades away to show the stream. */
    private fun fadeThroughBlack() {
        // The loading screen fades to black, then the black fades away to show the stream
        val black = View(activity).apply {
            setBackgroundColor(coverColor)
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
                screenBlack()
                black.animate().alpha(0f).setStartDelay(BLACK_HOLD_MS).setDuration(BLACK_OUT_MS)
                    .setInterpolator(android.view.animation.DecelerateInterpolator())
                    .withEndAction {
                        root.removeView(black)
                        onGone?.run()
                    }
                    .start()
            }.start()
    }

    /** Far enough left that the panel's shadow is off the screen too. */
    private val hiddenX get() = -(panelWidth + panelBg.shadowWidth).toFloat()

    /** Set when the screen is really on show; until then the entrance waits, poster too. */
    private var entryStarted = false
    private var pendingPoster: Bitmap? = null

    private fun playEntryAnimation() {
        // Start state now; the motion waits for the first frame on screen. Game's onCreate
        // can take long enough that an animation started here would finish unseen.
        entryStarted = false
        pendingPoster = null
        for (v in listOf(panelBg, panel)) {
            v.animate().cancel()
            v.translationX = hiddenX
        }
        for (v in listOf(info, tip)) {
            v.animate().cancel()
            v.alpha = 0f
        }
        moon.alpha = 0f
        // Start in the PC and app lists' night grey, so the window's fade-in never shows a black screen
        dim.animate().cancel()
        dim.alpha = 0f
        view.setBackgroundColor(LIST_GROUND)
        view.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                view.viewTreeObserver.removeOnPreDrawListener(this)
                // Past the window's own fade-in, so the slide is seen from its start
                view.postDelayed({ if (showing) startEntry() }, ENTRY_DELAY_MS)
                return true
            }
        })
    }

    private fun startEntry() {
        entryStarted = true
        pendingPoster?.let { pendingPoster = null; applyPoster(it) }
        // The panel slides in from the left, then its contents appear
        val slide = android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)
        // The grey ground darkens to the loading screen's as the panel comes in
        android.animation.ValueAnimator.ofArgb(LIST_GROUND, LOADING_GROUND).apply {
            duration = SLIDE_MS
            addUpdateListener { view.setBackgroundColor(it.animatedValue as Int) }
        }.start()
        dim.animate().alpha(1f).setDuration(SLIDE_MS).start()
        for (v in listOf(panelBg, panel)) {
            v.animate().cancel()
            v.translationX = hiddenX
            v.animate().translationX(0f).setStartDelay(0).setDuration(SLIDE_MS).setInterpolator(slide).start()
        }
        // The D draws itself in as the panel settles; the text fades up under it
        moon.animate().cancel()
        moon.alpha = 1f
        moon.translationY = 0f
        moon.playAppear(SLIDE_MS - 80)
        for ((v, delay) in listOf(info to SLIDE_MS + 120, tip to SLIDE_MS + 220)) {
            v.animate().cancel()
            v.alpha = 0f
            v.translationY = 10f * density
            v.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(360)
                .setInterpolator(DecelerateInterpolator()).start()
        }
    }

    private fun loadPoster(pcUuid: String?, appId: Int) {
        if (pcUuid == null) return
        val file = DiskAssetLoader(activity).getFile(pcUuid, appId)
        if (!file.exists()) return
        Thread({
            val bitmap: Bitmap? = try {
                GreyBackdrop.load(file)
            } catch (t: Throwable) {
                null
            }
            if (bitmap != null) {
                activity.runOnUiThread {
                    if (!showing) return@runOnUiThread
                    if (entryStarted) applyPoster(bitmap) else pendingPoster = bitmap
                }
            }
        }, "LoadingPoster").start()
    }

    private fun applyPoster(bitmap: Bitmap) {
        posterBlur.setImageBitmap(bitmap)
        // Box art is portrait: only the blurred copy, cropped to the full landscape width.
        // A sharp copy in the middle drew a narrow column and its title text ran into ours.
        posterBlur.imageAlpha = 150
        posterBlur.alpha = 0f
        // As long as the dimming over it, so the screen never brightens and sinks back
        posterBlur.animate().alpha(1f).setDuration(SLIDE_MS).start()
    }

    companion object {
        private const val TIP_LINES = 3
        /** The PC and app lists' night wallpaper, where the loading screen starts. */
        private val LIST_GROUND = Color.rgb(0x11, 0x11, 0x12)
        private val LOADING_GROUND = Color.rgb(0x0E, 0x0E, 0x0E)
        private const val SLIDE_MS = 420L
        private const val ENTRY_DELAY_MS = 160L
        private const val BLACKEN_MS = 260L
        private const val EXPAND_MS = 480L
        /** Share of the widening over which the right edge goes from sharp to fully soft. */
        private const val FEATHER_IN = 0.4f
        private const val REVEAL_HOLD_MS = 60L
        private const val REVEAL_MS = 450L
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
