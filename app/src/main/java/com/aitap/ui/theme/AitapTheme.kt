package com.aitap.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.Composable

/**
 * Composable principale del tema Aitap.
 *
 * Avvolge l'intera UI in MaterialTheme con:
 * - Dynamic Color (colori estratti dallo sfondo di sistema ColorOS/Android 12+)
 * - ColorScheme chiaro/scuro
 * - Tipografia espressive (AitapTypography)
 * - Forme stondate espressive (AitapShapes)
 *
 * Utilizzo:
 *   AitapTheme { ...contenuto... }
 */
@Composable
fun AitapTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current

    // Dynamic Color: se disponibile (Android 12+, pienamente supportato su ColorOS 17),
    // estrae i colori dallo sfondo di sistema. Altrimenti si usa il ColorScheme predefinito.
    val colorScheme = when {
        darkTheme -> dynamicDarkColorScheme(context)
        else -> dynamicLightColorScheme(context)
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AitapTypography.typography,
        shapes = AitapShapes.m3Shapes,
        content = content
    )
}
