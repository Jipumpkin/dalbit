package com.limelight.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.limelight.R
import com.limelight.grid.assets.DiskAssetLoader
import com.limelight.ui.tint.TintDrawable
import java.util.Locale
import java.util.Random
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Full-screen stream loading screen (proposal A in `ui-prototype/x1/loading.html`).
 *
 * The game's box art, grey and blurred, fills the display; an adaptive see-through panel slides in
 * from the left in landscape (up to 440dp wide) or from the bottom in portrait (full width, 470dp
 * target height on tablets, inner content capped at 640dp) with the pixel-D mark, 4-stage progress
 * dots, connection info and a tip. Near the end of the connection the D completes, the panel turns
 * black and widens over the screen behind a soft edge (left→right in landscape, bottom→top in
 * portrait), then fades away to the stream.
 *
 * Geometry is recomputed whenever `root` resizes, display cutouts change, or orientation updates.
 */
class StreamLoadingOverlay(private val activity: Activity) {
    private val root: ViewGroup = activity.findViewById(android.R.id.content)
    private val view: View = LayoutInflater.from(activity).inflate(R.layout.stream_loading_overlay, root, false)
    private val moon: DalbitLoaderView = view.findViewById(R.id.loadingMoon)
    private val steps: LoadingStepsView = view.findViewById(R.id.loadingSteps)
    private val title: TextView = view.findViewById(R.id.loadingTitle)
    private val message: TextView = view.findViewById(R.id.loadingMessage)
    private val tip: TextView = view.findViewById(R.id.loadingTip)
    private val posterBlur: ImageView = view.findViewById(R.id.loadingPosterBlur)
    private val note: TextView = view.findViewById(R.id.loadingNote)
    private val panelBg: LoadingPanelGround = view.findViewById(R.id.loadingPanelBg)
    private val panelCover: SoftEdgeCover = view.findViewById(R.id.loadingPanelCover)
    private val dim: View = view.findViewById(R.id.loadingDim)
    private val panel: FrameLayout = view.findViewById(R.id.loadingPanel)
    private val panelContent: LinearLayout = view.findViewById(R.id.loadingPanelContent)
    private val info: View = view.findViewById(R.id.loadingInfo)
    private val density = activity.resources.displayMetrics.density

    private var currentSpec: LoadingLayoutSpec? = null
    private var panelWidth = 0
    private var panelHeight = 0
    private var currentStep = 0
    private var pcName: String? = null
    private var expectedOrientation = Configuration.ORIENTATION_UNDEFINED

    private var showing = false
    private var finaleStarted = false
    private var widenStarted = false
    private var coverPortrait = false
    private var covered = false
    private var streamReady = false
    private var entryStarted = false
    private var pendingPoster: Bitmap? = null
    private var tipGeneration = 0

    private var groundAnimator: ValueAnimator? = null
    private var widenAnimator: ValueAnimator? = null
    private var preDrawListener: ViewTreeObserver.OnPreDrawListener? = null
    private var entryRunnable: Runnable? = null

    /** Called once the screen is fully black (before the stream shows), e.g. to undo layout tricks. */
    var onScreenBlack: Runnable? = null
    /** Called once all of it is gone and the stream can be seen. */
    var onGone: Runnable? = null
    private val coverColor get() = activity.getColor(R.color.loading_cover)

    /** Display cutout insets; the panel's contents step aside from them on every edge. */
    private var cutoutLeft = 0
    private var cutoutRight = 0
    private var cutoutTop = 0
    private var cutoutBottom = 0

