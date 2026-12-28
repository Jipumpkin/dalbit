package com.limelight.ui.glass

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * The shell screens' fixed wallpaper: an eclipse that stands still (user, 2026-12-28; prototype `ui-prototype/wall`, picture A). A dark
 * moon larger than the screen, light only on its upper edge and faint behind it. It is drawn once into GlassScreen's layer, and its
 * brushes are made anew only when the screen's size changes. They ask for dithering as all of Compose's do, so there are no bands.
 */
@Composable
fun NightWallpaper(modifier: Modifier = Modifier) {
    Spacer(
        modifier.fillMaxSize().drawWithCache {
            val moon = Eclipse(size)
            val at = moon.center
            val r = moon.radius
            // Brightest at the edge of the moon, gone well outside it. Its middle is a little above the moon's
            val glow = Brush.radialGradient(
                0f to Color(0xFF3A3A3F), 0.52f to Color(0xFF3A3A3F), 0.60f to Color(0xFF303034).copy(alpha = 0.94f),
                0.72f to Color(0xFF262629).copy(alpha = 0.74f), 0.86f to Color(0xFF1B1B1D).copy(alpha = 0.38f),
                1f to GlassColors.Ground.copy(alpha = 0f),
                center = at + Offset(-0.10f, -0.16f) * r, radius = r * 1.75f,
            )
            val body = Brush.linearGradient(
                0f to Color(0xFF26262A), 0.35f to Color(0xFF161618), 1f to Color(0xFF0A0A0B),
                start = at + Offset(-0.4f, -1f) * r, end = at + Offset(0.3f, 0.4f) * r,
            )
            // Lower than the moon, so that it is a crescent: wide above and nothing below
            val rim = Brush.radialGradient(
                0f to white(0f), 0.955f to white(0f), 0.980f to white(0.045f), 0.991f to white(0.12f), 0.9955f to white(0.70f), 1f to white(0.96f),
                center = at + Offset(0.004f, 0.009f) * r, radius = r * 1.012f,
            )
            onDrawBehind {
                drawRect(GlassColors.Ground)
                drawRect(glow)
                drawCircle(body, r, at)
                drawCircle(rim, r, at)
            }
        }
    )
}

private fun white(alpha: Float) = Color.White.copy(alpha = alpha)

/** Where the moon is on a screen. On a wide one its top is always 26% down, on an upright one it is mostly below the middle. */
internal class Eclipse(screen: Size) {
    private val upright = screen.height > screen.width
    val radius = screen.maxDimension * if (upright) 0.47f else 0.51f
    val center =
        if (upright) Offset(screen.width * 0.86f, screen.height * 0.80f) else Offset(screen.width * 0.80f, screen.height * 0.26f + radius)
}
