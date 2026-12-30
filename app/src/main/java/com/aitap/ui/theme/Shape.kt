package com.aitap.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Forme espressive per card, pillole e componenti del tema Aitap.
 *
 * Material 3 Expressive prevede angoli molto stondati (28dp per le card,
 * 32dp per la strip "In arrivo", 36dp per gli sheet dal basso) e forme a
 * pillola per chip e pulsanti.
 */
object AitapShapes {

    /** Card principale a riposo. */
    val card = RoundedCornerShape(28.dp)

    /** Card morphata su selezione/pressione. */
    val cardPressed = RoundedCornerShape(18.dp)

    /** Chip filtro deselezionata. */
    val pill = RoundedCornerShape(16.dp)

    /** Chip filtro selezionata / pulsante a pillola. */
    val chip = RoundedCornerShape(100.dp)

    /** Contenitore della strip "In arrivo". */
    val incoming = RoundedCornerShape(32.dp)

    /** Sheet di dettaglio: angoli superiori ampi. */
    val sheet = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp)

    val cameraPill = RoundedCornerShape(24.dp)

    /** Shapes M3 predefinite (per compatibilità con componenti Material 3). */
    val m3Shapes = Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(18.dp),
        large = RoundedCornerShape(28.dp),
        extraLarge = RoundedCornerShape(36.dp)
    )
}
