package com.aitap.services.accessibility

import android.content.Context
import android.graphics.Matrix
import android.graphics.SweepGradient
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aitap.domain.model.PillolaState
import com.aitap.ui.theme.AitapTheme
import kotlin.math.min

/**
 * Vista overlay Compose che disegna il bagliore "Aurora" attorno ai bordi dello
 * schermo durante acquisizione/analisi del doppio tap.
 *
 * Usata da [OverlayWindowManager] al posto della vecchia vista; [OverlayView]
 * resta invariata.
 */
class AuroraGlowOverlayView internal constructor(
    context: Context,
    initialState: PillolaState
) : AbstractComposeView(context) {

    private var state by mutableStateOf(initialState)

    @Composable
    override fun Content() {
        AitapTheme {
            Box(modifier = Modifier.fillMaxSize()) {
                AuroraEdgeGlow(state = state)
            }
        }
    }

    fun updateState(state: PillolaState) {
        this.state = state
    }
}

/**
 * Bagliore perimetrale in stile aurora: doppie comete di luce che orbitano in
 * direzioni opposte, respiro luminoso, velature morbide lungo i 4 bordi e
 * aloni d'angolo, con palette dinamica in base allo stato.
 *
 * Il rendering è diviso in due passate: un alone largo e sfocato (BlurEffect)
 * per una luce davvero soffusa, e un livello nitido con il nucleo delle comete.
 */
@Composable
fun AuroraEdgeGlow(
    state: PillolaState = PillolaState.Analisi,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 42.dp
) {
    val palette = auroraPalette(state)
    val accent by animateColorAsState(
        targetValue = palette.primary,
        animationSpec = tween(durationMillis = 450),
        label = "aurora_accent"
    )
    val secondary by animateColorAsState(
        targetValue = palette.secondary,
        animationSpec = tween(durationMillis = 600),
        label = "aurora_secondary"
    )
    val highlight by animateColorAsState(
        targetValue = palette.highlight,
        animationSpec = tween(durationMillis = 450),
        label = "aurora_highlight"
    )
    val deep by animateColorAsState(
        targetValue = palette.deep,
        animationSpec = tween(durationMillis = 700),
        label = "aurora_deep"
    )

    val transition = rememberInfiniteTransition(label = "aurora_edge_glow")
    val orbit = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "aurora_orbit"
    )
    val counterOrbit = transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "aurora_counter_orbit"
    )
    val breath = transition.animateFloat(
        initialValue = 0.76f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "aurora_breath"
    )

    val blurPx = with(LocalDensity.current) { 18.dp.toPx() }
    val blurEffect = remember(blurPx) {
        BlurEffect(blurPx, blurPx, TileMode.Decal)
    }
    val cornerPx = with(LocalDensity.current) { cornerRadius.toPx() }

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { renderEffect = blurEffect }
        ) {
            drawAuroraGlow(
                orbitDegrees = orbit.value,
                counterOrbitDegrees = counterOrbit.value,
                breathValue = breath.value,
                accent = accent,
                secondary = secondary,
                highlight = highlight,
                deep = deep,
                cornerRadiusPx = cornerPx,
                softPass = true
            )
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawAuroraGlow(
                orbitDegrees = orbit.value,
                counterOrbitDegrees = counterOrbit.value,
                breathValue = breath.value,
                accent = accent,
                secondary = secondary,
                highlight = highlight,
                deep = deep,
                cornerRadiusPx = cornerPx,
                softPass = false
            )
        }
    }
}

