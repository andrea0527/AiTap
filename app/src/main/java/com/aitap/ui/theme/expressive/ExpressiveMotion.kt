package com.aitap.ui.theme.expressive

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Vocabolario di motion condiviso del Mind Space (Material 3 Expressive).
 *
 * Quattro famiglie coerenti:
 * - [SpatialBouncy]: espansioni, morphing di chip/card, comparsa di strip e FAB.
 * - [SpatialGentle]: aperture di sheet/modal, riordino della griglia, filtri.
 * - [PressScale]: compressione tattile di card, chip e pulsanti.
 * - [EffectsSmooth]: colori, alpha ed elevazioni (mai rimbalzo sugli effetti).
 */
object ExpressiveMotion {

    /** Spring spaziale con rimbalzo controllato per elementi che entrano o cambiano forma. */
    fun <T> SpatialBouncy(): SpringSpec<T> = spring(
        dampingRatio = 0.65f,
        stiffness = Spring.StiffnessMediumLow
    )

    /** Spring spaziale morbida per aperture, riordini e transizioni di contenuto. */
    fun <T> SpatialGentle(): SpringSpec<T> = spring(
        dampingRatio = 0.80f,
        stiffness = Spring.StiffnessMediumLow
    )

    /** Spring tattile della compressione alla pressione. */
    fun <T> PressScale(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMedium
    )

    /** Spring senza rimbalzo per colori, alpha ed elevazioni. */
    fun <T> EffectsSmooth(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium
    )

    const val PRESSED_SCALE = 0.96f
}

/**
 * Applica una compressione elastica (default 0.96) quando [interactionSource]
 * segnala lo stato premuto. Da usare su card, chip e pulsanti tattili.
 */
@Composable
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = ExpressiveMotion.PRESSED_SCALE,
    enabled: Boolean = true
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = ExpressiveMotion.PressScale(),
        label = "press_scale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
