package com.aitap.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Marchio Aitap: una "A" bianca con traversa menta, racchiusa in un'orbita
 * sottile con il punto di tocco in alto a destra, su fondo indaco-viola.
 *
 * È la stessa geometria dell'icona adattiva del launcher
 * (`ic_launcher_foreground.xml` + `ic_launcher_background.xml`), qui disegnata
 * in Compose per essere riusata nella guida e nelle schermate di avvio.
 */
@Composable
fun AitapLogo(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    shadowElevation: Dp = 0.dp
) {
    val shape = RoundedCornerShape(size * 0.30f)
    Box(
        modifier = modifier
            .size(size)
            .then(
                if (shadowElevation > 0.dp) Modifier.shadow(shadowElevation, shape, clip = false)
                else Modifier
            )
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF221964), Color(0xFF4A32D6), Color(0xFF8C6AFF))))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = this.size.minDimension / 108f
            fun p(x: Float, y: Float) = Offset(x * s, y * s)

            // Luci tonali del fondo.
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x4D7FE8FF), Color(0x007FE8FF)),
                    center = p(14f, 6f),
                    radius = 72f * s
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x33FFA6DD), Color(0x00FFA6DD)),
                    center = p(102f, 104f),
                    radius = 64f * s
                )
            )

            // Orbita del tap.
            drawCircle(
                color = Color.White.copy(alpha = 0.28f),
                radius = 28.5f * s,
                center = p(54f, 54f),
                style = Stroke(width = 1.8f * s)
            )

            // Gambe della A.
            drawLine(
                color = Color.White,
                start = p(38f, 77f),
                end = p(54f, 30f),
                strokeWidth = 9.2f * s,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color.White,
                start = p(54f, 30f),
                end = p(70f, 77f),
                strokeWidth = 9.2f * s,
                cap = StrokeCap.Round
            )

            // Traversa menta.
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFF9BF5D9), Color(0xFF6FE7E3)),
                    start = p(42.5f, 62f),
                    end = p(65.5f, 62f)
                ),
                start = p(42.5f, 62f),
                end = p(65.5f, 62f),
                strokeWidth = 8.2f * s,
                cap = StrokeCap.Round
            )

            // Punto di tocco sull'orbita.
            drawCircle(
                color = Color(0xFF86F2D8),
                radius = 4.2f * s,
                center = p(75.18f, 34.93f)
            )
        }
    }
}