private fun DrawScope.drawAuroraGlow(
    orbitDegrees: Float,
    counterOrbitDegrees: Float,
    breathValue: Float,
    accent: Color,
    secondary: Color,
    highlight: Color,
    deep: Color,
    cornerRadiusPx: Float,
    softPass: Boolean
) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return

    val minSide = min(w, h)
    val cx = w / 2f
    val cy = h / 2f
    val radius = cornerRadiusPx.coerceAtMost(minSide / 2f)
    val breath = breathValue.coerceIn(0f, 1f)

    if (softPass) {
        // --- 1) Velature morbide lungo i 4 bordi -------------------------------
        val veilDepth = min(minSide * 0.11f, 150.dp.toPx())
        val veilTop = Brush.linearGradient(
            colors = listOf(
                accent.copy(alpha = (0.14f * breath).coerceIn(0f, 1f)),
                accent.copy(alpha = (0.04f * breath).coerceIn(0f, 1f)),
                Color.Transparent
            ),
            start = Offset(cx, 0f),
            end = Offset(cx, veilDepth)
        )
        drawRect(brush = veilTop, topLeft = Offset.Zero, size = Size(w, veilDepth))

        val veilBottom = Brush.linearGradient(
            colors = listOf(
                accent.copy(alpha = (0.14f * breath).coerceIn(0f, 1f)),
                accent.copy(alpha = (0.04f * breath).coerceIn(0f, 1f)),
                Color.Transparent
            ),
            start = Offset(cx, h),
            end = Offset(cx, h - veilDepth)
        )
        drawRect(
            brush = veilBottom,
            topLeft = Offset(0f, h - veilDepth),
            size = Size(w, veilDepth)
        )

        val veilLeft = Brush.linearGradient(
            colors = listOf(
                secondary.copy(alpha = (0.11f * breath).coerceIn(0f, 1f)),
                Color.Transparent
            ),
            start = Offset(0f, cy),
            end = Offset(veilDepth, cy)
        )
        drawRect(brush = veilLeft, topLeft = Offset.Zero, size = Size(veilDepth, h))

        val veilRight = Brush.linearGradient(
            colors = listOf(
                secondary.copy(alpha = (0.11f * breath).coerceIn(0f, 1f)),
                Color.Transparent
            ),
            start = Offset(w, cy),
            end = Offset(w - veilDepth, cy)
        )
        drawRect(
            brush = veilRight,
            topLeft = Offset(w - veilDepth, 0f),
            size = Size(veilDepth, h)
        )

        // --- 2) Aloni luminosi negli angoli ------------------------------------
        val bloomRadius = min(minSide * 0.18f, 190.dp.toPx())
        val bloomColors = listOf(
            accent.copy(alpha = (0.24f * breath).coerceIn(0f, 1f)),
            secondary.copy(alpha = (0.09f * breath).coerceIn(0f, 1f)),
            Color.Transparent
        )
        listOf(
            Offset(0f, 0f),
            Offset(w, 0f),
            Offset(w, h),
            Offset(0f, h)
        ).forEach { corner ->
            drawCircle(
                brush = Brush.radialGradient(
                    colors = bloomColors,
                    center = corner,
                    radius = bloomRadius
                ),
                radius = bloomRadius,
                center = corner
            )
        }
    }

    // --- 3) Cometa principale orbitante ------------------------------------
    val mainPositions = floatArrayOf(0f, 0.07f, 0.12f, 0.18f, 0.25f, 0.34f, 0.58f, 0.70f, 0.80f, 1f)
    val mainColors = listOf(
        Color.Transparent,
        accent.copy(alpha = 0.95f),
        highlight.copy(alpha = 0.98f),
        secondary.copy(alpha = 0.90f),
        deep.copy(alpha = 0.35f),
        Color.Transparent,
        Color.Transparent,
        accent.copy(alpha = 0.85f),
        secondary.copy(alpha = 0.35f),
        Color.Transparent
    )
    val mainBrush = ShaderBrush(
        SweepGradient(
            cx,
            cy,
            mainColors.map { it.toArgb() }.toIntArray(),
            mainPositions
        ).apply {
            setLocalMatrix(Matrix().apply { setRotate(orbitDegrees, cx, cy) })
        }
    )

    // --- 4) Controluce orbitante in senso opposto ---------------------------
    val counterPositions = floatArrayOf(0f, 0.06f, 0.11f, 0.17f, 0.25f, 0.50f, 0.66f, 0.78f, 1f)
    val counterColors = listOf(
        Color.Transparent,
        secondary.copy(alpha = 0.90f),
        highlight.copy(alpha = 0.95f),
        accent.copy(alpha = 0.70f),
        Color.Transparent,
        Color.Transparent,
        accent.copy(alpha = 0.55f),
        Color.Transparent,
        Color.Transparent
    )
    val counterBrush = ShaderBrush(
        SweepGradient(
            cx,
            cy,
            counterColors.map { it.toArgb() }.toIntArray(),
            counterPositions
        ).apply {
            setLocalMatrix(Matrix().apply { setRotate(counterOrbitDegrees, cx, cy) })
        }
    )

    val mainStrokes: List<Pair<Float, Float>>
    val counterStrokes: List<Pair<Float, Float>>
    val strokeInsetPadding: Float

    if (softPass) {
        mainStrokes = listOf(
            48.dp.toPx() to 0.24f,
            24.dp.toPx() to 0.36f,
            10.dp.toPx() to 0.55f
        )
        counterStrokes = listOf(
            34.dp.toPx() to 0.18f,
            16.dp.toPx() to 0.30f
        )
        strokeInsetPadding = 7.dp.toPx()
    } else {
        mainStrokes = listOf(
            12.dp.toPx() to 0.10f,
            5.5.dp.toPx() to 0.34f,
            2.4.dp.toPx() to 0.98f
        )
        counterStrokes = listOf(
            7.dp.toPx() to 0.22f,
            2.dp.toPx() to 0.78f
        )
        strokeInsetPadding = 0f
    }

    mainStrokes.forEach { (strokePx, baseAlpha) ->
        val inset = strokePx * 0.36f + strokeInsetPadding
        val layerRadius = (radius - inset).coerceAtLeast(0f)
        drawRoundRect(
            brush = mainBrush,
            topLeft = Offset(inset, inset),
            size = Size(w - inset * 2f, h - inset * 2f),
            cornerRadius = CornerRadius(layerRadius, layerRadius),
            alpha = (baseAlpha * breath).coerceIn(0f, 1f),
            style = Stroke(width = strokePx)
        )
    }

    counterStrokes.forEach { (strokePx, baseAlpha) ->
        val inset = strokePx * 0.36f + strokeInsetPadding
        val layerRadius = (radius - inset).coerceAtLeast(0f)
        drawRoundRect(
            brush = counterBrush,
            topLeft = Offset(inset, inset),
            size = Size(w - inset * 2f, h - inset * 2f),
            cornerRadius = CornerRadius(layerRadius, layerRadius),
            alpha = (baseAlpha * breath).coerceIn(0f, 1f),
            style = Stroke(width = strokePx)
        )
    }
}

