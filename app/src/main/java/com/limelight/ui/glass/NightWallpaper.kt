package com.limelight.ui.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * The shell screens' fixed wallpaper: the kit's `.wall-night` (grey radial blobs, a soft white
 * glow), the moon and the `.vignette`. Soft by itself, so there is no live blur; it is drawn once
 * into GlassScreen's layer and only redrawn when the screen size changes.
 */
@Composable
fun NightWallpaper(modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxSize().drawBehind {
            val w = size.width
            val h = size.height
            val portrait = h > w
            fun blob(color: Color, x: Float, y: Float, r: Float) =
                drawRect(Brush.radialGradient(listOf(color, Color.Transparent), Offset(w * x, h * y), r))
            drawRect(Color(0xFF111112))
            blob(Color(0xFF1C1C1E), 0.55f, 0.50f, maxOf(w, h) * 0.30f)
            blob(Color(0xFF2C2C2E), 0.40f, 1.05f, maxOf(w, h) * 0.55f)
            blob(Color(0xFF38383C), 0.95f, 0.70f, maxOf(w, h) * 0.50f)
            blob(Color(0xFF4A4A4E), 0.08f, 0.10f, maxOf(w, h) * 0.55f)
            blob(Color.White.copy(alpha = 0.30f), 0.80f, 0.20f, maxOf(w, h) * 0.28f)
            // The moon (prototype: 120 px at 660,180 of 1280x800; 660,180 of 800x1280)
            val moon = Offset(w * (if (portrait) 0.82f else 0.52f), h * (if (portrait) 0.14f else 0.22f))
            val r = 60.dp.toPx()
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), moon, r * 2.6f), r * 2.6f, moon)
            drawCircle(
                Brush.radialGradient(listOf(Color.White, Color(0xFFD8D8DC)), Offset(moon.x - r * 0.2f, moon.y - r * 0.2f), r * 1.4f),
                r, moon, alpha = 0.9f,
            )
            drawRect(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.05f), 0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.35f),
                )
            )
        }
    )
}
