package com.aitap.ui.theme.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Velo progressivo (scrim sfumato) da porre DIETRO gli elementi flottanti,
 * ad esempio sotto la barra AI: parte trasparente in alto e diventa pieno
 * verso il bordo inferiore, così il contenuto scorre via con una dissolvenza
 * morbida invece di scontrarsi con la pillola.
 *
 * Implementazione leggera a gradiente (nessuna cattura bitmap o RenderEffect
 * costoso) pensata per mantenere fluidità su ColorOS.
 *
 * @param modifier modificatore Compose
 * @param color colore della superficie di base su cui sfuma il contenuto
 * @param height altezza della fascia di dissolvenza
 */
@Composable
fun ProgressiveBlur(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    height: Dp = 140.dp
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to Color.Transparent,
                        0.35f to color.copy(alpha = 0.62f),
                        0.68f to color.copy(alpha = 0.94f),
                        1f to color
                    )
                )
            )
    )
}