private data class AuroraPalette(
    val primary: Color,
    val secondary: Color,
    val highlight: Color,
    val deep: Color
)

private fun auroraPalette(state: PillolaState): AuroraPalette = when (state) {
    PillolaState.Idle -> AuroraPalette(
        primary = Color(0xFF8B5CF6),
        secondary = Color(0xFF38BDF8),
        highlight = Color(0xFFEDE9FE),
        deep = Color(0xFF4C1D95)
    )
    PillolaState.Acquisizione -> AuroraPalette(
        primary = Color(0xFF22D3EE),
        secondary = Color(0xFF6366F1),
        highlight = Color(0xFFECFEFF),
        deep = Color(0xFF1E3A8A)
    )
    PillolaState.Analisi -> AuroraPalette(
        primary = Color(0xFF60A5FA),
        secondary = Color(0xFF8B5CF6),
        highlight = Color(0xFFF0F7FF),
        deep = Color(0xFF312E81)
    )
    PillolaState.EventoTrovato -> AuroraPalette(
        primary = Color(0xFF34D399),
        secondary = Color(0xFF2DD4BF),
        highlight = Color(0xFFF0FDF4),
        deep = Color(0xFF065F46)
    )
    PillolaState.Salvato -> AuroraPalette(
        primary = Color(0xFF38BDF8),
        secondary = Color(0xFF2DD4BF),
        highlight = Color(0xFFF0F9FF),
        deep = Color(0xFF0C4A6E)
    )
    PillolaState.Errore -> AuroraPalette(
        primary = Color(0xFFFB7185),
        secondary = Color(0xFFFF9F43),
        highlight = Color(0xFFFFF1F2),
        deep = Color(0xFF7F1D1D)
    )
}