    private val rootLayoutListener = View.OnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
        if (!showing) return@OnLayoutChangeListener
        val newW = right - left
        val newH = bottom - top
        val oldW = oldRight - oldLeft
        val oldH = oldBottom - oldTop
        if (newW <= 0 || newH <= 0 || (newW == oldW && newH == oldH)) return@OnLayoutChangeListener
        clearExpectedIfMatched(newW, newH)
        if (!finaleStarted) {
            sizePanel(fromResize = true)
        } else if (!widenStarted) {
            sizePanel(fromResize = true, keepCoverState = true)
        }
    }

    private val tipFits = View.OnLayoutChangeListener { _, _, _, _, bottom, _, _, _, _ ->
        if (!showing || finaleStarted || panelContent.height <= 0) return@OnLayoutChangeListener
        val over = bottom - panelContent.height
        if (over > 0 && tip.lineCount > 0 && tip.lineHeight > 0) {
            val gen = tipGeneration
            val lines = min(tip.lineCount, tip.maxLines) - (over + tip.lineHeight - 1) / tip.lineHeight
            tip.post {
                if (!showing || finaleStarted || gen != tipGeneration) return@post
                if (lines > 0) tip.maxLines = lines else tip.visibility = View.INVISIBLE
            }
        }
    }

    fun show(titleText: String, messageText: String, pcUuid: String?, appId: Int) =
        show(titleText, messageText, pcUuid, appId, null, Configuration.ORIENTATION_UNDEFINED)

    @JvmOverloads
    fun show(
        titleText: String,
        messageText: String,
        pcUuid: String?,
        appId: Int,
        pcNameText: String?,
        expectedOrientation: Int = Configuration.ORIENTATION_UNDEFINED,
    ) {
        if (activity.isFinishing || showing) return
        showing = true
        finaleStarted = false
        widenStarted = false
        covered = false
        streamReady = false
        currentStep = 0
        pcName = pcNameText?.takeIf { it.isNotBlank() }
        this.expectedOrientation = expectedOrientation

        title.text = titleText
        message.text = formatMessage(messageText)
        resetTip()
        tip.addOnLayoutChangeListener(tipFits)
        val tips = activity.resources.getStringArray(R.array.stream_loading_tips)
        tip.text = tips[Random().nextInt(tips.size)]
        note.text = ""
        note.visibility = View.GONE
        steps.reset()

        // Above the floating button (elevation 9999dp)
        view.elevation = 10000f * density
        if (view.parent == null) root.addView(view)
        root.removeOnLayoutChangeListener(rootLayoutListener)
        root.addOnLayoutChangeListener(rootLayoutListener)

        // The loading screen spans the whole display, the cutout area too (Game lays out under
        // it while loading); only the panel's contents step aside.
        view.setOnApplyWindowInsetsListener { _, insets ->
            val l = if (Build.VERSION.SDK_INT >= 28) insets.displayCutout?.safeInsetLeft ?: 0 else 0
            val r = if (Build.VERSION.SDK_INT >= 28) insets.displayCutout?.safeInsetRight ?: 0 else 0
            val t = if (Build.VERSION.SDK_INT >= 28) insets.displayCutout?.safeInsetTop ?: 0 else 0
            val b = if (Build.VERSION.SDK_INT >= 28) insets.displayCutout?.safeInsetBottom ?: 0 else 0
            if (l != cutoutLeft || r != cutoutRight || t != cutoutTop || b != cutoutBottom) {
                cutoutLeft = l
                cutoutRight = r
                cutoutTop = t
                cutoutBottom = b
                if (showing && !widenStarted) {
                    sizePanel(fromResize = entryStarted, keepCoverState = finaleStarted)
                }
            }
            insets
        }
        view.requestApplyInsets()
        info.background = TintDrawable.card(activity, 26f)
        view.alpha = 1f
        view.visibility = View.VISIBLE
        if (root.width > 0 && root.height > 0) {
            clearExpectedIfMatched(root.width, root.height)
        }
        sizePanel(fromResize = false)
        moon.refreshAccentColor()
        moon.resetForShow()
        playEntryAnimation()
        loadPoster(pcUuid, appId)
    }

    /** Called when [activity] receives `onConfigurationChanged` while loading. */
    fun onOrientationChanged(expectedOrientation: Int = Configuration.ORIENTATION_UNDEFINED) {
        if (!showing) return
        this.expectedOrientation = expectedOrientation
        if (root.width > 0 && root.height > 0) {
            clearExpectedIfMatched(root.width, root.height)
        }
        if (!widenStarted) {
            sizePanel(fromResize = entryStarted, keepCoverState = finaleStarted)
        }
    }

    fun isShowing() = showing

    /** Adds a line to the note under the stage text. */
    fun addNote(text: String) {
        if (!showing) return
        note.text = if (note.visibility == View.VISIBLE && note.text.isNotEmpty()) "${note.text}\n$text" else text
        note.visibility = View.VISIBLE
        if (!finaleStarted) sizePanel(fromResize = entryStarted)
    }

    fun setMessage(text: String) = activity.runOnUiThread { setMessageNow(text) }

    private fun setMessageNow(text: String) {
        if (!showing) return
        val formatted = formatMessage(text)
        if (message.text == formatted) return
        message.animate().cancel()
        message.text = formatted
        if (!animationsEnabled()) {
            message.alpha = 1f
            return
        }
        message.alpha = 0.45f
        message.animate().alpha(1f).setStartDelay(0).setDuration(180).start()
    }

    private fun formatMessage(text: String): String {
        val host = pcName ?: return text
        if (text.isBlank()) return host
        val prefix = "$host · "
        return if (text.startsWith(prefix)) text else prefix + text
    }

    /** moonlight-common-c stage names move the moon and step dots forward (never back). */
    fun setStage(stage: String) = activity.runOnUiThread { setStageNow(stage) }

    private fun setStageNow(stage: String) {
        if (!showing) return
        val index = stageIndex(stage)
        if (index > currentStep) {
            currentStep = index
            steps.setStep(currentStep, animate = animationsEnabled())
        }
        moon.markStage(index)
        // The last stage: finish the mark and cover the screen while the stream comes up
        if (index >= 4) startFinale()
    }

    fun markReady() = activity.runOnUiThread {
        if (!showing) return@runOnUiThread
        currentStep = LoadingStepsView.STEP_COUNT
        steps.setStep(LoadingStepsView.STEP_COUNT, animate = animationsEnabled())
        moon.markReady()
    }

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
        currentStep = LoadingStepsView.STEP_COUNT
        steps.setStep(LoadingStepsView.STEP_COUNT, animate = animationsEnabled())
        moon.playFinale { coverWithPanel() }
    }

    private fun screenBlack() {
        val r = onScreenBlack ?: return
        onScreenBlack = null
        r.run()
    }

    private fun animationsEnabled() = DalbitLoaderView.animationsEnabled(activity)

    private fun clearExpectedIfMatched(w: Int, h: Int) {
        if (expectedOrientation == Configuration.ORIENTATION_LANDSCAPE && w >= h) {
            expectedOrientation = Configuration.ORIENTATION_UNDEFINED
        } else if (expectedOrientation == Configuration.ORIENTATION_PORTRAIT && h > w) {
            expectedOrientation = Configuration.ORIENTATION_UNDEFINED
        }
    }

    private fun resetTip() {
        tipGeneration++
        tip.maxLines = TIP_LINES
        tip.visibility = View.VISIBLE
    }

    private fun cleanupListenersAndAnimators() {
        preDrawListener?.let { listener ->
            if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnPreDrawListener(listener)
        }
        preDrawListener = null
        entryRunnable?.let { view.removeCallbacks(it) }
        entryRunnable = null
        groundAnimator?.cancel()
        groundAnimator = null
        widenAnimator?.cancel()
        widenAnimator = null
        root.removeOnLayoutChangeListener(rootLayoutListener)
        tip.removeOnLayoutChangeListener(tipFits)
        view.setOnApplyWindowInsetsListener(null)
    }

    private fun revealStream() {
        if (!showing) return
        showing = false
        posterBlur.setImageDrawable(null)
        view.animate().cancel()
        if (!animationsEnabled()) {
            cleanupListenersAndAnimators()
            view.visibility = View.GONE
            root.removeView(view)
            onGone?.run()
            return
        }
        view.animate().alpha(0f).setStartDelay(REVEAL_HOLD_MS).setDuration(REVEAL_MS)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                cleanupListenersAndAnimators()
                view.visibility = View.GONE
                root.removeView(view)
                onGone?.run()
            }.start()
    }

    /** The panel turns black, then widens over the screen; the black fades to the stream. */
    private fun coverWithPanel() {
        if (!showing) return
        val span = if (currentSpec?.isPortrait == true) root.height else root.width
        if (panelWidth <= 0 || panelHeight <= 0 || span <= 0) {
            covered = true
            screenBlack()
            if (streamReady) dismissNow()
            return
        }
        if (!animationsEnabled()) {
            for (v in listOf(info, tip, steps)) {
                v.animate().cancel()
                v.alpha = 0f
            }
            panelBg.coverColor = coverColor
            panelBg.solid = 1f
            moon.setDarken(1f)
            covered = true
            screenBlack()
            if (streamReady) revealStream()
            return
        }
        for (v in listOf(info, tip, steps)) {
            v.animate().cancel()
            v.animate().alpha(0f).setStartDelay(0).setDuration(220).start()
        }
        panelBg.coverColor = coverColor
        groundAnimator?.cancel()
        val ground = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = BLACKEN_MS
            addUpdateListener {
                panelBg.solid = it.animatedFraction
                // The D goes into the cover colour with the panel
                moon.setDarken(it.animatedFraction)
            }
        }
        ground.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                groundAnimator = null
                if (!showing) return
                startWidenCover()
            }
        })
        groundAnimator = ground
        ground.start()
    }

    private fun startWidenCover() {
        if (!showing) return
        val spec = currentSpec ?: return
        widenStarted = true
        coverPortrait = spec.isPortrait
        val featherMax = activity.resources.getDimensionPixelSize(R.dimen.loading_panel_edge).toFloat()
        val start = if (coverPortrait) panelHeight.toFloat() else panelWidth.toFloat()
        panelCover.direction = spec.coverDirection
        panelCover.color = coverColor
        panelCover.solidWidth = start
        panelCover.feather = 0f
        panelCover.visibility = View.VISIBLE
        panelBg.visibility = View.INVISIBLE

        val ease = PathInterpolator(0.65f, 0f, 0.35f, 1f)
        widenAnimator?.cancel()
        val widen = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = EXPAND_MS
            addUpdateListener {
                val t = it.animatedValue as Float
                // Compute reach live so mid-expand resizes/rotations still cover the whole display
                val liveSpan = if (coverPortrait) root.height else root.width
                val reach = liveSpan + featherMax
                panelCover.solidWidth = start + (reach - start) * ease.getInterpolation(t)
                // The edge softens over the first part of the move
                val s = (t / FEATHER_IN).coerceAtMost(1f)
                panelCover.feather = featherMax * s * s * (3f - 2f * s)
            }
        }
        widen.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                widenAnimator = null
                if (!showing) return
                covered = true
                screenBlack()
                // Black until the stream is up
                if (streamReady) revealStream()
            }
        })
        widenAnimator = widen
        widen.start()
    }

    /** Recomputes and applies panel sizing, padding, typography, mark size, and axis. */
    private fun sizePanel(fromResize: Boolean = false, keepCoverState: Boolean = false) {
        val dm = activity.resources.displayMetrics
        val screenW = if (root.width > 0) root.width else dm.widthPixels
        val screenH = if (root.height > 0) root.height else dm.heightPixels
        val res = activity.resources
        val spec = computeLayoutSpec(
            screenW = screenW,
            screenH = screenH,
            density = density,
            cutoutLeft = cutoutLeft,
            cutoutRight = cutoutRight,
            cutoutTop = cutoutTop,
            cutoutBottom = cutoutBottom,
            expectedOrientation = expectedOrientation,
            minLandPanelW = res.getDimensionPixelSize(R.dimen.loading_panel_min),
            maxLandPanelW = res.getDimensionPixelSize(R.dimen.loading_panel_max),
            landPadSide = res.getDimensionPixelSize(R.dimen.loading_panel_pad_side),
            landPadTop = res.getDimensionPixelSize(R.dimen.loading_panel_pad_top),
            landPadBottom = res.getDimensionPixelSize(R.dimen.loading_panel_pad_bottom),
            portTargetHeight = res.getDimensionPixelSize(R.dimen.loading_panel_port_height),
            portPadSide = res.getDimensionPixelSize(R.dimen.loading_panel_port_pad_side),
            portPadTop = res.getDimensionPixelSize(R.dimen.loading_panel_port_pad_top),
            portPadBottom = res.getDimensionPixelSize(R.dimen.loading_panel_port_pad_bottom),
            portMaxContent = res.getDimensionPixelSize(R.dimen.loading_panel_port_max_content),
            markMin = res.getDimensionPixelSize(R.dimen.loading_mark_min),
            markLandMax = res.getDimensionPixelSize(R.dimen.loading_mark_max),
            markPortMax = res.getDimensionPixelSize(R.dimen.loading_mark_port_max),
            infoTopLand = res.getDimensionPixelSize(R.dimen.loading_info_top),
            infoTopPort = res.getDimensionPixelSize(R.dimen.loading_info_port_top),
            infoPadVertLand = res.getDimensionPixelSize(R.dimen.loading_info_pad),
            infoPadSideLand = res.getDimensionPixelSize(R.dimen.loading_info_pad_side),
            infoPadVertPort = res.getDimensionPixelSize(R.dimen.loading_info_port_pad),
            infoPadSidePort = res.getDimensionPixelSize(R.dimen.loading_info_port_pad_side),
            titleSizeLandPx = res.getDimension(R.dimen.loading_title_size),
            titleSizePortPx = res.getDimension(R.dimen.loading_title_port_size),
            stageSizeLandPx = res.getDimension(R.dimen.loading_text_size),
            stageSizePortPx = res.getDimension(R.dimen.loading_text_port_size),
            noteSizeLandPx = res.getDimension(R.dimen.loading_note_size),
            noteSizePortPx = res.getDimension(R.dimen.loading_note_port_size),
            tipSizeLandPx = res.getDimension(R.dimen.loading_tip_size),
            tipSizePortPx = res.getDimension(R.dimen.loading_tip_port_size),
            scaledDensity = dm.scaledDensity,
        )

        val prevPortrait = currentSpec?.isPortrait
        val axisChanged = prevPortrait != null && prevPortrait != spec.isPortrait

        // Reset tip lines before measuring portrait natural height so widening/growing restores lines
        if (!keepCoverState) resetTip()

        panel.setPadding(spec.padStart, spec.padTop, spec.padEnd, spec.padBottom)
        (panelContent.layoutParams as FrameLayout.LayoutParams).apply {
            width = spec.contentWidth
            height = if (spec.isPortrait) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT
            gravity = Gravity.CENTER_HORIZONTAL
            panelContent.layoutParams = this
        }
        moon.targetHeightPx = spec.markHeight
        (steps.layoutParams as LinearLayout.LayoutParams).apply {
            bottomMargin = spec.stepsBottomMargin
            steps.layoutParams = this
        }
        (info.layoutParams as LinearLayout.LayoutParams).apply {
            topMargin = spec.infoTopMargin
            info.layoutParams = this
        }
        info.setPadding(spec.infoPadSide, spec.infoPadVert, spec.infoPadSide, spec.infoPadVert)
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, spec.titleSizePx)
        message.setTextSize(TypedValue.COMPLEX_UNIT_PX, spec.stageSizePx)
        note.setTextSize(TypedValue.COMPLEX_UNIT_PX, spec.noteSizePx)
        tip.setTextSize(TypedValue.COMPLEX_UNIT_PX, spec.tipSizePx)

        val resolvedPanelHeight = if (spec.isPortrait) {
            panel.measure(
                View.MeasureSpec.makeMeasureSpec(screenW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(spec.maxPanelHeight, View.MeasureSpec.AT_MOST),
            )
            panel.measuredHeight.coerceIn(spec.minPanelHeight, spec.maxPanelHeight)
        } else {
            screenH
        }

        // Now that the final panel height is known, let the Spacer pin the tip to the bottom
        if (spec.isPortrait) {
            (panelContent.layoutParams as FrameLayout.LayoutParams).apply {
                height = ViewGroup.LayoutParams.MATCH_PARENT
                panelContent.layoutParams = this
            }
        }

        panelWidth = spec.panelWidth
        panelHeight = resolvedPanelHeight
        val shadow = panelBg.shadowWidth
        val resolvedSpec = spec.copy(
            panelHeight = resolvedPanelHeight,
            hiddenX = if (spec.isPortrait) 0f else -(panelWidth + shadow).toFloat(),
            hiddenY = if (spec.isPortrait) (panelHeight + shadow).toFloat() else 0f,
        )
        currentSpec = resolvedSpec

        (panel.layoutParams as FrameLayout.LayoutParams).apply {
            width = if (resolvedSpec.isPortrait) ViewGroup.LayoutParams.MATCH_PARENT else resolvedSpec.panelWidth
            height = if (resolvedSpec.isPortrait) resolvedSpec.panelHeight else ViewGroup.LayoutParams.MATCH_PARENT
            gravity = if (resolvedSpec.isPortrait) Gravity.BOTTOM or Gravity.START else Gravity.TOP or Gravity.START
            panel.layoutParams = this
        }
        panelBg.fromBottom = resolvedSpec.isPortrait
        (panelBg.layoutParams as FrameLayout.LayoutParams).apply {
            width = if (resolvedSpec.isPortrait) ViewGroup.LayoutParams.MATCH_PARENT else resolvedSpec.panelWidth + shadow
            height = if (resolvedSpec.isPortrait) resolvedSpec.panelHeight + shadow else ViewGroup.LayoutParams.MATCH_PARENT
            gravity = if (resolvedSpec.isPortrait) Gravity.BOTTOM or Gravity.START else Gravity.TOP or Gravity.START
            panelBg.layoutParams = this
        }
        if (!keepCoverState) {
            panelBg.solid = 0f
            panelBg.visibility = View.VISIBLE
            panelCover.visibility = View.GONE
        }

        if (fromResize) {
            if (!entryStarted) {
                for (v in listOf(panelBg, panel)) {
                    v.animate().cancel()
                    v.translationX = resolvedSpec.hiddenX
                    v.translationY = resolvedSpec.hiddenY
                }
            } else if (axisChanged || !keepCoverState) {
                for (v in listOf(panelBg, panel)) {
                    v.animate().cancel()
                    v.translationX = 0f
                    v.translationY = 0f
                }
            }
        }
    }

    private fun dismissNow() {
        if (!showing) return
        showing = false
        view.animate().cancel()
        fadeThroughBlack()
    }

    /** The loading screen fades to black, then the black fades away to show the stream. */
    private fun fadeThroughBlack() {
        if (!animationsEnabled()) {
            cleanupListenersAndAnimators()
            view.visibility = View.GONE
            posterBlur.setImageDrawable(null)
            root.removeView(view)
            screenBlack()
            onGone?.run()
            return
        }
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
            .setInterpolator(AccelerateDecelerateInterpolator())
            .withEndAction {
                cleanupListenersAndAnimators()
                view.visibility = View.GONE
                posterBlur.setImageDrawable(null)
                root.removeView(view)
                screenBlack()
                black.animate().alpha(0f).setStartDelay(BLACK_HOLD_MS).setDuration(BLACK_OUT_MS)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction {
                        root.removeView(black)
                        onGone?.run()
                    }
                    .start()
            }.start()
    }

    private fun playEntryAnimation() {
        entryStarted = false
        pendingPoster = null
        if (!animationsEnabled()) {
            startEntry()
            return
        }
        val spec = currentSpec
        for (v in listOf(panelBg, panel)) {
            v.animate().cancel()
            v.translationX = spec?.hiddenX ?: 0f
            v.translationY = spec?.hiddenY ?: 0f
        }
        for (v in listOf(info, tip, steps)) {
            v.animate().cancel()
            v.alpha = 0f
        }
        moon.alpha = 0f
        dim.animate().cancel()
        dim.alpha = 0f
        val listener = object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnPreDrawListener(this)
                preDrawListener = null
                // Past the window's own fade-in, so the slide is seen from its start
                val runnable = Runnable {
                    entryRunnable = null
                    if (showing) startEntry()
                }
                entryRunnable = runnable
                view.postDelayed(runnable, ENTRY_DELAY_MS)
                return true
            }
        }
        preDrawListener = listener
        view.viewTreeObserver.addOnPreDrawListener(listener)
    }

    private fun startEntry() {
        entryStarted = true
        pendingPoster?.let { pendingPoster = null; applyPoster(it) }
        val spec = currentSpec
        if (!animationsEnabled()) {
            dim.animate().cancel()
            dim.alpha = 1f
            for (v in listOf(panelBg, panel)) {
                v.animate().cancel()
                v.translationX = 0f
                v.translationY = 0f
            }
            moon.animate().cancel()
            moon.alpha = 1f
            moon.translationY = 0f
            moon.playAppear(0)
            for (v in listOf(info, tip, steps)) {
                v.animate().cancel()
                v.alpha = 1f
                v.translationY = 0f
            }
            return
        }
        // The panel slides in from its attached edge, then its contents appear
        val slide = PathInterpolator(0.2f, 0f, 0f, 1f)
        dim.animate().alpha(1f).setDuration(SLIDE_MS).start()
        val startX = spec?.hiddenX ?: 0f
        val startY = spec?.hiddenY ?: 0f
        for (v in listOf(panelBg, panel)) {
            v.animate().cancel()
            v.translationX = startX
            v.translationY = startY
            v.animate().translationX(0f).translationY(0f).setStartDelay(0).setDuration(SLIDE_MS)
                .setInterpolator(slide).start()
        }
        // The D draws itself in as the panel settles; dots and text fade up with it
        moon.animate().cancel()
        moon.alpha = 1f
        moon.translationY = 0f
        moon.playAppear(SLIDE_MS - 80)
        steps.animate().cancel()
        steps.alpha = 0f
        steps.translationY = 0f
        steps.animate().alpha(1f).setStartDelay(120).setDuration(300)
            .setInterpolator(DecelerateInterpolator()).start()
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
        // Box art is portrait: only the blurred copy, cropped to the full display width.
        posterBlur.imageAlpha = 150
        if (!animationsEnabled()) {
            posterBlur.animate().cancel()
            posterBlur.alpha = 1f
            return
        }
        posterBlur.alpha = 0f
        // As long as the dimming over it, so the screen never brightens and sinks back
        posterBlur.animate().alpha(1f).setDuration(SLIDE_MS).start()
    }

    /** Pure layout result for unit-testing landscape, portrait, split-screen, cutouts, and pre-rotation. */
    internal data class LoadingLayoutSpec(
        val isPortrait: Boolean,
        val panelWidth: Int,
        val panelHeight: Int,
        val minPanelHeight: Int,
        val maxPanelHeight: Int,
        val contentWidth: Int,
        val padStart: Int,
        val padTop: Int,
        val padEnd: Int,
        val padBottom: Int,
        val markHeight: Int,
        val stepsBottomMargin: Int,
        val infoTopMargin: Int,
        val infoPadVert: Int,
        val infoPadSide: Int,
        val titleSizePx: Float,
        val stageSizePx: Float,
        val noteSizePx: Float,
        val tipSizePx: Float,
        val coverDirection: SoftEdgeCover.Direction,
        val exitDirection: SoftEdgeCover.Direction,
        val hiddenX: Float,
        val hiddenY: Float,
    )

    companion object {
        private const val TIP_LINES = 3
        private const val SLIDE_MS = 420L
        private const val ENTRY_DELAY_MS = 160L
        private const val BLACKEN_MS = 260L
        private const val EXPAND_MS = 480L
        /** Share of the widening over which the leading edge goes from sharp to fully soft. */
        private const val FEATHER_IN = 0.4f
        private const val REVEAL_HOLD_MS = 60L
        private const val REVEAL_MS = 450L
        private const val BLACK_IN_MS = 450L
        private const val BLACK_HOLD_MS = 120L
        private const val BLACK_OUT_MS = 700L
        private const val COMPACT_WIDTH_DP = 600f
        private const val LAND_PANEL_RATIO = 0.34f
        private const val PORT_TARGET_RATIO = 0.55f
        private const val PORT_MAX_RATIO = 0.72f
        private const val MARK_PANEL_CAP_RATIO = 0.24f

        internal fun stageIndex(stage: String): Int {
            val name = stage.lowercase(Locale.ROOT)
            return when {
                name.contains("platform") || name.contains("name resolution") ||
                    name.contains("audio stream initialization") -> 1
                name.contains("rtsp") || name.contains("control stream initialization") -> 2
                name.contains("video stream initialization") || name.contains("input stream initialization") ||
                    name.contains("control stream establishment") -> 3
                name.contains("stream establishment") || name.contains("microphone stream initialization") -> 4
                else -> 0
            }
        }

        internal fun exitDirectionForSize(width: Int, height: Int): SoftEdgeCover.Direction =
            if (height > width) SoftEdgeCover.Direction.FROM_TOP else SoftEdgeCover.Direction.FROM_RIGHT

        internal fun computeLayoutSpec(
            screenW: Int,
            screenH: Int,
            density: Float,
            cutoutLeft: Int,
            cutoutRight: Int,
            cutoutTop: Int,
            cutoutBottom: Int,
            expectedOrientation: Int,
            minLandPanelW: Int,
            maxLandPanelW: Int,
            landPadSide: Int,
            landPadTop: Int,
            landPadBottom: Int,
            portTargetHeight: Int,
            portPadSide: Int,
            portPadTop: Int,
            portPadBottom: Int,
            portMaxContent: Int,
            markMin: Int,
            markLandMax: Int,
            markPortMax: Int,
            infoTopLand: Int,
            infoTopPort: Int,
            infoPadVertLand: Int,
            infoPadSideLand: Int,
            infoPadVertPort: Int,
            infoPadSidePort: Int,
            titleSizeLandPx: Float,
            titleSizePortPx: Float,
            stageSizeLandPx: Float,
            stageSizePortPx: Float,
            noteSizeLandPx: Float,
            noteSizePortPx: Float,
            tipSizeLandPx: Float,
            tipSizePortPx: Float,
            scaledDensity: Float = density,
            shadowSize: Int = (48f * density).toInt(),
        ): LoadingLayoutSpec {
            val safeW = screenW.coerceAtLeast(1)
            val safeH = screenH.coerceAtLeast(1)
            val isPortrait = when (expectedOrientation) {
                Configuration.ORIENTATION_LANDSCAPE -> false
                Configuration.ORIENTATION_PORTRAIT -> true
                else -> safeH > safeW
            }
            val effectiveW = when {
                expectedOrientation == Configuration.ORIENTATION_LANDSCAPE && safeH > safeW -> safeH
                expectedOrientation == Configuration.ORIENTATION_PORTRAIT && safeW > safeH -> safeH
                else -> safeW
            }
            val effectiveH = when {
                expectedOrientation == Configuration.ORIENTATION_LANDSCAPE && safeH > safeW -> safeW
                expectedOrientation == Configuration.ORIENTATION_PORTRAIT && safeW > safeH -> safeW
                else -> safeH
            }
            // Narrow split-screen panes on a tablet should use compact portrait metrics, not sw600dp paddings
            val compact = isPortrait && (safeW / density) < COMPACT_WIDTH_DP

            val panelWidth = if (isPortrait) {
                safeW
            } else {
                ((effectiveW * LAND_PANEL_RATIO).toInt()
                    .coerceIn(minLandPanelW, maxLandPanelW) + cutoutLeft)
                    .coerceAtMost(safeW)
            }

            val basePadStart = when {
                !isPortrait -> landPadSide
                compact -> minOf(portPadSide, (24f * density).roundToInt())
                else -> portPadSide
            }
            val basePadEnd = basePadStart
            val basePadTop = when {
                !isPortrait -> landPadTop
                compact -> minOf(portPadTop, (24f * density).roundToInt())
                else -> portPadTop
            }
            val basePadBottom = when {
                !isPortrait -> landPadBottom
                compact -> minOf(portPadBottom, (20f * density).roundToInt())
                else -> portPadBottom
            }

            val padStart = basePadStart + cutoutLeft
            val padEnd = basePadEnd + if (isPortrait) cutoutRight else 0
            val padTop = basePadTop
            val padBottom = basePadBottom + cutoutBottom

            val portTargetPref = if (compact) minOf(portTargetHeight, (340f * density).roundToInt()) else portTargetHeight
            val minPanelH = if (isPortrait) {
                minOf(portTargetPref, (effectiveH * PORT_TARGET_RATIO).toInt()).coerceAtLeast(1)
            } else {
                safeH
            }
            val maxPanelH = if (isPortrait) {
                val availH = (safeH - cutoutTop).coerceAtLeast(minPanelH)
                minOf(availH, maxOf(minPanelH, (safeH * PORT_MAX_RATIO).toInt()))
            } else {
                safeH
            }

            val innerAvailW = (safeW - padStart - padEnd).coerceAtLeast(1)
            val contentWidth = if (isPortrait) minOf(innerAvailW, portMaxContent) else ViewGroup.LayoutParams.MATCH_PARENT

            val shortSide = minOf(effectiveW, effectiveH)
            val rawMark = (shortSide * DalbitLoaderView.MARK_HEIGHT_RATIO).roundToInt()
            val markMax = when {
                !isPortrait -> markLandMax
                compact -> minOf(markPortMax, (60f * density).roundToInt())
                else -> markPortMax
            }
            val markCapForPanel = ((if (isPortrait) minPanelH else effectiveH) * MARK_PANEL_CAP_RATIO).roundToInt()
                .coerceAtLeast(markMin)
            val markHeight = rawMark.coerceIn(markMin, minOf(markMax, markCapForPanel))

            val stepsBottomMargin = when {
                !isPortrait -> ((if ((effectiveW / density) < COMPACT_WIDTH_DP) 6f else 8f) * density).roundToInt()
                compact -> (8f * density).roundToInt()
                else -> (10f * density).roundToInt()
            }
            val infoTop = when {
                !isPortrait -> infoTopLand
                compact -> minOf(infoTopPort, (16f * density).roundToInt())
                else -> infoTopPort
            }
            val infoPadVert = when {
                !isPortrait -> infoPadVertLand
                compact -> minOf(infoPadVertPort, (14f * density).roundToInt())
                else -> infoPadVertPort
            }
            val infoPadSide = when {
                !isPortrait -> infoPadSideLand
                compact -> minOf(infoPadSidePort, (16f * density).roundToInt())
                else -> infoPadSidePort
            }

            val titlePx = when {
                !isPortrait -> titleSizeLandPx
                compact -> minOf(titleSizePortPx, 18f * scaledDensity)
                else -> titleSizePortPx
            }
            val stagePx = when {
                !isPortrait -> stageSizeLandPx
                compact -> minOf(stageSizePortPx, 13f * scaledDensity)
                else -> stageSizePortPx
            }
            val notePx = when {
                !isPortrait -> noteSizeLandPx
                compact -> minOf(noteSizePortPx, 12f * scaledDensity)
                else -> noteSizePortPx
            }
            val tipPx = when {
                !isPortrait -> tipSizeLandPx
                compact -> minOf(tipSizePortPx, 12f * scaledDensity)
                else -> tipSizePortPx
            }

            return LoadingLayoutSpec(
                isPortrait = isPortrait,
                panelWidth = panelWidth,
                panelHeight = minPanelH,
                minPanelHeight = minPanelH,
                maxPanelHeight = maxPanelH,
                contentWidth = contentWidth,
                padStart = padStart,
                padTop = padTop,
                padEnd = padEnd,
                padBottom = padBottom,
                markHeight = markHeight,
                stepsBottomMargin = stepsBottomMargin,
                infoTopMargin = infoTop,
                infoPadVert = infoPadVert,
                infoPadSide = infoPadSide,
                titleSizePx = titlePx,
                stageSizePx = stagePx,
                noteSizePx = notePx,
                tipSizePx = tipPx,
                coverDirection = if (isPortrait) SoftEdgeCover.Direction.FROM_BOTTOM else SoftEdgeCover.Direction.FROM_LEFT,
                exitDirection = if (isPortrait) SoftEdgeCover.Direction.FROM_TOP else SoftEdgeCover.Direction.FROM_RIGHT,
                hiddenX = if (isPortrait) 0f else -(panelWidth + shadowSize).toFloat(),
                hiddenY = if (isPortrait) (minPanelH + shadowSize).toFloat() else 0f,
            )
        }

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
