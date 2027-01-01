package com.limelight.ui.glass

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class DepthBlurTest {
    @Test
    fun presetCValuesAreCentralized() {
        assertEquals(5f, DepthBlurValues.EDGE_DP, 0f)
        assertEquals(0.35f, DepthBlurValues.EDGE_BLUR_RATIO, 0f)
        assertEquals(1.8f, DepthBlurValues.CURVE, 0f)
        assertEquals(4.2f, DepthBlurValues.edgeBlurPx(12f), 1e-4f)
        assertEquals(8.4f, DepthBlurValues.edgeBlurPx(24f), 1e-4f)
        assertEquals(0f, DepthBlurValues.edgeBlurPx(0f), 0f)
        assertEquals(0f, DepthBlurValues.edgeBlurPx(-3f), 0f)
    }

    @Test
    fun maskWeightMatchesSmoothstepPowerAndIsMonotonic() {
        val edge = 10f
        assertEquals(0f, DepthBlurValues.maskWeight(-5f, edge), 0f)
        assertEquals(0f, DepthBlurValues.maskWeight(0f, edge), 0f)
        assertEquals(1f, DepthBlurValues.maskWeight(edge, edge), 0f)
        assertEquals(1f, DepthBlurValues.maskWeight(edge + 20f, edge), 0f)
        // At t = 0.5, smoothstep(0.5) = 0.5, so maskWeight = 0.5^1.8.
        assertEquals(0.5f.pow(1.8f), DepthBlurValues.maskWeight(5f, edge), 1e-5f)
        // Curve 1.8 stays sharper than linear (0.5) near the edge.
        assertTrue(DepthBlurValues.maskWeight(5f, edge) < 0.5f)
        var prev = -1f
        for (i in 0..100) {
            val w = DepthBlurValues.maskWeight(edge * i / 100f, edge)
            assertTrue("weight in [0, 1] at $i: $w", w in 0f..1f)
            assertTrue("monotonic at $i: $w < $prev", w >= prev)
            prev = w
        }
        // Very small positive depth stays non-negative and finite.
        val tiny = DepthBlurValues.maskWeight(1e-9f, edge)
        assertTrue(tiny.isFinite() && tiny >= 0f)
    }

    @Test
    fun targetsIncludeCardMenuPlainAndExcludeDialogAndOthers() {
        assertTrue(DepthBlurValues.APPLY_TO_PLAIN)
        assertTrue(DepthBlurValues.appliesTo(GlassKind.Card))
        assertTrue(DepthBlurValues.appliesTo(GlassKind.Menu))
        assertTrue(DepthBlurValues.appliesTo(GlassKind.Plain))
        assertFalse(DepthBlurValues.appliesTo(GlassKind.Dialog))
        assertFalse(DepthBlurValues.appliesTo(GlassKind.Panel))
        assertFalse(DepthBlurValues.appliesTo(GlassKind.Strong))
        assertFalse(DepthBlurValues.appliesTo(GlassKind.Piece))
        // Explicit overrides remain configurable.
        assertFalse(DepthBlurValues.appliesTo(GlassKind.Card, card = false))
        assertTrue(DepthBlurValues.appliesTo(GlassKind.Menu, card = false))
        assertTrue(DepthBlurValues.appliesTo(GlassKind.Dialog, dialog = true))
        assertFalse(DepthBlurValues.appliesTo(GlassKind.Plain, plain = false))
    }

    @Test
    fun apiAndShaderSupportGateDepthBlur() {
        assertTrue(DepthBlurValues.canUseDepthBlur(GlassKind.Card, 12f, sdkInt = 33, shaderSupported = true))
        assertTrue(DepthBlurValues.canUseDepthBlur(GlassKind.Menu, 24f, sdkInt = 34, shaderSupported = true))
        assertTrue(DepthBlurValues.canUseDepthBlur(GlassKind.Plain, 6f, sdkInt = 33, shaderSupported = true))
        assertFalse(DepthBlurValues.canUseDepthBlur(GlassKind.Dialog, 24f, sdkInt = 35, shaderSupported = true))
        // Android 12 and below fall back.
        assertFalse(DepthBlurValues.canUseDepthBlur(GlassKind.Card, 12f, sdkInt = 32, shaderSupported = true))
        assertFalse(DepthBlurValues.canUseDepthBlur(GlassKind.Menu, 24f, sdkInt = 31, shaderSupported = true))
        assertFalse(DepthBlurValues.canUseDepthBlur(GlassKind.Plain, 6f, sdkInt = 32, shaderSupported = true))
        assertFalse(DepthBlurValues.canUseDepthBlur(GlassKind.Dialog, 24f, sdkInt = 30, shaderSupported = true))
        // Debug switch / unsupported runtime shader falls back.
        assertFalse(DepthBlurValues.canUseDepthBlur(GlassKind.Card, 12f, sdkInt = 35, shaderSupported = false))
        // Zero / painted blur skips depth blur.
        assertFalse(DepthBlurValues.canUseDepthBlur(GlassKind.Menu, 0f, sdkInt = 35, shaderSupported = true))
        assertFalse(DepthBlurValues.canUseDepthBlur(GlassKind.Menu, 0.5f, sdkInt = 35, shaderSupported = true))
        assertFalse(DepthBlurValues.canUseDepthBlur(GlassKind.Plain, 0f, sdkInt = 35, shaderSupported = true))
    }

    @Test
    fun cornerRadiusExtractsShapeRadius() {
        val density = Density(2f)
        val size = Size(400f, 200f)
        assertEquals(76f, depthCornerRadiusPx(RoundedRectangle(38.dp), size, LayoutDirection.Ltr, density), 1e-3f)
        assertEquals(88f, depthCornerRadiusPx(RoundedCornerShape(44.dp), size, LayoutDirection.Ltr, density), 1e-3f)
        assertEquals(100f, depthCornerRadiusPx(RectangleShape, size, LayoutDirection.Ltr, density), 1e-3f)
    }

    @Test
    fun shaderUsesSquircleSdfAndGuardsPow() {
        assertTrue(DepthMaskShader.contains("outsideSquircle"))
        assertTrue(DepthMaskShader.contains("if (inside >= depth.x)"))
        assertTrue(DepthMaskShader.contains("if (inside <= 0.0)"))
        assertTrue(DepthMaskShader.contains("if (s <= 0.0)"))
        assertTrue(DepthMaskShader.contains("pow(s, depth.y)"))
        assertTrue(RefractShader.contains("clamp(1.0 + inside / lens.x, 0.0, 1.0)"))
        assertTrue(BoxSurfaceShader.contains("outsideSquircle"))
        assertTrue(BoxSurfaceShader.contains("grain(coord)"))
    }
}
