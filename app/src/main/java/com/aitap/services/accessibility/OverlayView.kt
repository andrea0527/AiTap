package com.aitap.services.accessibility

import android.content.Context
import android.graphics.Matrix
import android.graphics.SweepGradient
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.AbstractComposeView
import com.aitap.domain.model.PillolaState
import com.aitap.ui.theme.AitapTheme

/**
 * Overlay Compose leggero: bagliore perimetrale multicolore rotante sui 4 bordi.
 * Nessuna barra superiore né pillola finta.
 */
class OverlayView internal constructor(
    context: Context,
    initialState: PillolaState
) : AbstractComposeView(context) {

    private var state by mutableStateOf(initialState)

    @Composable
    override fun Content() {
        AitapTheme {
            Box(modifier = Modifier.fillMaxSize()) {
                EdgeGlow(state = state)
            }
        }
    }

    fun updateState(state: PillolaState) {
        this.state = state
    }
}

/**
 * Bagliore multicolore morbido che ruota continuamente attorno al perimetro
 * dello schermo (in stile Apple Intelligence / Gemini Live), senza barre fisse.
 */
@Composable
fun EdgeGlow(
    state: PillolaState = PillolaState.Analisi,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 36.dp
) {
    val accent by animateColorAsState(
        targetValue = glowAccentColor(state),
        animationSpec = tween(durationMillis = 350),
        label = "edge_glow_accent"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "edge_glow_rot")
    val rotationAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "edge_glow_angle"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "edge_glow_pulse"
    )

    val palette = listOf(
        Color(0xFF7C4DFF), // viola
        Color(0xFF2979FF), // blu elettrico
        Color(0xFF00E5FF), // ciano
        accent,            // accento stato corrente
        Color(0xFFFF4081), // magenta
        Color(0xFF7C4DFF)  // chiusura seamless
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val cx = w / 2f
        val cy = h / 2f
        val radius = cornerRadius.toPx()

        val shader = SweepGradient(
            cx,
            cy,
            palette.map { it.toArgb() }.toIntArray(),
            null
        )
        val matrix = Matrix().apply {
            setRotate(rotationAngle, cx, cy)
        }
        shader.setLocalMatrix(matrix)
        val brush = ShaderBrush(shader)

        // Più passate concentriche sottili per un effetto halo diffuso e morbido
        val layers = listOf(
            38.dp.toPx() to 0.14f,
            22.dp.toPx() to 0.24f,
            10.dp.toPx() to 0.48f,
            4.dp.toPx() to 0.85f
        )

        layers.forEach { (strokePx, alphaFactor) ->
            val inset = strokePx * 0.25f
            drawRoundRect(
                brush = brush,
                topLeft = Offset(inset, inset),
                size = Size(w - inset * 2f, h - inset * 2f),
                cornerRadius = CornerRadius(radius, radius),
                alpha = (alphaFactor * pulseAlpha).coerceIn(0f, 1f),
                style = Stroke(width = strokePx)
            )
        }
    }
}

private fun glowAccentColor(state: PillolaState): Color {
    return when (state) {
        PillolaState.Idle -> Color(0xFF7C4DFF)
        PillolaState.Acquisizione -> Color(0xFF00E5FF)
        PillolaState.Analisi -> Color(0xFF2979FF)
        PillolaState.EventoTrovato -> Color(0xFF00E676)
        PillolaState.Salvato -> Color(0xFF40C4FF)
        PillolaState.Errore -> Color(0xFFFF5252)
    }
}
