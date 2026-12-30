package com.aitap.services.doubletap

/**
 * Interfaccia platform-specific per il rilevamento del doppio tap sul retro.
 *
 * Espone un callback [onDoubleTap] notificato ogni volta che viene riconosciuto
 * un doppio tap valido (dopo il passaggio dei gate anti-falso positivo).
 *
 * L'implementazione concreta risiede in [DoubleTapDetectorImpl] e si appoggia
 * a Sensore Accelerometro + Giroscopio con soglia regolabile dall'utente.
 */
interface DoubleTapDetector {

    /**
     * Avvia l'ascolto dei sensori e l'esecuzione della logica di rilevamento.
     *
     * @param onDoubleTap callback invocato sul thread del sensore (o su un dispatcher
     *                    dedicato) quando un doppio tap viene confermato.
     */
    fun start(onDoubleTap: () -> Unit)

    /** Ferma l'ascolto dei sensori e rilascia le risorse. */
    fun stop()

    /** Indica se il rilevatore è attivo in questo momento. */
    val isRunning: Boolean
}
