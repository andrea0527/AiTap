package com.aitap.services.doubletap

/**
 * Modello dati che descrive un evento di doppio tap sul retro.
 *
 * Viene prodotto da [DoubleTapDetectorImpl] e consumato dai use case di livello
 * superiore (es. [com.aitap.domain.usecase.DetectDoubleTapUseCase]).
 *
 * @param timestamp instante dell'evento (epoch ms).
 * @param source origine del segnale che ha scatenato il riconoscimento.
 * @param confidence grado di confidenza (0.0 - 1.0) calcolato dal detector.
 */
data class DoubleTapEvent(
    val timestamp: Long = System.currentTimeMillis(),
    val source: Source = Source.COMBINED,
    val confidence: Float = 1.0f
) {

    enum class Source {
        ACCELEROMETER,   // solo accelerometro
        GYROSCOPE,       // solo giroscopio (raro)
        COMBINED         // fusione accelerometro + giroscopio (default)
    }
}
