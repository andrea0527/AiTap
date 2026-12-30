package com.aitap.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Palette colori per il tema Material 3 Expressive di Aitap.
 *
 * Il tema si appoggia al Dynamic Color di Material 3 (colori estratti dallo
 * sfondo di sistema), ma definisce colori di riferimento per stati critici
 * (successo, errore, avviso, pillola AI) e per il branding dell'app.
 *
 * Nota: questi valori sono i colori base; in esecuzione il Dynamic Color può
 * sovrascrivere primary/secondary/tertiary in base allo sfondo selezionato.
 */
object AitapColors {

    // Colori semantici M3 di riferimento
    val primary = Color(0xFF6200EE)
    val secondary = Color(0xFF03DAC6)
    val tertiary = Color(0xFF3700B3)
    val surface = Color(0xFFFFFFFF)
    val onPrimary = Color(0xFFFFFFFF)
    val onSecondary = Color(0xFF000000)
    val background = Color(0xFFFFFFFF)

    // Colori di stato per la pillola AI e feedback visivo (Flusso B)
    val acquiring = Color(0xFF6200EE)   // viola: acquisizione screenshot in corso
    val analyzing = Color(0xFF03DAC6)   // turchese: analisi AI in corso
    val eventFound = Color(0xFF00C853)  // verde: evento futuro rilevato
    val savedMindSpace = Color(0xFF2979FF) // blu: salvato nel Mind Space
    val error = Color(0xFFCF6679)       // rosso: errore / mancato riconoscimento

    // Gradiente bagliore bordi (Edge Glow) - usato nel Canvas dell'overlay Accessibility
    val edgeGlowColors = listOf(
        Color(0xFF6200EE),
        Color(0xFF03DAC6),
        Color(0xFF00C853)
    )

    // Colore testo su superfici (da affinare con Dynamic Color onSurface)
    val textOnSurface = Color(0xFF1C1B1F)
}
