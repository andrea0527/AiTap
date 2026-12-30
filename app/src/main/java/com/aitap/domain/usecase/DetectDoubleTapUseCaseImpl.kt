package com.aitap.domain.usecase

import android.content.Context
import com.aitap.services.accessibility.HomeVsAppDetector
import com.aitap.services.doubletap.DoubleTapDetector
import timber.log.Timber

/**
 * Implementazione reale di [DetectDoubleTapUseCase].
 *
 * Delega il rilevamento sensori a [DoubleTapDetector] (livello platform/services)
 * e arricchisce l'evento con il contesto Home vs App fornito da [HomeVsAppDetector].
 *
 * Il callback [startListening] viene invocato quando un doppio tap è stato
 * confermato dal detector e tutti i gate anti-falso positivo sono passati.
 */
class DetectDoubleTapUseCaseImpl(
    private val context: Context,
    private val doubleTapDetector: DoubleTapDetector,
    private val homeVsAppDetector: HomeVsAppDetector
) : DetectDoubleTapUseCase {

    override fun startListening(callback: () -> Unit) {
        Timber.i("DetectDoubleTapUseCase: avvio ascolto doppio tap")

        doubleTapDetector.start {
            // Qui discriminante Flusso A vs Flusso B:
            val isHome = homeVsAppDetector.isHomeScreen()

            Timber.d("Doppio tap confermato. In primo piano: Home=$isHome")

            // Nota: il callback di questo use case è generico (() -> Unit).
            // Nelle milestone M3/M4 il chiamante (es. un BroadcastReceiver o
            // un callback UI) leggerà homeVsAppDetector.isHomeScreen() per
            // decidere se lanciare TransparentQrActivity (Flusso A) o
            // CaptureScreenshotUseCase + Edge Glow (Flusso B).
            callback.invoke()
        }
    }

    /** Espone se l'app in primo piano è la Home screen (utile per routing Flusso A vs B). */
    val isHomeScreen: Boolean
        get() = homeVsAppDetector.isHomeScreen()

    override fun stopListening() {
        Timber.i("DetectDoubleTapUseCase: stop ascolto doppio tap")
        doubleTapDetector.stop()
    }
}
