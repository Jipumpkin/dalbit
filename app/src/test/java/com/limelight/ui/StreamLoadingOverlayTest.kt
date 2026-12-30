package com.limelight.ui

import android.app.Activity
import android.app.Application
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.limelight.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class StreamLoadingOverlayTest {

    private fun tabletSpec(
        wDp: Int,
        hDp: Int,
        density: Float = 2f,
        cutoutLeftDp: Int = 0,
        cutoutRightDp: Int = 0,
        cutoutTopDp: Int = 0,
        cutoutBottomDp: Int = 0,
        expectedOrientation: Int = Configuration.ORIENTATION_UNDEFINED,
    ): StreamLoadingOverlay.LoadingLayoutSpec {
        fun px(dp: Int) = (dp * density).roundToInt()
        return StreamLoadingOverlay.computeLayoutSpec(
            screenW = px(wDp),
            screenH = px(hDp),
            density = density,
            cutoutLeft = px(cutoutLeftDp),
            cutoutRight = px(cutoutRightDp),
            cutoutTop = px(cutoutTopDp),
            cutoutBottom = px(cutoutBottomDp),
            expectedOrientation = expectedOrientation,
            minLandPanelW = px(300),
            maxLandPanelW = px(440),
            landPadSide = px(36),
            landPadTop = px(44),
            landPadBottom = px(32),
            portTargetHeight = px(470),
            portPadSide = px(44),
            portPadTop = px(40),
            portPadBottom = px(34),
            portMaxContent = px(640),
            markMin = px(52),
            markLandMax = px(86),
            markPortMax = px(88),
            infoTopLand = px(32),
            infoTopPort = px(30),
            infoPadVertLand = px(18),
            infoPadSideLand = px(20),
            infoPadVertPort = px(20),
            infoPadSidePort = px(22),
            titleSizeLandPx = 24f * density,
            titleSizePortPx = 26f * density,
            stageSizeLandPx = 15f * density,
            stageSizePortPx = 16f * density,
            noteSizeLandPx = 14f * density,
            noteSizePortPx = 15f * density,
            tipSizeLandPx = 14f * density,
            tipSizePortPx = 15f * density,
            scaledDensity = density,
            shadowSize = px(48),
        )
    }

    @Test
    fun landscapeTabletMatchesProposalA() {
        val spec = tabletSpec(wDp = 1423, hDp = 889, density = 2f)
        assertFalse(spec.isPortrait)
        assertEquals(880, spec.panelWidth) // 440dp
        assertEquals(172, spec.markHeight) // 86dp
        assertEquals(SoftEdgeCover.Direction.FROM_LEFT, spec.coverDirection)
        assertEquals(SoftEdgeCover.Direction.FROM_RIGHT, spec.exitDirection)
        assertEquals(-(880 + 96).toFloat(), spec.hiddenX, 0.01f)
        assertEquals(0f, spec.hiddenY, 0.01f)
    }

    @Test
    fun portraitTabletMatchesProposalA() {
        val spec = tabletSpec(wDp = 889, hDp = 1423, density = 2f)
        assertTrue(spec.isPortrait)
        assertEquals(1778, spec.panelWidth) // full width
        assertEquals(940, spec.minPanelHeight) // 470dp
        assertEquals(1280, spec.contentWidth) // 640dp max content width
        assertEquals(176, spec.markHeight) // 88dp
        assertEquals(SoftEdgeCover.Direction.FROM_BOTTOM, spec.coverDirection)
        assertEquals(SoftEdgeCover.Direction.FROM_TOP, spec.exitDirection)
        assertEquals(0f, spec.hiddenX, 0.01f)
        assertEquals((940 + 96).toFloat(), spec.hiddenY, 0.01f)
    }

    @Test
    fun expectedLandscapePreRotationUsesLandscapePanelWidthImmediately() {
        val spec = tabletSpec(
            wDp = 889,
            hDp = 1423,
            density = 2f,
            expectedOrientation = Configuration.ORIENTATION_LANDSCAPE,
        )
        assertFalse(spec.isPortrait)
        assertEquals(880, spec.panelWidth) // 440dp, NOT 302dp computed from portrait width
        assertEquals(172, spec.markHeight) // 86dp
        assertEquals(SoftEdgeCover.Direction.FROM_LEFT, spec.coverDirection)
    }

    @Test
    fun narrowPortraitSplitScreenUsesCompactMetrics() {
        val spec = tabletSpec(wDp = 440, hDp = 680, density = 2f)
        assertTrue(spec.isPortrait)
        assertEquals(880, spec.panelWidth)
        assertEquals(680, spec.minPanelHeight) // 340dp compact target height
        assertEquals(48, spec.padStart) // 24dp compact side padding
        assertEquals(48, spec.padEnd)
        assertEquals(120, spec.markHeight) // 60dp compact portrait max
    }

    @Test
    fun cutoutsExpandLandscapeWidthAndPadPortraitContent() {
        val land = tabletSpec(wDp = 1423, hDp = 889, density = 2f, cutoutLeftDp = 32)
        assertEquals((440 + 32) * 2, land.panelWidth)
        assertEquals((36 + 32) * 2, land.padStart)

        val port = tabletSpec(wDp = 889, hDp = 1423, density = 2f, cutoutLeftDp = 20, cutoutRightDp = 20, cutoutBottomDp = 16)
        assertEquals((44 + 20) * 2, port.padStart)
        assertEquals((44 + 20) * 2, port.padEnd)
        assertEquals((34 + 16) * 2, port.padBottom)
    }

    @Test
    fun exitDirectionMatchesOrientationSymmetry() {
        assertEquals(SoftEdgeCover.Direction.FROM_RIGHT, StreamLoadingOverlay.exitDirectionForSize(1423, 889))
        assertEquals(SoftEdgeCover.Direction.FROM_TOP, StreamLoadingOverlay.exitDirectionForSize(889, 1423))
        assertEquals(SoftEdgeCover.Direction.FROM_RIGHT, StreamLoadingOverlay.exitDirectionForSize(800, 800))
    }

    @Test
    fun softEdgeCoverSupportsAllFourDirections() {
        val context = RuntimeEnvironment.getApplication()
        val cover = SoftEdgeCover(context).apply {
            layout(0, 0, 400, 600)
            solidWidth = 180f
            feather = 60f
        }
        assertFalse(cover.fromRight)
        cover.fromRight = true
        assertEquals(SoftEdgeCover.Direction.FROM_RIGHT, cover.direction)
        val canvas = Canvas(Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888))
        for (dir in SoftEdgeCover.Direction.values()) {
            cover.direction = dir
            cover.draw(canvas)
        }
    }

    @Test
    fun loadingPanelGroundDrawsBothAxes() {
        val context = RuntimeEnvironment.getApplication()
        val ground = LoadingPanelGround(context).apply {
            layout(0, 0, 480, 800)
        }
        val canvas = Canvas(Bitmap.createBitmap(480, 800, Bitmap.Config.ARGB_8888))
        ground.fromBottom = false
        ground.solid = 0f
        ground.draw(canvas)
        ground.solid = 0.5f
        ground.draw(canvas)

        ground.fromBottom = true
        ground.layout(0, 0, 800, 520)
        ground.solid = 0f
        ground.draw(canvas)
        ground.solid = 1f
        ground.draw(canvas)
    }

    @Test
    fun loadingStepsMonotonicAndReset() {
        val context = RuntimeEnvironment.getApplication()
        val steps = LoadingStepsView(context)
        assertEquals(0, steps.currentStep)
        steps.setStep(2, animate = false)
        assertEquals(2, steps.currentStep)
        steps.setStep(1, animate = false)
        assertEquals(2, steps.currentStep)
        steps.setStep(4, animate = false)
        assertEquals(4, steps.currentStep)
        steps.reset()
        assertEquals(0, steps.currentStep)
    }

    @Test
    @Config(sdk = [33], qualifiers = "sw600dp-w889dp-h1423dp-port-mdpi", application = Application::class)
    fun portraitToLandscapeResizeRecalculatesPanelGeometry() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        root.layout(0, 0, 889, 1423)

        val overlay = StreamLoadingOverlay(activity)
        overlay.show("Cyber Runner 2099", "화면 연결 중", null, -1, "거실 PC")

        val panel = root.findViewById<FrameLayout>(R.id.loadingPanel)
        val panelBg = root.findViewById<LoadingPanelGround>(R.id.loadingPanelBg)
        val message = root.findViewById<TextView>(R.id.loadingMessage)
        val tip = root.findViewById<TextView>(R.id.loadingTip)

        assertEquals("거실 PC · 화면 연결 중", message.text.toString())
        assertTrue(panelBg.fromBottom)
        assertEquals(Gravity.BOTTOM or Gravity.START, (panel.layoutParams as FrameLayout.LayoutParams).gravity)
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, panel.layoutParams.width)
        assertEquals(470, panel.layoutParams.height)

        // Simulate shrinking tip lines in portrait, then rotating to landscape
        tip.maxLines = 1
        tip.visibility = View.INVISIBLE
        root.layout(0, 0, 1423, 889)

        assertFalse(panelBg.fromBottom)
        assertEquals(Gravity.TOP or Gravity.START, (panel.layoutParams as FrameLayout.LayoutParams).gravity)
        assertEquals(440, panel.layoutParams.width)
        assertEquals(3, tip.maxLines)
        assertEquals(View.VISIBLE, tip.visibility)
    }

    @Test
    @Config(sdk = [24], application = Application::class)
    fun animationsOffOnApi24CompletesShowCoverAndDismissSynchronously() {
        val context = RuntimeEnvironment.getApplication()
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content)
        root.layout(0, 0, 1423, 889)

        var blackCalled = false
        var goneCalled = false
        val overlay = StreamLoadingOverlay(activity)
        overlay.onScreenBlack = Runnable { blackCalled = true }
        overlay.onGone = Runnable { goneCalled = true }
        overlay.show("App", "Starting", null, -1, "PC")
        overlay.setStage("video stream establishment")
        overlay.dismissIntoStream()

        assertTrue(blackCalled)
        assertTrue(goneCalled)
        assertFalse(overlay.isShowing())
    }
}
