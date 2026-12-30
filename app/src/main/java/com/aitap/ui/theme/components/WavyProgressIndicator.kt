package com.aitap.ui.theme.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/**
 * Indicatore di attività a onde (Wavy Progress Indicator) in stile
 * Material 3 Expressive: linea sinusoidale animata, compatta, usata ad
 * esempio nell'header mentre SemanticIndexWorker cataloga gli elementi.
 *
 * La larghezza è controllata dal [modifier] del chiamante (es. 64.dp).
 */
@Composable
fun WavyProgressIndicator(
    modifier: Modifier = Modifier,
    colore: Color = MaterialTheme.colorScheme.primary,
    altezza: Dp = 14.dp,
    numOnde: Int = 2,
    spessore: Dp = 2.5.dp,
    animato: Boolean = true
) {
    val phase = if (animato) {
        val infiniteTransition = rememberInfiniteTransition(label = "wavy_progress")
        val value by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1100, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave_phase"
        )
        value
    } else {
        0f
    }

    Canvas(modifier = modifier.height(altezza)) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val strokePx = spessore.toPx().coerceAtMost(height)
        val amplitude = ((height - strokePx) / 2f).coerceAtLeast(0f)
        val midY = height / 2f
        val waves = numOnde.coerceAtLeast(1)

        fun buildWave(wavePhase: Float, alpha: Float): Path {
            val path = Path()
            val steps = 28
            for (i in 0..steps) {
                val fraction = i.toFloat() / steps.toFloat()
                val x = fraction * width
                val angle = (fraction * waves - wavePhase) * 2f * PI.toFloat()
                val y = midY + sin(angle) * amplitude
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            return path
        }

        // Onda secondaria più tenue, leggermente sfasata: dà volume al tratto.
        val secondary = buildWave(phase + 0.35f, 1f)
        drawPath(
            path = secondary,
            color = colore.copy(alpha = 0.28f),
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
        val primary = buildWave(phase, 1f)
        drawPath(
            path = primary,
            color = colore,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
        // Piccolo punto terminale per un tocco espressivo.
        drawCircle(
            color = colore,
            radius = strokePx * 0.9f,
            center = Offset(width - strokePx, midY)
        )
    }
}
